"""파이프라인 계산 함수 테스트 (표준 라이브러리 unittest 만 사용)
실행: python -m unittest -v test_aggregate.py
"""
import unittest
from datetime import date, timedelta

from aggregate import (Sale, aggregate_model, backfill_history, change_rate, user_record_to_sale, match_model_key, estimate_grade, parse_sale,
                       quartiles, remove_outliers, to_a_grade)

MODELS = {"galaxy-s23_256gb": {"modelName": "갤럭시 S23", "storage": "256GB", "releasePrice": 1_155_000},
          "iphone-5s_32gb": {"modelName": "아이폰 5s", "storage": "32GB", "releasePrice": None}}
TODAY = date(2026, 12, 8)


def sale(price, grade="A", d=date(2026, 12, 1)):
    return Sale("galaxy-s23_256gb", price, d, grade, "MANUAL_SEED")


class GradeTest(unittest.TestCase):
    def test_단서_없으면_등급불명(self):
        self.assertEqual(estimate_grade("배터리 92%"), "?")

    def test_사용감_많음은_C(self):
        self.assertEqual(estimate_grade("사용감 많아요"), "C")

    def test_액정_깨짐은_파손(self):
        self.assertEqual(estimate_grade("액정 깨짐"), "X")

    def test_미개봉은_S(self):
        self.assertEqual(estimate_grade("미개봉 새제품"), "S")

    def test_생활기스는_B(self):
        self.assertEqual(estimate_grade("생활기스 조금 있어요"), "B")

    def test_여러_단서면_나쁜_쪽(self):
        self.assertEqual(estimate_grade("외관 깨끗한데 생활기스"), "B")
        self.assertEqual(estimate_grade("외관 깨끗한데 액정 깨짐"), "X")

    def test_대소문자_무시(self):
        self.assertEqual(estimate_grade("B급 입니다"), "B")

    def test_B급_A급환산(self):
        self.assertAlmostEqual(to_a_grade(360_000, "B"), 400_000)


class StatsTest(unittest.TestCase):
    def test_사분위수_엑셀과_같음(self):
        # 엑셀 QUARTILE.INC({1..8}) = 2.75 / 4.5 / 6.25
        self.assertEqual(quartiles([1, 2, 3, 4, 5, 6, 7, 8]), (2.75, 4.5, 6.25))

    def test_IQR_극단값_제거(self):
        kept, removed = remove_outliers([400, 410, 420, 430, 440, 100])   # 100은 사기 의심가
        self.assertEqual(removed, 1)
        self.assertNotIn(100, kept)

    def test_IQR_정상값은_유지(self):
        kept, removed = remove_outliers([400, 410, 420, 430, 440])
        self.assertEqual(removed, 0)

    def test_4건_미만은_판단_안함(self):
        kept, removed = remove_outliers([100, 400, 900])
        self.assertEqual((len(kept), removed), (3, 0))


class AggregateTest(unittest.TestCase):
    def test_5건_미만은_비공개(self):
        r = aggregate_model([sale(400_000)] * 4, date(2026, 9, 1))
        self.assertIsNone(r["median"])
        self.assertEqual(r["sampleCount"], 4)

    def test_등급_섞여도_A급_기준으로_집계(self):
        sales = [sale(400_000), sale(400_000), sale(400_000), sale(360_000, "B"), sale(420_000, "S")]
        r = aggregate_model(sales, date(2026, 9, 1))
        self.assertEqual(r["median"], 400_000)   # B급 36만=A급 40만, S급 42만=A급 40만
        self.assertEqual(r["source"], "MANUAL_SEED")

    def test_기간_밖_판매는_제외(self):
        old = [sale(100_000, d=date(2026, 1, 1))] * 5
        r = aggregate_model(old + [sale(400_000)] * 5, date(2026, 9, 1))
        self.assertEqual(r["median"], 400_000)
        self.assertEqual(r["sampleCount"], 5)

    def test_출처가_섞이면_MIXED(self):
        sales = [sale(400_000)] * 3 + [Sale("galaxy-s23_256gb", 400_000, date(2026, 12, 1), "A", "USER_TRANSACTION")] * 2
        self.assertEqual(aggregate_model(sales, date(2026, 9, 1))["source"], "MIXED")


def user(price, seller, d=date(2026, 12, 1), grade="A"):
    return Sale("galaxy-s23_256gb", price, d, grade, "USER_TRANSACTION", seller)


SEED10 = [sale(400_000)] * 10   # 운영자 기준값 40만
W = date(2026, 9, 1)


class DefenseTest(unittest.TestCase):
    """데이터 오염(조작) 방어"""

    def test_한_명이_대량_등록하면_30퍼센트까지만(self):
        attacker = [user(400_000, "x", date(2026, 11, 1) + timedelta(days=i)) for i in range(30)]
        r = aggregate_model(SEED10 + attacker, W)
        self.assertEqual(r["cappedCount"], 26)   # 허용 = 10 × 0.3/0.7 = 4건 → 4/14 = 29%

    def test_많이_파는_진짜_리셀러는_다_반영(self):
        others = [user(400_000, f"u{i}", date(2026, 11, 1) + timedelta(days=i % 30)) for i in range(60)]
        big = [user(400_000, "big", date(2026, 11, 1) + timedelta(days=i)) for i in range(20)]
        r = aggregate_model(others + big, W)
        self.assertEqual(r["cappedCount"], 0)   # 20 / 80 = 25% → 상한 안 걸림

    def test_시장이_작아도_3건은_인정(self):
        r = aggregate_model([user(400_000, "a", date(2026, 12, d)) for d in range(1, 6)], W)
        self.assertEqual(r["cappedCount"], 2)

    def test_가짜_헐값_공격에도_시세_유지(self):
        attacker = [user(5_000, "x", date(2026, 12, d)) for d in range(1, 6)]
        r = aggregate_model(SEED10 + attacker, W)
        self.assertEqual(r["median"], 400_000)
        self.assertEqual(r["cappedCount"], 1)      # 5건 중 4건만 남고
        self.assertEqual(r["outOfBandCount"], 4)   # 그 4건도 기준값 ±30% 밖이라 제외

    def test_기준값_범위_안의_사용자_기록은_섞임(self):
        varied = [sale(p) for p in (380_000, 390_000, 400_000, 410_000, 420_000) * 2]   # 실제처럼 흩어진 가격
        r = aggregate_model(varied + [user(410_000, "a")], W)
        self.assertEqual(r["source"], "MIXED")
        self.assertEqual(r["sampleCount"], 11)

    def test_판매자_10명이어도_건수가_초기데이터보다_적으면_전환_안함(self):
        users = [user(400_000, f"u{i}") for i in range(10)]        # 10명 × 1건 = 10건
        seed15 = [sale(400_000)] * 15                               # 초기 데이터 15건
        r = aggregate_model(seed15 + users, W)
        self.assertEqual(r["phase"], "SEED")

    def test_판매자_10명_넘으면_사용자_데이터가_기준(self):
        users = [user(300_000, f"u{i}") for i in range(10)]   # 시장이 실제로 30만으로 내려감
        r = aggregate_model(SEED10 + users, W)
        self.assertEqual(r["phase"], "USER")
        self.assertEqual(r["median"], 300_000)

    def test_초기데이터_없고_판매자_4명이면_비공개(self):
        users = [user(400_000, s, date(2026, 12, d)) for s in "abcd" for d in (1, 2)]
        r = aggregate_model(users, W)
        self.assertIsNone(r["median"])
        self.assertEqual(r["sellerCount"], 4)

    def test_초기데이터_없어도_판매자_5명이면_공개(self):
        users = [user(400_000, s, date(2026, 12, d)) for s in "abcde" for d in (1, 2)]
        self.assertEqual(aggregate_model(users, W)["median"], 400_000)

    def test_직전보다_30퍼센트_넘게_변하면_보류(self):
        r = aggregate_model(SEED10, W, prev_median=300_000)   # 30만 → 40만 (+33%)
        self.assertTrue(r["held"])
        self.assertIsNone(r["median"])

    def test_보류_다음날도_비슷하면_반영(self):
        # 신제품 출시로 진짜 폭락: 어제 보류하며 기억한 값(39만)과 오늘 값(40만)이 10% 이내
        r = aggregate_model(SEED10, W, prev_median=300_000, pending_median=390_000)
        self.assertFalse(r["held"])
        self.assertTrue(r["confirmedJump"])
        self.assertEqual(r["median"], 400_000)

    def test_보류_다음날_딴값이면_계속_보류(self):
        r = aggregate_model(SEED10, W, prev_median=300_000, pending_median=600_000)
        self.assertTrue(r["held"])
        self.assertEqual(r["pendingMedian"], 400_000)   # 새 후보로 교체

    def test_30퍼센트_이내_변화는_반영(self):
        r = aggregate_model(SEED10, W, prev_median=380_000)
        self.assertFalse(r["held"])
        self.assertEqual(r["median"], 400_000)


class ChangeRateTest(unittest.TestCase):
    def test_7일전_대비_하락률(self):
        self.assertEqual(change_rate(388_000, {"2026-12-01": 400_000}, TODAY), -0.03)

    def test_7일_안된_기록은_비교_안함(self):
        self.assertIsNone(change_rate(388_000, {"2026-12-05": 400_000}, TODAY))

    def test_여러_기록중_7일_넘은_가장_최근(self):
        h = {"2026-11-20": 500_000, "2026-11-30": 400_000, "2026-12-05": 390_000}
        self.assertEqual(change_rate(420_000, h, TODAY), 0.05)

    def test_오늘_시세_없으면_None(self):
        self.assertIsNone(change_rate(None, {"2026-12-01": 400_000}, TODAY))


class ParseTest(unittest.TestCase):
    def ok(self, **kw):
        row = {"model_key": "galaxy-s23_256gb", "price": "430,000", "sold_date": "2026-12-01", "grade": "A", "memo": ""}
        row.update(kw)
        return parse_sale(row, MODELS, "MANUAL_SEED", TODAY)

    def test_쉼표_가격_허용(self):
        self.assertEqual(self.ok()[0].price, 430_000)

    def test_등급_비면_메모로_추정(self):
        self.assertEqual(self.ok(grade="", memo="찍힘 있음")[0].grade, "B")

    def test_모르는_기종_거부(self):
        self.assertIsNone(self.ok(model_key="iphone-99")[0])

    def test_미래_날짜_거부(self):
        self.assertIsNone(self.ok(sold_date="2027-01-01")[0])

    def test_0원_거부(self):
        self.assertIsNone(self.ok(price="0")[0])

    def test_출고가_2퍼센트_미만_거부(self):
        sale_, err = self.ok(price="20000")   # 115.5만의 1.7% → 케이스만 판 글 등
        self.assertIsNone(sale_)
        self.assertIn("출고가 대비", err)

    def test_출고가_150퍼센트_초과_거부(self):
        self.assertIsNone(self.ok(price="4300000")[0])   # 43만에 0 하나 더

    def test_출고가_범위_경계는_통과(self):
        self.assertIsNotNone(self.ok(price="23100")[0])     # 정확히 2%
        self.assertIsNotNone(self.ok(price="1732500")[0])   # 정확히 150%

    def test_출고가_모르는_기종은_검사_안함(self):
        self.assertIsNotNone(self.ok(model_key="iphone-5s_32gb", price="15000")[0])

    def test_파손폰은_시세에서_제외(self):
        sale_, err = self.ok(grade="", memo="액정 깨짐 부품용")
        self.assertIsNone(sale_)
        self.assertIn("파손", err)

    def test_등급칸_X도_제외(self):
        self.assertIsNone(self.ok(grade="X")[0])

    def test_등급_불명은_시세에서_제외(self):
        sale_, err = self.ok(grade="", memo="")
        self.assertIsNone(sale_)
        self.assertIn("등급", err)

    def test_이상한_등급_거부(self):
        self.assertIsNone(self.ok(grade="Z")[0])


if __name__ == "__main__":
    unittest.main()


class BackfillTest(unittest.TestCase):
    """서버 이력이 없을 때 판매일로 과거 시세를 다시 계산"""

    def _sales(self, start, prices):
        return [Sale("m", p, start + timedelta(days=i), "A", "MANUAL_SEED") for i, p in enumerate(prices)]

    def test_표본이_5건_쌓인_날부터_기록(self):
        start = date(2026, 12, 1)
        h = backfill_history(self._sales(start, [100_000] * 6), date(2026, 12, 10), 90, days=10)
        self.assertNotIn("2026-12-04", h)          # 4건뿐
        self.assertEqual(h["2026-12-05"], 100_000)  # 5건째
        self.assertEqual(h["2026-12-10"], 100_000)

    def test_시세가_오르면_재계산_이력도_따라감(self):
        start = date(2026, 12, 1)
        prices = [100_000] * 5 + [120_000] * 10
        h = backfill_history(self._sales(start, prices), date(2026, 12, 15), 90, days=15)
        self.assertLess(h["2026-12-05"], h["2026-12-15"])
        # 재계산 이력으로 7일 변동률이 나옴
        self.assertIsNotNone(change_rate(h["2026-12-15"], {d: m for d, m in h.items() if d < "2026-12-15"}, date(2026, 12, 15)))

    def test_오늘_이후_판매는_과거_시세에_안_섞임(self):
        start = date(2026, 12, 1)
        sales = self._sales(start, [100_000] * 5) + [Sale("m", 300_000, date(2026, 12, 9), "A", "MANUAL_SEED")]
        h = backfill_history(sales, date(2026, 12, 9), 90, days=9)
        self.assertEqual(h["2026-12-08"], 100_000)


class UserRecordTest(unittest.TestCase):
    """앱 재고 문서 → 시세용 판매 기록 변환"""
    models = {"iphone-6s_32gb": {"modelName": "아이폰 6s", "storage": "32GB", "releasePrice": None}}
    sold_ms = 1_796_000_000_000   # 2026-11-30 근처

    def test_판매완료만_변환하고_uid는_해시(self):
        d = {"modelName": "아이폰6S", "storage": "32gb", "grade": "B", "sellPrice": 95_000, "soldAt": self.sold_ms}
        sale, err = user_record_to_sale("uid-abc", d, self.models, date(2026, 12, 18))
        self.assertIsNone(err)
        self.assertEqual(sale.model_key, "iphone-6s_32gb")
        self.assertEqual(sale.source, "USER_TRANSACTION")
        self.assertNotIn("uid-abc", sale.seller)
        self.assertEqual(len(sale.seller), 12)

    def test_아직_재고면_건너뜀(self):
        self.assertEqual(user_record_to_sale("u", {"modelName": "아이폰 6s", "storage": "32GB"},
                                             self.models, date(2026, 12, 18)), (None, None))

    def test_목록에_없는_기종은_거부(self):
        sale, err = user_record_to_sale("u", {"modelName": "샤오미 14", "storage": "256GB", "sellPrice": 300_000,
                                              "soldAt": self.sold_ms, "grade": "A"}, self.models, date(2026, 12, 18))
        self.assertIsNone(sale)
        self.assertIn("기종", err)

    def test_모델명_표기가_달라도_매칭(self):
        models = {"iphone-15_128gb": {"modelName": "아이폰 15", "storage": "128GB"},
                  "iphone-15pro_128gb": {"modelName": "아이폰 15 Pro", "storage": "128GB"}}
        self.assertEqual(match_model_key("iPhone 15 Pro 블루", "128gb", models), "iphone-15pro_128gb")
        self.assertEqual(match_model_key("아이폰15", "128 GB", models), "iphone-15_128gb")
        self.assertIsNone(match_model_key("아이폰 15", "", models))   # 용량 없으면 제외

