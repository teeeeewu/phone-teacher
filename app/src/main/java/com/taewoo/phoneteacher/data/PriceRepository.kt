package com.taewoo.phoneteacher.data

import android.content.Context
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * 시세 저장소
 * 1순위: Firestore prices 컬렉션 (매일 파이프라인이 갱신)
 * 2순위: 앱에 포함된 assets/prices.json (파이프라인 결과 스냅샷)
 *        → Firestore 업로드 전이거나 오프라인일 때도 시세 화면이 동작하게
 */
class PriceRepository(
    private val context: Context,
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    data class Result(val prices: Map<String, MarketPrice>, val fromServer: Boolean)

    suspend fun load(): Result {
        val server = runCatching {
            db.collection("prices").get().await().documents.associate { it.id to it.toMarketPrice() }
        }.getOrNull()
        if (!server.isNullOrEmpty() && server.values.any { it.hasPrice }) return Result(server, true)
        return Result(loadBundled(), false)
    }

    private suspend fun loadBundled(): Map<String, MarketPrice> = withContext(Dispatchers.IO) {
        runCatching {
            val text = context.assets.open("prices.json").bufferedReader().use { it.readText() }
            val root = JSONObject(text)
            root.keys().asSequence().associateWith { key -> root.getJSONObject(key).toMarketPrice(key) }
        }.getOrDefault(emptyMap())
    }
}

private fun DocumentSnapshot.toMarketPrice() = MarketPrice(
    modelKey = id,
    median = getLong("median"),
    p25 = getLong("p25"),
    p75 = getLong("p75"),
    sampleCount = getLong("sampleCount")?.toInt() ?: 0,
    sellerCount = getLong("sellerCount")?.toInt() ?: 0,
    outlierCount = getLong("outlierCount")?.toInt() ?: 0,
    change7d = getDouble("change7d"),
    residualRate = getDouble("residualRate"),
    source = getString("source"),
    updatedAt = getTimestamp("updatedAt")?.toDate()?.let {
        java.text.SimpleDateFormat("MM/dd HH:mm", java.util.Locale.KOREA).format(it)
    },
    demo = getBoolean("demo") ?: false,
    trend = (get("trend") as? List<*>).orEmpty().mapNotNull { e ->
        val m = e as? Map<*, *> ?: return@mapNotNull null
        val d = m["date"] as? String ?: return@mapNotNull null
        val v = (m["median"] as? Number)?.toLong() ?: return@mapNotNull null
        TrendPoint(d, v)
    },
    historySource = getString("historySource")
)

private fun JSONObject.optLongOrNull(name: String): Long? = if (isNull(name) || !has(name)) null else getLong(name)
private fun JSONObject.optDoubleOrNull(name: String): Double? = if (isNull(name) || !has(name)) null else getDouble(name)

private fun JSONObject.toMarketPrice(key: String) = MarketPrice(
    modelKey = key,
    median = optLongOrNull("median"),
    p25 = optLongOrNull("p25"),
    p75 = optLongOrNull("p75"),
    sampleCount = optInt("sampleCount", 0),
    sellerCount = optInt("sellerCount", 0),
    outlierCount = optInt("outlierCount", 0),
    change7d = optDoubleOrNull("change7d"),
    residualRate = optDoubleOrNull("residualRate"),
    source = if (isNull("source")) null else optString("source"),
    updatedAt = if (has("generatedAt")) optString("generatedAt") else null,
    demo = optBoolean("demo", false),
    trend = optJSONArray("trend")?.let { arr ->
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            if (o.isNull("median")) null else TrendPoint(o.optString("date"), o.getLong("median"))
        }
    }.orEmpty(),
    historySource = if (isNull("historySource") || !has("historySource")) null else optString("historySource")
)
