package com.taewoo.phoneteacher

import com.taewoo.phoneteacher.domain.PriceInput
import com.taewoo.phoneteacher.domain.toWon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PriceInputTest {
    @Test fun `숫자만 입력`() = assertEquals(550000L, PriceInput.parse("550000"))
    @Test fun `쉼표 포함`() = assertEquals(550000L, PriceInput.parse("550,000"))
    @Test fun `원 붙임과 공백`() = assertEquals(550000L, PriceInput.parse(" 550 000원 "))
    @Test fun `0원 허용 (공짜로 받은 폰)`() = assertEquals(0L, PriceInput.parse("0"))
    @Test fun `빈 칸은 null`() = assertNull(PriceInput.parse(""))
    @Test fun `글자 섞이면 null`() = assertNull(PriceInput.parse("55만"))
    @Test fun `음수는 null`() = assertNull(PriceInput.parse("-1000"))
    @Test fun `1억 초과는 null`() = assertNull(PriceInput.parse("100000001"))
    @Test fun `엄청 긴 숫자도 터지지 않고 null`() = assertNull(PriceInput.parse("99999999999999999999"))
    @Test fun `원 표시`() = assertEquals("1,234,567원", 1234567L.toWon())
}
