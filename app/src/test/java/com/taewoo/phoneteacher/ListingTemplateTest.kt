package com.taewoo.phoneteacher

import com.taewoo.phoneteacher.domain.Grade
import com.taewoo.phoneteacher.domain.ListingInput
import com.taewoo.phoneteacher.domain.ListingTemplate
import com.taewoo.phoneteacher.domain.Platform
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListingTemplateTest {
    private val base = ListingInput("아이폰 6s", "32GB", Grade.B, 95_000, "배터리 교체함", Platform.BUNJANG)

    @Test fun 제목은_기종_용량_등급() {
        assertTrue(ListingTemplate.template(base).startsWith("[제목] 아이폰 6s 32GB B급"))
    }

    @Test fun 가격과_메모가_들어감() {
        val t = ListingTemplate.template(base)
        assertTrue(t.contains("95,000원"))
        assertTrue(t.contains("배터리 교체함"))
    }

    @Test fun 가격_없으면_가격줄_생략() {
        assertFalse(ListingTemplate.template(base.copy(price = null)).contains("■ 가격"))
    }

    @Test fun 판매처별_안내문구() {
        assertTrue(ListingTemplate.template(base).contains("번개페이"))
        assertTrue(ListingTemplate.template(base.copy(platform = Platform.DIRECT)).contains("직거래"))
    }

    @Test fun 용량_비어도_공백_안생김() {
        assertTrue(ListingTemplate.template(base.copy(storage = "")).startsWith("[제목] 아이폰 6s B급"))
    }

    @Test fun 프롬프트에_지어내기_금지와_입력값() {
        val p = ListingTemplate.prompt(base)
        assertTrue(p.contains("지어내지"))
        assertTrue(p.contains("아이폰 6s 32GB"))
        assertTrue(p.contains("95,000원"))
    }
}
