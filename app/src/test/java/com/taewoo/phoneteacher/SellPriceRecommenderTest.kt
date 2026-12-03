package com.taewoo.phoneteacher

import com.taewoo.phoneteacher.domain.Grade
import com.taewoo.phoneteacher.domain.SellPriceRecommender
import com.taewoo.phoneteacher.domain.SellStrategy
import org.junit.Assert.*
import org.junit.Test

class SellPriceRecommenderTest {
    private val rec = SellPriceRecommender()

    // 기본 상황: 판매완료 52만/55만/58만, 10건, 시세 변동 없음, A급, 수수료 3%, 43만에 매입
    private fun base(
        p25: Long = 520000, median: Long = 550000, p75: Long = 580000,
        count: Int = 10, change7d: Double = 0.0, grade: Grade = Grade.A
    ) = rec.recommend(p25, median, p75, count, change7d, grade, 0.03, 430000)

    @Test
    fun `판매가 3안은 P25 중앙값 P75`() {
        val prices = base()!!.options.map { it.price }
        assertEquals(listOf(520000L, 550000L, 580000L), prices)
    }

    @Test
    fun `적정가 순이익은 슬라이드 예시와 같음`() {
        val fair = base()!!.options.first { it.strategy == SellStrategy.FAIR }
        assertEquals(103500L, fair.result.profit)   // 550000 × 0.97 − 430000
    }

    @Test
    fun `빠른 판매 순이익`() {
        val quick = base()!!.options.first { it.strategy == SellStrategy.QUICK }
        assertEquals(74400L, quick.result.profit)   // 520000 × 0.97 − 430000
    }

    @Test
    fun `최대 이익 순이익`() {
        val max = base()!!.options.first { it.strategy == SellStrategy.MAX }
        assertEquals(132600L, max.result.profit)    // 580000 × 0.97 − 430000
    }

    @Test
    fun `7일 시세 -3점2퍼면 빠른 판매 추천`() {
        assertEquals(SellStrategy.QUICK, base(change7d = -0.032)!!.recommended)
    }

    @Test
    fun `7일 시세 정확히 -3퍼도 빠른 판매 추천 (경계값)`() {
        assertEquals(SellStrategy.QUICK, base(change7d = -0.03)!!.recommended)
    }

    @Test
    fun `7일 시세 -2점9퍼면 적정가 추천`() {
        assertEquals(SellStrategy.FAIR, base(change7d = -0.029)!!.recommended)
    }

    @Test
    fun `B급은 시세에 0점9 곱함`() {
        val prices = base(grade = Grade.B)!!.options.map { it.price }
        assertEquals(listOf(468000L, 495000L, 522000L), prices)
    }

    @Test
    fun `판매가는 천원 단위 내림`() {
        val fair = base(median = 555555)!!.options.first { it.strategy == SellStrategy.FAIR }
        assertEquals(555000L, fair.price)
    }

    @Test
    fun `판매완료 4건이면 데이터 부족 null`() {
        assertNull(base(count = 4))
    }

    @Test
    fun `P25가 중앙값보다 크면 예외`() {
        assertThrows(IllegalArgumentException::class.java) {
            base(p25 = 600000)
        }
    }
}
