package com.taewoo.phoneteacher.domain

import java.math.BigDecimal
import java.math.RoundingMode

class BuyPriceRecommender {

    /**
     * 최대 매입가 = 판매완료 중앙값 × 상태계수 × (1 − 수수료율) ÷ (1 + 목표수익률)
     * 천 원 단위 내림. 데이터가 부족하면 null (버그가 아니라 정상 상황이라 예외 대신 null)
     */
    fun recommend(
        soldMedian: Long,     // 판매완료 시세 중앙값 (원)
        soldCount: Int,       // 판매완료 매물 수
        grade: Grade,
        feeRate: Double,
        targetMargin: Double  // 0.2 = 20%
    ): Long? {
        // 들어오면 안 되는 값 → 예외 (코드 버그)
        require(soldMedian >= 0) { "시세는 음수면 안됨: $soldMedian" }
        require(soldCount >= 0) { "매물 수는 음수면 안됨: $soldCount" }
        require(feeRate in 0.0..1.0) { "수수료는 0~1: $feeRate" }
        require(targetMargin >= 0.0) { "목표 수익률은 0 이상: $targetMargin" }

        // 매물이 적은 건 정상 상황 → null (화면에서 '데이터 부족' 표시)
        if (soldCount < MarketRules.MIN_SOLD_COUNT) return null

        // 예상 판매가 S = 중앙값 × 상태계수
        val expectedSell = soldMedian.toBigDecimal()
            .multiply(grade.factor.toBigDecimal())

        // 수수료 떼고 받을 돈
        val afterFee = expectedSell
            .multiply(BigDecimal.ONE - feeRate.toBigDecimal())

        // (1 + 목표수익률)로 나누기. 나누기는 끝없는 소수가 나올 수 있어서 자릿수·처리방법을 꼭 지정
        val maxBuy = afterFee
            .divide(BigDecimal.ONE + targetMargin.toBigDecimal(), 0, RoundingMode.FLOOR)

        // 천 원 단위 내림: setScale(-3) = 소수점 왼쪽 3자리까지 자름
        return maxBuy.setScale(-3, RoundingMode.FLOOR).toLong()
    }
}
