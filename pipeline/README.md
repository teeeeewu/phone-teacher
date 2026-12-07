# 시세 집계 파이프라인 (3단계)

## 데이터 입력: `seed_sales.csv`
번개장터 앱에서 **판매완료** 매물을 직접 보고 한 줄씩 입력 (시연용 초기 기준 데이터셋, 자동 수집 아님)

| 칸 | 예시 | 설명 |
|---|---|---|
| model_key | `galaxy-s23_256gb` | `models.csv` 첫 칸에 있는 값 그대로 |
| price | `430000` | 판매가 (쉼표 있어도 됨) |
| sold_date | `2026-12-01` | 판매일 (YYYY-MM-DD). 정확히 모르면 대략 |
| grade | `A` | S/A/B/C, 고장·파손·부품용은 X. 모르면 **비워두기** → memo로 자동 추정 (단서 없으면 집계 제외) |
| memo | `생활기스 조금` | 판매글의 상태 설명 한 줄 (선택) |

예시:
```
model_key,price,sold_date,grade,memo
galaxy-s23_256gb,430000,2026-12-01,A,
galaxy-s23_256gb,410000,2026-12-02,,생활기스 조금
iphone-6s_32gb,60000,2026-11-29,,배터리 교체함
```
- 기종당 **10~15건** 목표. 5건 미만이면 앱에서 '데이터 부족'으로 표시됨
- 엑셀로 열어서 입력해도 됨. 저장할 때 **CSV UTF-8** 형식으로
- 출고가는 `models.csv`의 `release_price` 칸 (감가율 표시 + 범위 검사용, 비우면 그 기종은 범위 검사 생략)
  - 확인된 값: S23/S24/S25 256GB 115.5만, Z플립5 139.92만, Z플립6 148.5만, 아이폰 14·15 128GB 125만, 15 Pro 128GB 155만
  - 비어 있음(확인 필요): A35, 아이폰 13, 5s, 6s, SE 1세대

## 실행
```
python aggregate.py                 # 미리보기 (Firestore 안 건드림, out_prices.json 생성)
python aggregate.py --upload        # Firestore에 저장
python -m unittest -v test_aggregate.py   # 테스트 46개
```
`--upload`는 Firebase 서비스 계정 키가 필요:
`GOOGLE_APPLICATION_CREDENTIALS=키파일경로` (키 파일은 절대 git에 올리지 말 것)

## 처리 순서
검증(기종·가격·날짜·등급·출고가 2~150%) → 중복 제거 → 등급 추정(메모 키워드, 여러 개면 나쁜 쪽) → **고장·파손(X)과 등급 불명은 제외**
→ A급 환산(가격 ÷ 상태계수) → 최근 90일만 → IQR 이상치 제거(4건 이상일 때)
→ P25/중앙값/P75 (엑셀 QUARTILE.INC 방식) → 5건 미만 비공개 → 7일 변동률(history 비교) → 출고가 대비 잔존율

## 데이터 오염(조작) 방어
| 규칙 | 값 | 막는 공격 |
|---|---|---|
| 출고가 대비 범위 | 출고가의 2~150% | 오타(0 하나 더), 케이스·부품만 판 글. 데이터 1건이어도 바로 걸러냄 |
| 고장·파손·등급 불명 제외 | X급, 단서 없는 기록 | 수리비 좌우되는 폰을 A급으로 환산해서 시세 오염 / 싼 B·C급이 A급으로 섞임 |
| 중앙값 사용 | - | 극단값 몇 개로 평균 끌어내리기 |
| IQR 이상치 제거 | 1.5·IQR | 혼자 튀는 사기가·오타 |
| 1인당 비율 상한 | 그 기종 데이터의 30% (최소 3건은 인정) | 한 명이 가짜 기록 대량 등록. 많이 파는 진짜 리셀러는 다 반영 |
| 초기 기준값 범위 | 운영자 데이터 중앙값 ±30% | 서비스 초기에 첫 시세부터 조작 |
| 사용자 데이터 전환 | 판매자 10명 이상 **+ 사용자 기록 수 ≥ 초기 데이터 수** | 초기 데이터에 묶이는 문제 / 전환 순간 표본 급감 |
| 최소 판매자 수 | 5명 (초기 데이터 없을 때) | 소수 계정으로 시세 만들기 |
| 급변 보류 | 직전 대비 ±30% 초과면 보류, **다음 집계에서도 ±10% 안의 비슷한 값이면 반영** | 하루 만에 시세 뒤집기 (진짜 폭락은 이틀 뒤 반영돼서 막히지 않음) |
| 최소 표본 | 5건 | 데이터 부족 시 신뢰도·개인정보 |

판매자 구분은 uid의 SHA-256 해시 앞 12자리로만 하고 결과에는 저장하지 않음.

## 저장 구조
- `prices/{model_key}`: modelName, storage, releasePrice, median, p25, p75, sampleCount, outlierCount,
  sellerCount, cappedCount, outOfBandCount, phase(SEED/USER), held, pendingMedian, confirmedJump,
  change7d, residualRate, source(MANUAL_SEED/USER_TRANSACTION/MIXED), updatedAt, aggregationVersion
- `prices/{model_key}/history/{YYYY-MM-DD}`: median, p25, p75, sampleCount
- `pipelineRuns/{실행시각}`: status, inputCount, rejectedCount, outlierCount, cappedCount, outOfBandCount, heldModels, updatedModels, aggregationVersion

상태계수(S 1.05 / A 1.00 / B 0.90 / C 0.80)와 최소 표본(5)은 앱 `domain/Grade.kt`, `MarketRules.kt`와 같은 값. 바꾸면 둘 다 바꿀 것.
