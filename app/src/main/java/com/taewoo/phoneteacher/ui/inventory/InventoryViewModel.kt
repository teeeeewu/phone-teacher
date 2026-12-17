package com.taewoo.phoneteacher.ui.inventory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.taewoo.phoneteacher.data.InventoryItem
import com.taewoo.phoneteacher.data.InventoryRepository
import com.taewoo.phoneteacher.data.ListingWriter
import com.taewoo.phoneteacher.domain.ListingInput
import com.taewoo.phoneteacher.domain.Grade
import com.taewoo.phoneteacher.domain.Platform
import com.taewoo.phoneteacher.domain.PriceInput
import com.taewoo.phoneteacher.domain.SoldRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class InventoryFilter(val displayName: String) {
    IN_STOCK("재고"),
    SOLD("판매완료"),
    ALL("전체")
}

data class InventoryUiState(
    val items: List<InventoryItem> = emptyList(),
    val filter: InventoryFilter = InventoryFilter.IN_STOCK,
    val query: String = "",          // 검색어: 모델명·용량·메모에서 찾음
    val isLoading: Boolean = true,
    val errorMessage: String? = null
) {
    val visibleItems: List<InventoryItem>
        get() = when (filter) {
            InventoryFilter.IN_STOCK -> items.filter { !it.isSold }
            InventoryFilter.SOLD -> items.filter { it.isSold }
            InventoryFilter.ALL -> items
        }.filter { it.matches(query) }

    // 통계 화면용: 판매완료된 폰만 (판매 시각이 없는 옛 기록은 제외)
    val soldRecords: List<SoldRecord>
        get() = items.mapNotNull { item ->
            val soldAt = item.soldAt ?: return@mapNotNull null
            val profit = item.profit()?.profit ?: return@mapNotNull null
            SoldRecord(soldAt, item.buyPrice, profit)
        }
    val stockCount: Int get() = items.count { !it.isSold }
    val stockBuyTotal: Long get() = items.filter { !it.isSold }.sumOf { it.buyPrice }   // 재고에 묶인 돈
}

class InventoryViewModel(
    private val repo: InventoryRepository = InventoryRepository(),
    private val writer: ListingWriter = ListingWriter()
) : ViewModel() {

    private val _state = MutableStateFlow(InventoryUiState())
    val state: StateFlow<InventoryUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            repo.observeAll()
                .catch { e -> _state.update { it.copy(isLoading = false, errorMessage = "목록을 못 불러왔어요: ${e.localizedMessage}") } }
                .collect { list -> _state.update { it.copy(items = list, isLoading = false) } }
        }
    }

    fun setFilter(filter: InventoryFilter) = _state.update { it.copy(filter = filter) }
    fun setQuery(query: String) = _state.update { it.copy(query = query) }
    fun clearError() = _state.update { it.copy(errorMessage = null) }

    /** 입력이 잘못됐으면 에러 문구를 돌려주고 저장 안 함. 맞으면 저장 시작하고 null */
    fun addItem(modelName: String, storage: String, grade: Grade, buyPriceText: String, memo: String, imageBase64: String = ""): String? {
        val name = modelName.trim()
        checkName(name)?.let { return it }
        val price = PriceInput.parse(buyPriceText) ?: return "매입가를 숫자로 입력해 주세요"

        save { repo.add(InventoryItem(modelName = name, storage = storage.trim(), grade = grade, buyPrice = price, memo = memo.trim(), imageBase64 = imageBase64)) }
        return null
    }

    /** 등록과 같은 검사를 거친 뒤 기본 정보만 수정 */
    fun editItem(item: InventoryItem, modelName: String, storage: String, grade: Grade, buyPriceText: String, memo: String, imageBase64: String = item.imageBase64): String? {
        val name = modelName.trim()
        checkName(name)?.let { return it }
        val price = PriceInput.parse(buyPriceText) ?: return "매입가를 숫자로 입력해 주세요"

        save { repo.update(item.id, name, storage.trim(), grade, price, memo.trim(), imageBase64) }
        return null
    }

    private fun checkName(name: String): String? = when {
        name.isEmpty() -> "모델명을 입력해 주세요"
        name.length > 50 -> "모델명이 너무 길어요 (50자 이하)"
        else -> null
    }

    fun sell(item: InventoryItem, sellPriceText: String, platform: Platform): String? {
        val price = PriceInput.parse(sellPriceText) ?: return "판매가를 숫자로 입력해 주세요"
        save { repo.markSold(item.id, price, platform) }
        return null
    }

    fun delete(item: InventoryItem) = save { repo.delete(item.id) }

    /** 판매글 초안 생성 (Gemini → 실패 시 템플릿). 가격 칸이 비었거나 잘못되면 가격 없이 작성 */
    fun writeListing(item: InventoryItem, priceText: String, platform: Platform, onDone: (ListingWriter.Result) -> Unit) {
        val input = ListingInput(item.modelName, item.storage, item.grade, PriceInput.parse(priceText), item.memo, platform)
        viewModelScope.launch { onDone(writer.write(input)) }
    }

    fun saveListing(item: InventoryItem, text: String): String? {
        val t = text.trim()
        if (t.isEmpty()) return "판매글이 비어 있어요"
        if (t.length > 2000) return "판매글이 너무 길어요 (2000자 이하)"
        save { repo.saveListing(item.id, t) }
        return null
    }

    // 저장 공통 처리: 실패하면 화면에 에러 표시. 목록은 실시간 구독이라 성공하면 자동 갱신
    private fun save(action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(errorMessage = "저장 실패: ${e.localizedMessage}") }
            }
        }
    }
}

// 공백으로 나눈 단어가 전부 들어 있으면 일치 (예: "s23 256" → 갤럭시 S23 · 256GB). 대소문자 무시
private fun InventoryItem.matches(query: String): Boolean {
    val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return true
    val text = "$modelName $storage ${grade.name} $memo".lowercase().replace(" ", "")
    return words.all { text.contains(it) }
}
