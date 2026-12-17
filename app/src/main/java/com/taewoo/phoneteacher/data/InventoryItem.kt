package com.taewoo.phoneteacher.data

import com.taewoo.phoneteacher.domain.Grade
import com.taewoo.phoneteacher.domain.Platform
import com.taewoo.phoneteacher.domain.ProfitCalculator
import com.taewoo.phoneteacher.domain.ProfitResult

/**
 * 재고 폰 1대 = Firestore 문서 1개 (users/{uid}/inventory/{id})
 * Firestore 변환은 InventoryRepository에서 직접 함 → 이 클래스는 Firebase를 모름
 */
data class InventoryItem(
    val id: String = "",              // Firestore 문서 ID
    val modelName: String,            // 예: 갤럭시 S23
    val storage: String = "",         // 예: 256GB
    val grade: Grade = Grade.A,
    val buyPrice: Long,
    val buyAt: Long = System.currentTimeMillis(),   // 매입 시각 (밀리초)
    val sellPrice: Long? = null,      // null = 아직 재고
    val sellPlatform: Platform? = null,
    val soldAt: Long? = null,
    val memo: String = "",
    val listingText: String = "",     // 저장한 판매글 (없으면 빈 문자열)
    val imageBase64: String = ""      // 압축한 사진 (없으면 빈 문자열)
) {
    val isSold: Boolean get() = sellPrice != null

    // 판매된 폰만 순이익 계산 (1단계 계산기 재사용)
    fun profit(calculator: ProfitCalculator = ProfitCalculator()): ProfitResult? {
        val price = sellPrice ?: return null
        val platform = sellPlatform ?: Platform.DIRECT
        return calculator.calculate(price, platform.feeRate, buyPrice)
    }
}
