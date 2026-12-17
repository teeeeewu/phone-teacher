package com.taewoo.phoneteacher.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.taewoo.phoneteacher.domain.Grade
import com.taewoo.phoneteacher.domain.Platform
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * 재고 저장소 (Repository 계층)
 * 경로: users/{로그인한 사람 uid}/inventory → 사람마다 재고가 따로 보관됨 (보안 규칙과 짝)
 */
class InventoryRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    private fun collection(): CollectionReference {
        val uid = requireNotNull(auth.currentUser?.uid) { "로그인이 필요해요" }
        return db.collection("users").document(uid).collection("inventory")
    }

    // 재고 목록을 실시간으로 받음: Firestore가 바뀔 때마다 새 목록이 흘러나옴
    fun observeAll(): Flow<List<InventoryItem>> = callbackFlow {
        val registration = collection()
            .orderBy("buyAt", Query.Direction.DESCENDING)   // 최근 매입한 게 위로
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                trySend(snapshot?.documents?.mapNotNull { it.toItem() } ?: emptyList())
            }
        awaitClose { registration.remove() }   // 화면이 사라지면 구독 해제 (안 하면 배터리·요금 낭비)
    }

    suspend fun add(item: InventoryItem) {
        collection().add(item.toMap()).await()
    }

    suspend fun markSold(id: String, sellPrice: Long, platform: Platform) {
        collection().document(id).update(
            mapOf(
                "sellPrice" to sellPrice,
                "sellPlatform" to platform.name,
                "soldAt" to System.currentTimeMillis()
            )
        ).await()
    }

    // 기본 정보만 수정. 판매 정보(sellPrice 등)는 그대로 둠
    suspend fun update(id: String, modelName: String, storage: String, grade: Grade, buyPrice: Long, memo: String, imageBase64: String) {
        collection().document(id).update(
            mapOf(
                "modelName" to modelName,
                "storage" to storage,
                "grade" to grade.name,
                "buyPrice" to buyPrice,
                "memo" to memo,
                "imageBase64" to imageBase64
            )
        ).await()
    }

    suspend fun saveListing(id: String, text: String) {
        collection().document(id).update("listingText", text).await()
    }

    suspend fun delete(id: String) {
        collection().document(id).delete().await()
    }
}

// enum은 이름(String)으로 저장: 나중에 enum 순서를 바꿔도 데이터가 안 깨짐
// null인 값은 아예 안 넣음 (보안 규칙 검사가 단순해짐)
private fun InventoryItem.toMap(): Map<String, Any> = buildMap {
    put("modelName", modelName)
    put("storage", storage)
    put("grade", grade.name)
    put("buyPrice", buyPrice)
    put("buyAt", buyAt)
    put("memo", memo)
    if (listingText.isNotEmpty()) put("listingText", listingText)
    if (imageBase64.isNotEmpty()) put("imageBase64", imageBase64)
    sellPrice?.let { put("sellPrice", it) }
    sellPlatform?.let { put("sellPlatform", it.name) }
    soldAt?.let { put("soldAt", it) }
}

// 문서 → 객체. 값이 깨진 문서는 앱이 죽지 않게 건너뜀(null)
private fun DocumentSnapshot.toItem(): InventoryItem? {
    val model = getString("modelName") ?: return null
    val buyPrice = getLong("buyPrice") ?: return null
    return InventoryItem(
        id = id,
        modelName = model,
        storage = getString("storage") ?: "",
        grade = getString("grade")?.let { runCatching { Grade.valueOf(it) }.getOrNull() } ?: Grade.A,
        buyPrice = buyPrice,
        buyAt = getLong("buyAt") ?: 0L,
        sellPrice = getLong("sellPrice"),
        sellPlatform = getString("sellPlatform")?.let { runCatching { Platform.valueOf(it) }.getOrNull() },
        soldAt = getLong("soldAt"),
        memo = getString("memo") ?: "",
        listingText = getString("listingText") ?: "",
        imageBase64 = getString("imageBase64") ?: ""
    )
}
