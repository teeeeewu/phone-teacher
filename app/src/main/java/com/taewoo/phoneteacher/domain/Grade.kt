package com.taewoo.phoneteacher.domain

// 상태 등급별 계수: A급 시세를 1.00으로 놓고 상대적으로 얼마에 팔리는지
// 초기값은 가정값. 4주 수집 후 "등급별 판매완료 중앙값 ÷ A급 중앙값"으로 재산출 (슬라이드 16)
enum class Grade(val displayName: String, val factor: Double) {
    S("S급", 1.05),
    A("A급", 1.00),
    B("B급", 0.90),
    C("C급", 0.80)
}
