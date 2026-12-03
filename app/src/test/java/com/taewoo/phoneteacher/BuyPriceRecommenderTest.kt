package com.taewoo.phoneteacher

import com.taewoo.phoneteacher.domain.BuyPriceRecommender
import com.taewoo.phoneteacher.domain.Grade
import com.taewoo.phoneteacher.domain.ProfitCalculator
import org.junit.Assert.*
import org.junit.Test

class BuyPriceRecommenderTest {
    private val rec = BuyPriceRecommender()

    // 1. 슬라이드 16 예시
    @Test
    fun `슬라이드 예시 - 55만 A급 수수료3퍼 목표20퍼`() {
        val r = rec.recommend(550000, 10, Grade.A, 0.03, 0.2)
        assertEquals(444000L, r)   // 550000 × 1.00 × 0.97 ÷ 1.2 = 444583.33 → 444000
    }

    // 2. 추천가에 사서 시세대로 팔면 목표 수익률 이상 나와야 함 (추천기 + 계산기 같이 검산)
    @Test
    fun `추천가에 매입하면 목표 수익률 달성`() {
        val buy = rec.recommend(550000, 10, Grade.A, 0.03, 0.2)!!
        val profit = ProfitCalculator().calculate(550000, 0.03, buy)
        assertEquals(89500L, profit.profit)
        assertTrue(profit.marginPercent!! >= 20.0)   // 20.16%
    }

    // 3~5. 등급별
    @Test
    fun `S급은 시세보다 비싸게 팔려서 더 높게 매입 가능`() {
        assertEquals(466000L, rec.recommend(550000, 10, Grade.S, 0.03, 0.2))  // 577500 × 0.97 ÷ 1.2 = 466812.5
    }

    @Test
    fun `B급`() {
        assertEquals(400000L, rec.recommend(550000, 10, Grade.B, 0.03, 0.2))  // 495000 × 0.97 ÷ 1.2 = 400125
    }

    @Test
    fun `C급`() {
        assertEquals(355000L, rec.recommend(550000, 10, Grade.C, 0.03, 0.2))  // 440000 × 0.97 ÷ 1.2 = 355666.67
    }

    // 6. 천 원 단위 내림 확인
    @Test
    fun `수수료0 목표0이면 시세를 천원단위로 내린 값`() {
        assertEquals(555000L, rec.recommend(555555, 10, Grade.A, 0.0, 0.0))
    }

    // 7~8. 데이터 부족 경계값: 4건은 null, 5건부터 추천
    @Test
    fun `판매완료 4건이면 데이터 부족 null`() {
        assertNull(rec.recommend(550000, 4, Grade.A, 0.03, 0.2))
    }

    @Test
    fun `판매완료 5건이면 추천함`() {
        assertNotNull(rec.recommend(550000, 5, Grade.A, 0.03, 0.2))
    }

    // 9~10. 잘못된 입력
    @Test
    fun `시세 음수면 예외`() {
        assertThrows(IllegalArgumentException::class.java) {
            rec.recommend(-1, 10, Grade.A, 0.03, 0.2)
        }
    }

    @Test
    fun `목표수익률 음수면 예외`() {
        assertThrows(IllegalArgumentException::class.java) {
            rec.recommend(550000, 10, Grade.A, 0.03, -0.1)
        }
    }
}
