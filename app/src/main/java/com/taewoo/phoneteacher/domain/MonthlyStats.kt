package com.taewoo.phoneteacher.domain

import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/** 통계용 판매 1건: 언제 팔았는지, 매입가, 순이익만 있으면 됨 */
data class SoldRecord(val soldAt: Long, val buyPrice: Long, val profit: Long)

data class MonthStat(
    val month: YearMonth,
    val count: Int,              // 판매 건수
    val buyTotal: Long,          // 매입가 합계
    val profitTotal: Long,       // 순이익 합계
    val marginPercent: Double?   // 평균 수익률 = 순이익 합계 ÷ 매입가 합계 × 100 (매입가 합계 0이면 null)
)

/**
 * 월별 수익 통계 (중간보고서 FR-09)
 * 평균 수익률은 건별 수익률의 평균이 아니라 '합계 ÷ 합계'로 계산:
 * 5만원짜리 폰 100% 이익과 100만원짜리 폰 5% 이익을 단순 평균(52.5%)하면 실제보다 크게 부풀려지기 때문
 */
object MonthlyStats {
    fun byMonth(records: List<SoldRecord>, zone: ZoneId = ZoneId.of("Asia/Seoul")): List<MonthStat> =
        records
            .groupBy { YearMonth.from(Instant.ofEpochMilli(it.soldAt).atZone(zone)) }
            .map { (month, list) -> summarize(month, list) }
            .sortedByDescending { it.month }   // 최근 달이 위로

    fun total(records: List<SoldRecord>): MonthStat? =
        if (records.isEmpty()) null else summarize(YearMonth.of(2000, 1), records)

    private fun summarize(month: YearMonth, list: List<SoldRecord>): MonthStat {
        val buy = list.sumOf { it.buyPrice }
        val profit = list.sumOf { it.profit }
        return MonthStat(month, list.size, buy, profit, if (buy == 0L) null else profit * 100.0 / buy)
    }
}
