package com.taewoo.phoneteacher

import com.taewoo.phoneteacher.domain.PriceAlert
import com.taewoo.phoneteacher.domain.StockModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PriceAlertTest {
    @Test fun 띄어쓰기_영문_표기가_달라도_매칭() {
        assertEquals("iphone-6s_32gb", PriceAlert.matchKey("iPhone6S", "32gb"))
        assertEquals("galaxy-s23_256gb", PriceAlert.matchKey("갤럭시S23 블랙", ""))
    }

    @Test fun 더_긴_이름을_우선() {
        assertEquals("iphone-15pro_128gb", PriceAlert.matchKey("아이폰 15 Pro", "128GB"))
        assertEquals("iphone-15_128gb", PriceAlert.matchKey("아이폰 15", "128GB"))
    }

    @Test fun 용량이_다르면_매칭_안함() {
        assertNull(PriceAlert.matchKey("아이폰 6s", "64GB"))
    }

    @Test fun 하락_기준_이하만_알림_재고_대수_합산() {
        val stock = listOf(StockModel("갤럭시 S23", "256GB"), StockModel("갤럭시S23", ""), StockModel("아이폰 6s", "32GB"))
        val r = PriceAlert.check(stock, mapOf("galaxy-s23_256gb" to -0.04, "iphone-6s_32gb" to -0.01))
        assertEquals(1, r.size)
        assertEquals(2, r[0].stockCount)
    }

    @Test fun 정확히_마이너스3퍼센트도_알림() {
        assertEquals(1, PriceAlert.check(listOf(StockModel("아이폰 6s", "")), mapOf("iphone-6s_32gb" to -0.03)).size)
    }

    @Test fun 변동률_없거나_목록에_없는_기종은_무시() {
        val r = PriceAlert.check(listOf(StockModel("아이폰 6s", ""), StockModel("샤오미 14", "")), mapOf("iphone-6s_32gb" to null))
        assertTrue(r.isEmpty())
    }
}
