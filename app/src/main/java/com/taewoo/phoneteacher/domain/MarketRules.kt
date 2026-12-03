package com.taewoo.phoneteacher.domain

// 시세 관련 규칙 숫자는 여기 한 곳에서 관리
object MarketRules {
    const val MIN_SOLD_COUNT = 5          // 판매완료 매물이 이보다 적으면 '데이터 부족'
    const val FALLING_THRESHOLD = -0.03   // 7일 변동률이 이 이하면 '빠른 판매' 추천 (슬라이드 17)
}
