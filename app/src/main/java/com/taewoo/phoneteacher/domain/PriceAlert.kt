package com.taewoo.phoneteacher.domain

/**
 * 시세 하락 알림 (중간보고서 FR-08)
 * 재고의 모델명은 사용자가 자유롭게 적으므로("아이폰6s", "iPhone 6S" 등) 기종 목록과 맞춰본 뒤,
 * 그 기종의 7일 변동률이 FALLING_THRESHOLD(−3%) 이하면 알림 대상
 */
data class StockModel(val modelName: String, val storage: String)

data class FallingAlert(val modelKey: String, val label: String, val change7d: Double, val stockCount: Int)

object PriceAlert {

    private val aliases = mapOf("iphone" to "아이폰", "galaxy" to "갤럭시", "flip" to "플립")

    private fun normalize(s: String): String {
        var t = s.lowercase().replace(" ", "").replace("(", "").replace(")", "")
        aliases.forEach { (en, ko) -> t = t.replace(en, ko) }
        return t
    }

    /** 재고 모델명 → 기종 key. 여러 개가 맞으면 가장 긴 이름(아이폰 15 Pro > 아이폰 15). 용량이 적혀 있으면 용량도 일치해야 함 */
    fun matchKey(modelName: String, storage: String): String? {
        val name = normalize(modelName)
        val cap = normalize(storage)
        return PhoneCatalog.models
            .filter { name.contains(normalize(it.name)) }
            .filter { cap.isEmpty() || normalize(it.storage) == cap }
            .maxByOrNull { normalize(it.name).length }
            ?.key
    }

    fun check(stock: List<StockModel>, change7d: Map<String, Double?>): List<FallingAlert> =
        stock.mapNotNull { matchKey(it.modelName, it.storage) }
            .groupingBy { it }.eachCount()
            .mapNotNull { (key, count) ->
                val c = change7d[key] ?: return@mapNotNull null
                if (c > MarketRules.FALLING_THRESHOLD) return@mapNotNull null
                FallingAlert(key, PhoneCatalog.find(key)?.label ?: key, c, count)
            }
            .sortedBy { it.change7d }   // 많이 떨어진 기종부터
}
