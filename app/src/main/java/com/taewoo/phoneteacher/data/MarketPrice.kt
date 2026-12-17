package com.taewoo.phoneteacher.data

/** 추세 차트의 점 하나: 날짜(yyyy-MM-dd)와 그날의 A급 중앙값 */
data class TrendPoint(val date: String, val median: Long)

/**
 * 기종 1개의 시세 (Python 파이프라인이 계산해서 prices/{key} 에 저장한 값)
 * 전부 A급 환산 기준. 등급별 가격은 앱에서 상태계수를 곱함
 * median 이 null 이면 '데이터 부족' (5건 미만 등) → 추천 안 함
 */
data class MarketPrice(
    val modelKey: String,
    val median: Long?,
    val p25: Long?,
    val p75: Long?,
    val sampleCount: Int,
    val sellerCount: Int,
    val outlierCount: Int,
    val change7d: Double?,      // -0.035 = 7일간 -3.5%
    val residualRate: Double?,  // 중앙값 ÷ 출고가
    val source: String?,        // MANUAL_SEED / USER_TRANSACTION / MIXED
    val updatedAt: String?,
    val demo: Boolean = false,  // 초기 데이터가 시연용 가상 데이터인 기종
    val trend: List<TrendPoint> = emptyList(),   // 최근 30일 날짜별 중앙값 (추세 차트)
    val historySource: String? = null            // SERVER = 매일 저장된 이력, REBUILT = 판매일로 재계산한 이력
) {
    val hasPrice: Boolean get() = median != null && p25 != null && p75 != null

    val sourceLabel: String
        get() = when (source) {
            "MANUAL_SEED" -> "초기 기준 데이터"
            "USER_TRANSACTION" -> "리셀러 실거래"
            "MIXED" -> "초기 데이터 + 리셀러 실거래"
            else -> "데이터 없음"
        }
}
