package com.taewoo.phoneteacher.domain

import java.math.RoundingMode

enum class SellStrategy(val displayName: String) {
    QUICK("빠른 판매"),   // 판매완료 하위 25% 가격 (P25)
    FAIR("적정가"),       // 판매완료 중앙값
    MAX("높게 받기")      // 판매완료 상위 25% 가격 (P75). 이익 "보장" 아님 → 판매까지 오래 걸릴 수 있음
}

data class SellOption(
    val strategy: SellStrategy,
    val price: Long,            // 추천 판매가 (천 원 단위)
    val result: ProfitResult    // 이 가격에 팔았을 때 순이익·수익률
)

data class SellRecommendation(
    val options: List<SellOption>,   // QUICK, FAIR, MAX 순서
    val recommended: SellStrategy    // 시세 하락 중이면 QUICK, 아니면 FAIR
)

class SellPriceRecommender(
    private val calculator: ProfitCalculator = ProfitCalculator()   // 순이익 계산은 기존 계산기 재사용
) {
    fun recommend(
        soldP25: Long,       // 최근 30일 판매완료 하위 25%
        soldMedian: Long,    // 최근 30일 판매완료 중앙값
        soldP75: Long,       // 최근 30일 판매완료 상위 25%
        soldCount: Int,
        change7d: Double,    // 7일 변동률 (-0.032 = -3.2%)
        grade: Grade,
        feeRate: Double,
        buyPrice: Long
    ): SellRecommendation? {
        require(soldP25 >= 0) { "P25는 음수면 안됨: $soldP25" }
        require(soldP25 <= soldMedian && soldMedian <= soldP75) {
            "P25 ≤ 중앙값 ≤ P75 여야 함: $soldP25 / $soldMedian / $soldP75"
        }
        require(soldCount >= 0) { "매물 수는 음수면 안됨: $soldCount" }

        if (soldCount < MarketRules.MIN_SOLD_COUNT) return null

        val options = listOf(
            SellStrategy.QUICK to soldP25,
            SellStrategy.FAIR to soldMedian,
            SellStrategy.MAX to soldP75
        ).map { (strategy, marketPrice) ->
            val price = adjustByGrade(marketPrice, grade)
            SellOption(strategy, price, calculator.calculate(price, feeRate, buyPrice))
        }

        val recommended =
            if (change7d <= MarketRules.FALLING_THRESHOLD) SellStrategy.QUICK else SellStrategy.FAIR

        return SellRecommendation(options, recommended)
    }

    // 시세 × 상태계수, 판매글에 올릴 가격이라 천 원 단위로 내림
    private fun adjustByGrade(marketPrice: Long, grade: Grade): Long =
        marketPrice.toBigDecimal()
            .multiply(grade.factor.toBigDecimal())
            .setScale(-3, RoundingMode.FLOOR)
            .toLong()
}
