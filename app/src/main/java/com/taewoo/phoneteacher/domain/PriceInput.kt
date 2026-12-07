package com.taewoo.phoneteacher.domain

/**
 * 사용자가 친 가격 글자 → 원 단위 Long
 * "550,000" / "550000원" / " 550 000 " 모두 550000으로 바꿈
 * 숫자가 아니거나, 비었거나, 너무 크면 null (화면에서 '가격을 확인해 주세요' 표시)
 */
object PriceInput {
    const val MAX_PRICE = 100_000_000L   // 1억 원 넘는 폰은 없다고 보고 오타로 처리

    fun parse(text: String): Long? {
        val cleaned = text.replace(",", "").replace(" ", "").removeSuffix("원")
        if (cleaned.isEmpty() || !cleaned.all { it.isDigit() }) return null
        if (cleaned.length > 9) return null          // Long 넘침 방지 + 1억 초과 컷
        val value = cleaned.toLong()
        return if (value > MAX_PRICE) null else value
    }
}

// 550000 → "550,000원"
fun Long.toWon(): String = "%,d원".format(this)
