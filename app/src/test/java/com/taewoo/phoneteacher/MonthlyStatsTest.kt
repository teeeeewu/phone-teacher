package com.taewoo.phoneteacher

import com.taewoo.phoneteacher.domain.MonthlyStats
import com.taewoo.phoneteacher.domain.SoldRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

class MonthlyStatsTest {
    private val seoul = ZoneId.of("Asia/Seoul")
    private fun at(y: Int, m: Int, d: Int, h: Int = 12) =
        LocalDateTime.of(y, m, d, h, 0).atZone(seoul).toInstant().toEpochMilli()

    @Test fun 같은_달은_하나로_묶고_최근_달이_먼저() {
        val r = MonthlyStats.byMonth(listOf(
            SoldRecord(at(2026, 11, 3), 100_000, 20_000),
            SoldRecord(at(2026, 12, 1), 200_000, 30_000),
            SoldRecord(at(2026, 11, 28), 300_000, -10_000)
        ), seoul)
        assertEquals(listOf(YearMonth.of(2026, 12), YearMonth.of(2026, 11)), r.map { it.month })
        assertEquals(2, r[1].count)
        assertEquals(10_000L, r[1].profitTotal)
        assertEquals(400_000L, r[1].buyTotal)
    }

    @Test fun 평균_수익률은_합계_나누기_합계() {
        // 5만원 폰 +5만(100%), 100만원 폰 +5만(5%) → 단순 평균 52.5%가 아니라 10만 ÷ 105만 = 9.52%
        val t = MonthlyStats.total(listOf(
            SoldRecord(at(2026, 12, 1), 50_000, 50_000),
            SoldRecord(at(2026, 12, 2), 1_000_000, 50_000)
        ))!!
        assertEquals(9.5238, t.marginPercent!!, 0.001)
    }

    @Test fun 한국시간_자정_직후는_다음_달() {
        // 12/1 00:00 KST = UTC로는 11/30 15:00 → 한국 기준 12월로 들어가야 함
        val r = MonthlyStats.byMonth(listOf(SoldRecord(at(2026, 12, 1, 0), 100_000, 10_000)), seoul)
        assertEquals(YearMonth.of(2026, 12), r[0].month)
    }

    @Test fun 매입가_0원이면_수익률_없음() {
        assertNull(MonthlyStats.total(listOf(SoldRecord(at(2026, 12, 1), 0, 30_000)))!!.marginPercent)
    }

    @Test fun 판매_기록이_없으면_빈_결과() {
        assertEquals(0, MonthlyStats.byMonth(emptyList()).size)
        assertNull(MonthlyStats.total(emptyList()))
    }
}
