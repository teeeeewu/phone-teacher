package com.taewoo.phoneteacher.ui.price

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.taewoo.phoneteacher.data.MarketPrice
import com.taewoo.phoneteacher.data.PriceRepository
import com.taewoo.phoneteacher.domain.BuyPriceRecommender
import com.taewoo.phoneteacher.domain.Grade
import com.taewoo.phoneteacher.domain.MarketRules
import com.taewoo.phoneteacher.domain.PhoneCatalog
import com.taewoo.phoneteacher.domain.Platform
import com.taewoo.phoneteacher.domain.PriceInput
import com.taewoo.phoneteacher.domain.SellPriceRecommender
import com.taewoo.phoneteacher.domain.SellRecommendation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PriceUiState(
    val isLoading: Boolean = true,
    val prices: Map<String, MarketPrice> = emptyMap(),
    val fromServer: Boolean = false,              // true: Firestore / false: 앱 내장 스냅샷
    val selectedKey: String = PhoneCatalog.models.first().key,
    val grade: Grade = Grade.A,
    val platform: Platform = Platform.BUNJANG,
    val marginText: String = "20",                // 목표 수익률 (%)
    val buyText: String = ""                      // 이미 산 폰이면 매입가
)

/** 화면에 보여줄 계산 결과 (상태가 바뀔 때마다 다시 계산) */
data class PriceAnalysis(
    val price: MarketPrice?,
    val maxBuyPrice: Long?,          // null = 데이터 부족 또는 입력 오류
    val marginError: String?,
    val sell: SellRecommendation?,   // 매입가를 넣어야 계산
    val isFalling: Boolean           // 7일 -3% 이하
)

class PriceViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = PriceRepository(app)
    private val buyRecommender = BuyPriceRecommender()
    private val sellRecommender = SellPriceRecommender()

    private val _state = MutableStateFlow(PriceUiState())
    val state: StateFlow<PriceUiState> = _state.asStateFlow()

    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            val result = repo.load()
            _state.update { it.copy(isLoading = false, prices = result.prices, fromServer = result.fromServer) }
        }
    }

    fun select(key: String) = _state.update { it.copy(selectedKey = key) }
    fun setGrade(g: Grade) = _state.update { it.copy(grade = g) }
    fun setPlatform(p: Platform) = _state.update { it.copy(platform = p) }
    fun setMargin(t: String) = _state.update { it.copy(marginText = t) }
    fun setBuy(t: String) = _state.update { it.copy(buyText = t) }

    // 1단계에서 만든 계산기(BuyPriceRecommender / SellPriceRecommender)를 그대로 재사용
    fun analyze(s: PriceUiState): PriceAnalysis {
        val price = s.prices[s.selectedKey]
        val margin = s.marginText.trim().toDoubleOrNull()
        val marginError = if (margin == null || margin < 0 || margin > 100) "0~100 사이 숫자로 입력해 주세요" else null
        val fee = s.platform.feeRate

        val maxBuy = if (price != null && price.hasPrice && marginError == null)
            buyRecommender.recommend(price.median!!, price.sampleCount, s.grade, fee, margin!! / 100.0)
        else null

        val buy = PriceInput.parse(s.buyText)
        val sell = if (price != null && price.hasPrice && buy != null)
            sellRecommender.recommend(
                price.p25!!, price.median!!, price.p75!!, price.sampleCount,
                price.change7d ?: 0.0, s.grade, fee, buy
            )
        else null

        val falling = price?.change7d?.let { it <= MarketRules.FALLING_THRESHOLD } ?: false
        return PriceAnalysis(price, maxBuy, marginError, sell, falling)
    }
}
