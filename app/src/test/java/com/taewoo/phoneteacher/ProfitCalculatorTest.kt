package com.taewoo.phoneteacher

import com.taewoo.phoneteacher.domain.Platform
import com.taewoo.phoneteacher.domain.ProfitCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class ProfitCalculatorTest {
    private val calc = ProfitCalculator()

    // 1. 슬라이드 16 예시 그대로
    @Test
    fun `슬라이드 예시 - 55만 판매 3퍼 43만 매입`() {
        val r = calc.calculate(550000, 0.03, 430000)
        assertEquals(103500L, r.profit)               // 550000 × 0.97 − 430000
        assertEquals(24.07, r.marginPercent!!, 0.01)  // 103500 ÷ 430000 × 100
    }

    // 2. 직거래 = 수수료 0%
    @Test
    fun `수수료 0퍼면 판매가 그대로 받음`() {
        val r = calc.calculate(550000, Platform.DIRECT.feeRate, 430000)
        assertEquals(120000L, r.profit)               // 550000 − 430000
        assertEquals(27.91, r.marginPercent!!, 0.01)  // 120000 ÷ 430000 × 100
    }

    // 3. 싸게 판 경우 → 순이익 음수
    @Test
    fun `손실 거래면 순이익 음수`() {
        val r = calc.calculate(400000, 0.03, 430000)
        assertEquals(-42000L, r.profit)               // 400000 × 0.97 = 388000 − 430000
        assertEquals(-9.77, r.marginPercent!!, 0.01)
    }

    // 4. 공짜로 받은 폰 → 수익률은 계산 불가
    @Test
    fun `매입가 0원이면 수익률 null`() {
        val r = calc.calculate(100000, 0.03, 0)
        assertEquals(97000L, r.profit)
        assertNull(r.marginPercent)
    }

    // 5. Double이었으면 1원 틀리는 케이스 (BigDecimal 쓰는 이유)
    @Test
    fun `소수 오차 없이 계산 - 200만 수수료 7퍼`() {
        val r = calc.calculate(2000000, 0.07, 0)
        assertEquals(1860000L, r.profit)              // Double이면 1859999가 나옴
    }

    // 6. 원 미만은 내림 (보수적 계산)
    @Test
    fun `원 미만은 버림`() {
        val r = calc.calculate(550001, 0.03, 0)
        assertEquals(533500L, r.profit)               // 533500.97 → 533500
    }

    // 7~9. 잘못된 입력은 require가 막아야 함
    @Test
    fun `판매가 음수면 예외`() {
        assertThrows(IllegalArgumentException::class.java) {
            calc.calculate(-1, 0.03, 430000)
        }
    }

    @Test
    fun `매입가 음수면 예외`() {
        assertThrows(IllegalArgumentException::class.java) {
            calc.calculate(550000, 0.03, -1)
        }
    }

    @Test
    fun `수수료율 1 초과면 예외`() {
        assertThrows(IllegalArgumentException::class.java) {
            calc.calculate(550000, 1.5, 430000)
        }
    }
}
