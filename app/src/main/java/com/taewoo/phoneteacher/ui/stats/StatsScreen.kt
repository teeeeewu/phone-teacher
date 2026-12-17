package com.taewoo.phoneteacher.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.taewoo.phoneteacher.domain.MonthStat
import com.taewoo.phoneteacher.domain.MonthlyStats
import com.taewoo.phoneteacher.domain.toWon
import com.taewoo.phoneteacher.ui.inventory.InventoryViewModel
import kotlin.math.abs

private val ProfitColor = Color(0xFF2E7D32)
private val LossColor = Color(0xFFC62828)

/** 월별 수익 통계 (중간보고서 FR-09). 재고 화면과 같은 ViewModel(key = uid)을 써서 목록을 다시 불러오지 않음 */
@Composable
fun StatsScreen(
    uid: String,
    modifier: Modifier = Modifier,
    vm: InventoryViewModel = viewModel(key = uid)
) {
    val state by vm.state.collectAsState()
    val records = state.soldRecords
    val months = MonthlyStats.byMonth(records)
    val total = MonthlyStats.total(records)

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text("수익 통계", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 12.dp))
        Spacer(Modifier.height(8.dp))

        when {
            state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            total == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("판매완료한 폰이 없어요. 재고 탭에서 '판매 처리'를 하면 여기 쌓여요")
            }
            else -> {
                TotalCard(total)
                Spacer(Modifier.height(12.dp))
                Text("월별 순이익", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                // 막대 길이는 가장 큰 달(절댓값) 기준 비율
                val maxAbs = months.maxOf { abs(it.profitTotal) }.coerceAtLeast(1L)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(months, key = { it.month.toString() }) { m -> MonthRow(m, maxAbs) }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }
}

@Composable
private fun TotalCard(t: MonthStat) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("전체", style = MaterialTheme.typography.bodySmall)
            Text(
                "순이익 ${t.profitTotal.toWon()}",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = if (t.profitTotal >= 0) ProfitColor else LossColor
            )
            Text("판매 ${t.count}건 · 매입 합계 ${t.buyTotal.toWon()} · 평균 수익률 ${t.marginPercent.pct()}")
        }
    }
}

@Composable
private fun MonthRow(m: MonthStat, maxAbs: Long) {
    val color = if (m.profitTotal >= 0) ProfitColor else LossColor
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${m.month.year}.${"%02d".format(m.month.monthValue)}", fontWeight = FontWeight.Bold, modifier = Modifier.width(72.dp))
            Box(Modifier.weight(1f).height(18.dp)) {
                val ratio = (abs(m.profitTotal).toFloat() / maxAbs).coerceIn(0.02f, 1f)
                Box(
                    Modifier.fillMaxHeight().fillMaxWidth(ratio)
                        .clip(RoundedCornerShape(4.dp)).background(color)
                )
            }
        }
        Text(
            "${m.count}건 · 순이익 ${m.profitTotal.toWon()} · 수익률 ${m.marginPercent.pct()}",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(start = 72.dp)
        )
    }
}

private fun Double?.pct(): String = this?.let { "%.1f%%".format(it) } ?: "-"
