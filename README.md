# 폰선생 2.0 (PhoneTeacher)

**본 프로젝트는 건국대학교 컴퓨터공학부 졸업프로젝트1의 결과물임**

중고폰 리셀러를 위한 매입·판매 의사결정 안드로이드 앱.
리셀러들이 앱에 기록한 실거래 판매가를 모아(크라우드소싱) 기종별 시세를 만들고,
그 시세와 **내 매입가**를 기준으로 "얼마까지 사도 되는지, 얼마에 팔아야 하는지, 언제 팔아야 하는지"를 계산한다.

> 번개장터 시세 = 거래가 조회 / 폰선생 = 내 장사 관리

## 주요 기능
| 기능 | 내용 |
|---|---|
| 로그인 | Firebase 이메일 회원가입·로그인, 자동 로그인 |
| 재고 관리 | 매입 등록, 수정(모델·용량·등급·매입가·메모), 검색(모델·용량·메모, 여러 단어), 재고/판매완료 필터, 판매 처리(입력 중 순이익 미리보기), 삭제, 묶인 돈 합계 |
| 순이익 계산 | 순이익 = 판매가 × (1 − 수수료율) − 매입가, BigDecimal·원 미만 내림 |
| 시세 조회 | 기종_용량별 A급 환산 중앙값, 하위 25%~상위 25%, 표본 수, 이상치 제외 수, 7일 변동률(서버 이력이 쌓여야 표시 — 현재 내장 스냅샷에서는 비어 있음) |
| 최대 매입가 | 시세 × 상태계수 × (1 − 수수료) ÷ (1 + 목표 수익률), 천 원 내림, 5건 미만 '데이터 부족' |
| 판매가 3안 | 빠른 판매(P25) / 적정가(중앙값) / 높게 받기(P75) + 각 순이익, 7일 −3% 이하면 빠른 판매 추천 |
| 수익 통계 | 월별 판매 건수·순이익 합계·평균 수익률(합계 ÷ 합계) + 월별 순이익 막대 그래프, 전체 합계 |
| 판매글 | Gemini(Firebase AI Logic) 초안 → 실패 시 규칙 기반 템플릿, 직접 수정·저장·복사 |
| 재고 사진 | Photo Picker → 800px JPEG 압축 → Base64로 Firestore 저장 (무료 요금제 유지용 프로토타입 방식) |
| 30일 추세·하락 알림 | 날짜별 시세 선 그래프, 내 재고 기종이 7일 −3% 이하면 폰 알림 |
| 구글 로그인 | Credential Manager → Firebase Auth |
| 매일 자동 집계 | GitHub Actions(.github/workflows/daily-prices.yml)가 매일 03:00 KST에 테스트 → 집계 → Firestore 업로드 |
| 시세 집계 파이프라인 | Python: 검증 → 등급 추정 → 파손·불명 제외 → A급 환산 → 조작 방어 → IQR → 사분위수 → Firestore |

## 시세 데이터 정책
번개장터 이용약관(2025.09.17 개정)이 자동화 도구를 이용한 수집·저장·분석을 금지하므로 **크롤링을 하지 않는다.**
- 리셀러가 앱에서 판매 처리한 **판매가**(동의자만, 매입가·마진은 집계 안 함)를 시세 데이터로 사용
- 서비스 초기에는 운영자가 확인해 입력한 초기 기준 데이터(`pipeline/seed_sales.csv`)로 시작
- 조작 방어: 출고가 대비 2~150%, 고장·파손·등급 불명 제외, 1인당 데이터의 30% 상한, 초기 기준값 ±30%,
  초기 데이터 없는 기종은 판매자 5명 이상, 직전 대비 30% 급변 보류(다음 집계에서 확인되면 반영), IQR, 최소 5건

## 구조
```
app/                Android (Kotlin, Jetpack Compose, MVVM)
 ├ domain/          계산 로직 (ProfitCalculator, BuyPriceRecommender, SellPriceRecommender, Grade, Platform, PhoneCatalog …)
 ├ data/            Firebase 연동 (AuthRepository, InventoryRepository, PriceRepository)
 └ ui/              login / inventory / price 화면
pipeline/           시세 집계 (Python) — aggregate.py, test_aggregate.py, models.csv, seed_sales.csv
firestore.rules     Firestore 보안 규칙 (본인 재고만 접근, 값 검증, 시세 읽기 전용)
```
Firestore: `users/{uid}/inventory/{id}`, `prices/{기종_용량}`, `prices/{key}/history/{날짜}`, `pipelineRuns/{시각}`

## 실행
**앱**: Android Studio로 열고 실행 (minSdk 26). Firebase 프로젝트의 `google-services.json`을 `app/`에 넣어야 함 (저장소에는 미포함).

**파이프라인**
```bash
cd pipeline
python aggregate.py --export-app          # 집계 미리보기 + 앱 내장 시세(assets/prices.json) 갱신
python aggregate.py --upload              # Firestore 업로드 (GOOGLE_APPLICATION_CREDENTIALS 필요)
python -m unittest -v test_aggregate.py   # 파이프라인 테스트
```

## 테스트
- 앱 단위 테스트(JUnit): 순이익·최대 매입가·판매가 3안·가격 입력
- 파이프라인 테스트(unittest): 검증, 등급 추정, IQR, 사분위수, 7일 변동률, 조작 공격 시나리오

## 기술 스택
Kotlin · Jetpack Compose · MVVM · Firebase Authentication · Cloud Firestore · Python · JUnit · unittest
