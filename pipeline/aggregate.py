"""
폰선생 시세 집계 파이프라인 (3단계)

입력
  - models.csv      : 집계 대상 기종 13개 + 출고가
  - seed_sales.csv  : 초기 기준 데이터셋 (번장 판매완료 가격을 사람이 확인해 입력, MANUAL_SEED)
  - (선택) 앱 사용자 판매완료 기록 (통계 활용에 동의한 사용자만, USER_TRANSACTION)

처리
  검증(출고가 대비 2~150%) → 등급 추정(메모 키워드) → A급 환산(가격 ÷ 상태계수) → IQR 이상치 제거
  → P25 / 중앙값 / P75 → 7일 변동률 → 5건 미만이면 비공개

출력
  - prices/{model_key}                 : 앱이 읽는 기종별 시세 (A급 기준)
  - prices/{model_key}/history/{날짜}  : 날짜별 기록 (7일 변동률 계산용)
  - pipelineRuns/{실행시각}            : 실행 기록

사용법
  python aggregate.py                 # 계산만 하고 결과 출력 (Firestore 안 건드림)
  python aggregate.py --upload        # Firestore에 저장 (GOOGLE_APPLICATION_CREDENTIALS 필요)
  python aggregate.py --upload --with-users   # 사용자 판매 기록까지 포함
"""
from __future__ import annotations

import argparse
import hashlib
import csv
import json
import math
import statistics
import sys
from dataclasses import dataclass, field
from datetime import date, datetime, timedelta, timezone
from pathlib import Path

AGGREGATION_VERSION = 5   # 2: 오염 방어 / 3: 1인 비율 상한 / 4: 출고가 범위 / 5: 파손·불명 제외, 급변 2일 확인, 전환 조건 보강
MIN_SAMPLE = 5          # 앱 MarketRules.MIN_SOLD_COUNT 와 같은 값

# ---- 데이터 오염(조작) 방어 규칙
MAX_SELLER_SHARE = 0.30   # 한 판매자는 그 기종 데이터의 30%까지만 차지 (대량 가짜 등록 방지)
MIN_SELLER_QUOTA = 3      # 시장이 작아도 한 판매자 기록은 최소 3건까지는 인정
MIN_SELLERS = 5           # 사용자 데이터만으로 시세를 낼 때 서로 다른 판매자 최소 수
SEED_BAND = 0.30          # 초기 단계: 운영자 기준값 ±30% 밖의 사용자 기록은 제외 (첫 시세 조작 방지)
USER_TAKEOVER_SELLERS = 10  # 판매자 10명 이상이면 사용자 데이터가 기준이 됨 (초기 데이터 은퇴)
MAX_DAILY_JUMP = 0.30     # 직전 시세보다 30% 넘게 바뀌면 반영 보류 (급조작 방지)
CONFIRM_BAND = 0.10       # 보류된 값과 다음 날 값이 10% 이내면 진짜 시장 변동으로 보고 반영 (폭락 시 영원히 막히는 것 방지)
RELEASE_MIN_RATIO = 0.02  # 출고가의 2% 미만 → 오타·부품·케이스만 판 글 (구형 C급 2~3만원은 통과)
RELEASE_MAX_RATIO = 1.50  # 출고가의 150% 초과 → 0 하나 더 친 오타
MAX_PRICE = 100_000_000 # 앱 PriceInput.MAX_PRICE 와 같은 값
KST = timezone(timedelta(hours=9))

# 앱 domain/Grade.kt 와 같은 값 (바꾸면 둘 다 바꿀 것)
GRADE_FACTOR = {"S": 1.05, "A": 1.00, "B": 0.90, "C": 0.80}
GRADE_ORDER = ["S", "A", "B", "C", "X"]   # 뒤로 갈수록 나쁨
# X = 고장·파손·부품용. 수리비가 가격을 좌우해서 상태계수로 A급 환산하면 시세가 오염됨 → 집계 제외
# ? = 등급 불명 (등급 칸도 비고 메모에도 단서 없음) → A급으로 가정하면 싼 B/C급이 A급 시세를 끌어내림 → 집계 제외
EXCLUDED_GRADES = {"X": "고장·파손폰은 시세에서 제외", "?": "등급을 알 수 없어서 시세에서 제외"}

# 판매글 메모에서 상태를 추정하는 키워드 (동의어 묶음)
GRADE_KEYWORDS = {
    "S": ["미개봉", "새제품", "새폰", "미사용", "s급"],
    "A": ["a급", "깨끗", "기스없", "기스 없", "흠집없", "흠집 없", "외관 깨끗"],
    "B": ["b급", "생활기스", "생활 기스", "잔기스", "찍힘", "모서리", "잔상 약", "배터리 효율 8"],
    "C": ["c급", "사용감 많", "기스 많", "찍힘 많", "도색 벗", "까짐"],
    "X": ["파손", "깨짐", "깨진", "금감", "액정 깨", "번인", "잔상 심", "부품용", "고장", "침수", "불량"],
}

ROOT = Path(__file__).resolve().parent


# ---------------------------------------------------------------- 순수 계산 함수 (테스트 대상)

def estimate_grade(memo: str) -> str:
    """메모에서 등급 추정. 여러 단서가 있으면 나쁜 쪽, 단서가 없으면 '?'(불명 → 집계 제외)."""
    text = (memo or "").lower()
    found = [g for g in GRADE_ORDER if any(k in text for k in GRADE_KEYWORDS[g])]
    return max(found, key=GRADE_ORDER.index) if found else "?"


def to_a_grade(price: int, grade: str) -> float:
    """등급이 섞인 가격을 A급 기준으로 맞춤. 예) B급 360,000원 → 400,000원"""
    return price / GRADE_FACTOR[grade]


def quartiles(values: list[float]) -> tuple[float, float, float]:
    """(P25, 중앙값, P75). 표본 범위 안에서 선형 보간 (엑셀 QUARTILE.INC 와 같은 방식)"""
    if len(values) == 1:
        v = values[0]
        return v, v, v
    q1, q2, q3 = statistics.quantiles(values, n=4, method="inclusive")
    return q1, q2, q3


def remove_outliers(values: list[float]) -> tuple[list[float], int]:
    """IQR 규칙: [Q1 − 1.5·IQR, Q3 + 1.5·IQR] 밖은 제거. 4건 미만이면 판단 불가라 그대로 둠."""
    if len(values) < 4:
        return list(values), 0
    q1, _, q3 = quartiles(values)
    iqr = q3 - q1
    low, high = q1 - 1.5 * iqr, q3 + 1.5 * iqr
    kept = [v for v in values if low <= v <= high]
    return kept, len(values) - len(kept)


def change_rate(today_median: int | None, history: dict[str, int], today: date) -> float | None:
    """7일 변동률: 오늘 중앙값 vs 7일 이상 지난 기록 중 가장 최근 것. 비교 대상 없으면 None."""
    if not today_median:
        return None
    limit = today - timedelta(days=7)
    past = [d for d in history if date.fromisoformat(d) <= limit and history[d]]
    if not past:
        return None
    old = history[max(past)]
    return round((today_median - old) / old, 4)


def backfill_history(sales: list[Sale], today: date, window_days: int, days: int = 30) -> dict[str, int]:
    """서버 이력이 없을 때: 판매 기록의 판매일을 이용해 과거 날짜별 시세를 다시 계산 (재계산 이력)

    d일의 시세 = d일까지 팔린 기록 중 최근 window_days일 것만으로 집계한 중앙값.
    그날 표본이 부족하면 기록하지 않음. 급변 보류는 서버에서 매일 돌 때만 적용되므로 여기선 생략.
    """
    out = {}
    for back in range(days - 1, -1, -1):
        d = today - timedelta(days=back)
        stats = aggregate_model([s for s in sales if s.sold_date <= d], d - timedelta(days=window_days))
        if stats["median"]:
            out[d.isoformat()] = stats["median"]
    return out


def floor_won(x: float) -> int:
    return int(math.floor(x))


# ---------------------------------------------------------------- 데이터 읽기·검증

@dataclass
class Sale:
    model_key: str
    price: int
    sold_date: date
    grade: str
    source: str   # MANUAL_SEED / USER_TRANSACTION
    seller: str = "operator"   # 판매자 구분용 익명 ID (uid 해시). 결과에는 저장 안 함


@dataclass
class Report:
    input_count: int = 0
    rejected: list[str] = field(default_factory=list)


def load_models(path: Path) -> dict[str, dict]:
    models = {}
    with path.open(encoding="utf-8-sig") as f:
        for row in csv.DictReader(f):
            rp = row.get("release_price", "").strip().replace(",", "")
            models[row["model_key"].strip()] = {
                "modelName": row["model_name"].strip(),
                "storage": row["storage"].strip(),
                "releasePrice": int(rp) if rp.isdigit() else None,
            }
    return models


def parse_sale(row: dict, models: dict, source: str, today: date) -> tuple[Sale | None, str | None]:
    """한 줄 검증. 문제 있으면 (None, 이유)"""
    key = (row.get("model_key") or "").strip()
    if key not in models:
        return None, f"모르는 기종: {key!r}"
    price_text = str(row.get("price", "")).replace(",", "").replace("원", "").strip()
    if not price_text.isdigit():
        return None, f"가격이 숫자가 아님: {row.get('price')!r}"
    price = int(price_text)
    if price <= 0 or price > MAX_PRICE:
        return None, f"가격 범위 밖: {price}"
    release = models[key].get("releasePrice")
    if release:   # 출고가를 아는 기종만 검사 (모르면 IQR·기준값 검사가 대신 막음)
        ratio = price / release
        if not RELEASE_MIN_RATIO <= ratio <= RELEASE_MAX_RATIO:
            return None, f"출고가 대비 {ratio*100:.1f}% (허용 {RELEASE_MIN_RATIO*100:.0f}~{RELEASE_MAX_RATIO*100:.0f}%): {price:,}원"
    try:
        sold = date.fromisoformat(str(row.get("sold_date", "")).strip())
    except ValueError:
        return None, f"날짜 형식 오류(YYYY-MM-DD): {row.get('sold_date')!r}"
    if sold > today:
        return None, f"미래 날짜: {sold}"
    grade = (row.get("grade") or "").strip().upper()
    if grade and grade not in GRADE_FACTOR and grade != "X":
        return None, f"등급은 S/A/B/C/X: {grade!r}"
    if not grade:
        grade = estimate_grade(row.get("memo", ""))
    if grade in EXCLUDED_GRADES:
        return None, EXCLUDED_GRADES[grade]
    return Sale(key, price, sold, grade, source), None


def load_seed(path: Path, models: dict, today: date, report: Report) -> list[Sale]:
    sales, seen = [], set()
    with path.open(encoding="utf-8-sig") as f:
        for i, row in enumerate(csv.DictReader(f), start=2):
            report.input_count += 1
            sale, err = parse_sale(row, models, "MANUAL_SEED", today)
            if err:
                report.rejected.append(f"seed_sales.csv {i}행: {err}")
                continue
            dup = (sale.model_key, sale.price, sale.sold_date, sale.grade)
            if dup in seen:
                report.rejected.append(f"seed_sales.csv {i}행: 중복")
                continue
            seen.add(dup)
            sales.append(sale)
    return sales


_ALIASES = {"iphone": "아이폰", "galaxy": "갤럭시", "flip": "플립"}


def _norm(text: str) -> str:
    t = text.lower().replace(" ", "").replace("(", "").replace(")", "")
    for en, ko in _ALIASES.items():
        t = t.replace(en, ko)
    return t


def match_model_key(model_name: str, storage: str, models: dict) -> str | None:
    """자유 입력 모델명 → 기종 key (앱의 PriceAlert.matchKey 와 같은 규칙)
    공백·대소문자·영문 표기 무시, 기종명이 포함되면 일치, 여러 개면 가장 긴 이름(15 Pro > 15),
    용량이 적혀 있으면 용량도 같아야 함. 용량이 비어 있으면 용량이 갈리는 시세에 섞이지 않게 제외"""
    name, cap = _norm(model_name), _norm(storage)
    if not cap:
        return None
    hits = [(len(_norm(m["modelName"])), k) for k, m in models.items()
            if _norm(m["modelName"]) in name and _norm(m["storage"]) == cap]
    return max(hits)[1] if hits else None


def user_record_to_sale(uid: str, d: dict, models: dict, today: date) -> tuple[Sale | None, str | None]:
    """재고 문서 1개 → Sale. 아직 안 팔린 재고면 (None, None).
    모델명은 사용자가 자유롭게 적으므로 공백·대소문자를 무시하고 models.csv 와 맞춤.
    uid는 해시로만 남기고 메모·매입가 등 다른 정보는 쓰지 않음 (가입 시 안내한 범위: 판매가·기종·등급·판매일)"""
    if d.get("sellPrice") is None:
        return None, None
    key = match_model_key(str(d.get("modelName", "")), str(d.get("storage", "")), models)
    if key is None:
        return None, "사용자 기록: 집계 대상 기종 아님 (기종 목록에 없거나 용량 미입력)"
    sold_ms = d.get("soldAt") or 0
    row = {
        "model_key": key,
        "price": d.get("sellPrice"),
        "sold_date": datetime.fromtimestamp(sold_ms / 1000, KST).date().isoformat(),
        "grade": d.get("grade", ""),
    }
    sale, err = parse_sale(row, models, "USER_TRANSACTION", today)
    if err:
        return None, f"사용자 기록: {err}"
    sale.seller = hashlib.sha256(uid.encode()).hexdigest()[:12]   # uid 그대로 쓰지 않음
    return sale, None


def load_user_sales(db, models: dict, today: date, report: Report) -> list[Sale]:
    """모든 사용자의 판매완료 기록 (회원가입 화면에서 '판매 기록은 익명 시세 통계에 쓰인다'고 안내)
    - users/{uid} 문서는 따로 만들지 않고 재고만 하위 컬렉션에 있으므로, 사용자 목록이 아니라
      collection_group("inventory") 로 전체 재고를 한 번에 읽음
    - 나중에 '통계 제외' 설정을 켠 사용자(users/{uid}.statsOptOut == true)는 건너뜀"""
    opted_out = {u.id for u in db.collection("users").where("statsOptOut", "==", True).stream()}
    sales = []
    for doc in db.collection_group("inventory").stream():
        owner = doc.reference.parent.parent
        if owner is None or owner.id in opted_out:
            continue
        sale, err = user_record_to_sale(owner.id, doc.to_dict() or {}, models, today)
        if sale is None and err is None:
            continue   # 아직 재고
        report.input_count += 1
        if err:
            report.rejected.append(err)
        else:
            sales.append(sale)
    return sales


# ---------------------------------------------------------------- 집계

def cap_per_seller(sales: list[Sale], base_count: int = 0) -> tuple[list[Sale], int]:
    """한 판매자가 전체의 MAX_SELLER_SHARE 를 넘지 않게 최근 기록부터 남김. (남긴 것, 잘린 건수)

    판매자별 허용 건수 = max(3, 다른 기록 수 × 0.3 / 0.7)
      → 남긴 뒤 그 판매자 비중이 30% 이하가 됨
    base_count: 같이 집계되는 초기 데이터 건수 (다른 기록으로 셈)
    예) 리셀러가 6s 20대, 다른 기록 60건 → 허용 25건 → 20건 전부 반영
        공격자가 30건, 다른 기록 10건   → 허용 4건  → 4/14 = 29%
    """
    by_seller: dict[str, list[Sale]] = {}
    for s in sales:
        by_seller.setdefault(s.seller, []).append(s)
    total = len(sales) + base_count
    kept = []
    for group in by_seller.values():
        others = total - len(group)
        quota = max(MIN_SELLER_QUOTA, int(others * MAX_SELLER_SHARE / (1 - MAX_SELLER_SHARE)))
        kept += sorted(group, key=lambda x: x.sold_date, reverse=True)[:quota]
    return kept, len(sales) - len(kept)


def aggregate_model(sales: list[Sale], window_start: date, prev_median: int | None = None,
                    pending_median: int | None = None) -> dict:
    """한 기종의 최근 판매 기록 → 시세 통계 (A급 기준)

    단계(phase)
      SEED : 사용자 판매자 < 10명. 운영자 기준값(초기 데이터 중앙값) ±30% 안의 사용자 기록만 섞음
      USER : 사용자 판매자 ≥ 10명. 사용자 기록만 사용 (초기 데이터 은퇴)
    """
    recent = [s for s in sales if s.sold_date >= window_start]
    seed = [s for s in recent if s.source == "MANUAL_SEED"]
    raw_users = [s for s in recent if s.source == "USER_TRANSACTION"]
    # 전환 조건: 판매자 10명 이상 + 사용자 기록 수가 초기 데이터 수 이상
    # (판매자 10명이 1건씩만 올린 순간 초기 데이터 15건이 빠져서 표본이 급감·출렁이는 것 방지)
    takeover = (len({s.seller for s in raw_users}) >= USER_TAKEOVER_SELLERS
                and len(raw_users) >= len(seed))
    users, capped = cap_per_seller(raw_users, 0 if takeover else len(seed))

    out_of_band = 0
    if takeover:
        phase, pool = "USER", users
    else:
        phase = "SEED"
        seed_values = [to_a_grade(s.price, s.grade) for s in seed]
        baseline = statistics.median(seed_values) if len(seed_values) >= MIN_SAMPLE else None
        if baseline:
            low, high = baseline * (1 - SEED_BAND), baseline * (1 + SEED_BAND)
            in_band = [s for s in users if low <= to_a_grade(s.price, s.grade) <= high]
            out_of_band = len(users) - len(in_band)
            pool = seed + in_band
        else:
            pool = seed + users   # 기준값이 없으면 판매자 수 조건으로 막음 (아래)

    normalized = [to_a_grade(s.price, s.grade) for s in pool]
    kept, outliers = remove_outliers(normalized)
    sellers = {s.seller for s in pool}
    sources = {s.source for s in pool}
    source = "MIXED" if len(sources) > 1 else (next(iter(sources)) if sources else None)

    result = {"sampleCount": len(kept), "sellerCount": len(sellers), "outlierCount": outliers,
              "cappedCount": capped, "outOfBandCount": out_of_band, "phase": phase,
              "source": source, "held": False, "pendingMedian": None, "confirmedJump": False,
              "median": None, "p25": None, "p75": None}

    trusted_seed = any(s.source == "MANUAL_SEED" for s in pool)
    enough_sellers = trusted_seed or len(sellers) >= MIN_SELLERS
    if len(kept) < MIN_SAMPLE or not enough_sellers:
        return result   # 표본·판매자 부족 → 비공개

    p25, med, p75 = (floor_won(v) for v in quartiles(kept))
    if prev_median and abs(med - prev_median) / prev_median > MAX_DAILY_JUMP:
        confirmed = pending_median and abs(med - pending_median) / pending_median <= CONFIRM_BAND
        if not confirmed:
            # 첫날: 보류하고 후보값 기억. 다음 집계에서도 비슷하면 반영 (하루짜리 조작은 여기서 걸림)
            result.update(held=True, pendingMedian=med)
            return result
        result["confirmedJump"] = True   # 이틀 연속 같은 수준 → 신제품 출시·지원금 대란 같은 진짜 변동
    result.update(p25=p25, median=med, p75=p75)
    return result


def run(args) -> int:
    today = datetime.now(KST).date() if not args.today else date.fromisoformat(args.today)
    window_start = today - timedelta(days=args.window_days)
    report = Report()
    models = load_models(ROOT / "models.csv")
    sales = load_seed(ROOT / "seed_sales.csv", models, today, report)
    with (ROOT / "seed_sales.csv").open(encoding="utf-8-sig") as f:
        raw_seed = [{"model_key": (r.get("model_key") or "").strip(), "memo": (r.get("memo") or "").strip()}
                    for r in csv.DictReader(f)]

    db = None
    if args.upload or args.with_users:
        import firebase_admin
        from firebase_admin import firestore
        firebase_admin.initialize_app()   # GOOGLE_APPLICATION_CREDENTIALS 의 서비스 계정 키 사용
        db = firestore.client()
    if args.with_users:
        sales += load_user_sales(db, models, today, report)

    results = {}
    for key, info in models.items():
        history, prev = {}, {}
        if db is not None:
            for h in db.collection("prices").document(key).collection("history").stream():
                if h.id < today.isoformat():
                    history[h.id] = (h.to_dict() or {}).get("median")
            prev = (db.collection("prices").document(key).get().to_dict() or {})
        stats = aggregate_model([s for s in sales if s.model_key == key], window_start,
                                prev.get("median"), prev.get("pendingMedian"))
        if stats["held"]:   # 급변 보류: 앱에는 직전 시세를 계속 보여줌
            stats.update({k: prev.get(k) for k in ("median", "p25", "p75")})
            report.rejected.append(f"{info['modelName']}: 직전 대비 {int(MAX_DAILY_JUMP*100)}% 넘게 변해서 반영 보류 (내일도 비슷하면 반영)")
        elif stats["confirmedJump"]:
            report.rejected.append(f"{info['modelName']}: 이틀 연속 큰 변동 확인 → 새 시세 반영")
        model_sales = [s for s in sales if s.model_key == key]
        rebuilt = backfill_history(model_sales, today, args.window_days)
        if not history:   # 서버 이력이 없으면(첫 실행·오프라인) 판매일 기준 재계산 이력 사용
            history = {d: m for d, m in rebuilt.items() if d < today.isoformat()}
            stats["historySource"] = "REBUILT" if history else None
        else:
            stats["historySource"] = "SERVER"
        stats["change7d"] = change_rate(stats["median"], history, today)
        # 30일 추세 차트용 (앱에 그대로 전달). 오늘 값은 실제 공개 시세로 맞춤
        trend = {**{d: m for d, m in history.items() if d >= (today - timedelta(days=29)).isoformat()}}
        if stats["median"]:
            trend[today.isoformat()] = stats["median"]
        stats["trend"] = [{"date": d, "median": m} for d, m in sorted(trend.items()) if m]
        seed_rows = [r for r in raw_seed if r["model_key"] == key]
        stats["demo"] = bool(seed_rows) and all(r["memo"].startswith("[시연용]") for r in seed_rows)
        rp = info["releasePrice"]
        stats["residualRate"] = round(stats["median"] / rp, 4) if rp and stats["median"] else None
        results[key] = {**info, **stats}

    print_table(results, report, today)

    if args.upload:
        upload(db, results, report, today)
    else:
        out = ROOT / "out_prices.json"
        out.write_text(json.dumps(results, ensure_ascii=False, indent=2), encoding="utf-8")
        print(f"\n(미리보기 모드) 결과를 {out.name} 에 저장했어. Firestore에 올리려면 --upload")
    if args.export_app:
        # 앱 내장 스냅샷: Firestore 연결 전·오프라인에서도 시세 화면이 동작하게
        snapshot = {k: {**v, "generatedAt": datetime.now(KST).strftime("%m/%d %H:%M")} for k, v in results.items()}
        dest = ROOT.parent / "app" / "src" / "main" / "assets" / "prices.json"
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_text(json.dumps(snapshot, ensure_ascii=False, indent=2), encoding="utf-8")
        print(f"앱 내장 시세 갱신: {dest}")
    return 0


def upload(db, results: dict, report: Report, today: date):
    from firebase_admin import firestore
    now = datetime.now(KST)
    batch = db.batch()
    for key, r in results.items():
        doc = db.collection("prices").document(key)
        batch.set(doc, {**r, "updatedAt": now, "aggregationVersion": AGGREGATION_VERSION})
        if r["median"] is not None and not r["held"]:
            batch.set(doc.collection("history").document(today.isoformat()),
                      {k: r[k] for k in ("median", "p25", "p75", "sampleCount")})
    batch.set(db.collection("pipelineRuns").document(now.strftime("%Y-%m-%dT%H:%M:%S")), {
        "status": "SUCCESS",
        "executedAt": now,
        "inputCount": report.input_count,
        "rejectedCount": len(report.rejected),
        "outlierCount": sum(r["outlierCount"] for r in results.values()),
        "cappedCount": sum(r["cappedCount"] for r in results.values()),
        "outOfBandCount": sum(r["outOfBandCount"] for r in results.values()),
        "heldModels": sum(1 for r in results.values() if r["held"]),
        "updatedModels": sum(1 for r in results.values() if r["median"] is not None),
        "aggregationVersion": AGGREGATION_VERSION,
    })
    batch.commit()
    print("Firestore 저장 완료")


def print_table(results: dict, report: Report, today: date):
    print(f"[{today}] 입력 {report.input_count}건, 거부 {len(report.rejected)}건")
    for msg in report.rejected:
        print("  - " + msg)
    print(f"{'기종':<22}{'건수':>4}{'판매자':>6}{'이상치':>6}{'상한':>4}{'범위밖':>6}{'P25':>10}{'중앙값':>10}{'P75':>10}{'7일':>8}")
    for r in results.values():
        fmt = lambda v: f"{v:,}" if v is not None else "-"
        ch = f"{r['change7d']*100:+.1f}%" if r["change7d"] is not None else "-"
        name = f"{r['modelName']} {r['storage']}"
        print(f"{name:<22}{r['sampleCount']:>4}{r['sellerCount']:>6}{r['outlierCount']:>6}{r['cappedCount']:>4}{r['outOfBandCount']:>6}"
              f"{fmt(r['p25']):>10}{fmt(r['median']):>10}{fmt(r['p75']):>10}{ch:>8}")


def main(argv=None) -> int:
    p = argparse.ArgumentParser(description="폰선생 시세 집계")
    p.add_argument("--upload", action="store_true", help="Firestore에 저장")
    p.add_argument("--with-users", action="store_true", help="사용자 판매 기록 포함 (통계 제외 설정한 사용자 빼고)")
    p.add_argument("--window-days", type=int, default=90, help="최근 며칠 판매만 쓸지 (기본 90)")
    p.add_argument("--today", help="기준 날짜 YYYY-MM-DD (테스트용)")
    p.add_argument("--export-app", action="store_true", help="결과를 앱 assets/prices.json 으로도 저장")
    return run(p.parse_args(argv))


if __name__ == "__main__":
    sys.exit(main())
