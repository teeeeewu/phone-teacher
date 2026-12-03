package com.taewoo.phoneteacher.domain

import java.math.BigDecimal
import java.math.RoundingMode

data class ProfitResult(
    val profit: Long,          // 순이익 (원)
    val marginPercent: Double?  // 수익률 (%), 매입가 0원이면 계산 불가라 null
)

class ProfitCalculator {
    fun calculate(sellPrice: Long, feeRate: Double, buyPrice: Long): ProfitResult {
        require(sellPrice >= 0) { "판매값은 음수면 안됨: $sellPrice" }
        require(feeRate in 0.0..1.0) { "수수료는 0~1: $feeRate" }   // 직거래(0%)도 허용해야 해서 0 포함
        require(buyPrice >= 0) { "구입가는 음수면 안됨: $buyPrice" }

        // 수수료 뗀 금액: Double은 0.97 같은 소수를 정확히 못 담아서 BigDecimal로 계산 후 원 미만 내림(보수적)
        val afterFee = BigDecimal.valueOf(sellPrice)
            .multiply(BigDecimal.ONE - BigDecimal.valueOf(feeRate))
            .setScale(0, RoundingMode.FLOOR)
            .toLong()

        val profit = afterFee - buyPrice
        // 매입가 0원(공짜로 받은 폰)이면 0으로 나눌 수 없으니 수익률은 계산 불가(null)
        val marginPercent = if (buyPrice == 0L) null else profit * 100.0 / buyPrice

        return ProfitResult(profit, marginPercent)
    }
}
