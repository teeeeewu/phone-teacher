package com.taewoo.phoneteacher.domain

// 수수료율은 여기 한 곳에서만 관리. 바뀌면 이 파일만 고치면 됨
enum class Platform(val displayName: String, val feeRate: Double) {
    BUNJANG("번개장터", 0.03),      // TODO: 실제 수수료율 확인해서 고칠 것
    JOONGGONARA("중고나라", 0.03),  // TODO: 실제 수수료율 확인해서 고칠 것
    DIRECT("직거래", 0.0)
}
