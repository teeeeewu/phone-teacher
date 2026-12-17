package com.taewoo.phoneteacher.ui.price

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.taewoo.phoneteacher.data.MarketPrice
import com.taewoo.phoneteacher.domain.Grade
import com.taewoo.phoneteacher.domain.PhoneCatalog
import com.taewoo.phoneteacher.domain.Platform
import com.taewoo.phoneteacher.domain.SellOption
import com.taewoo.phoneteacher.domain.toWon

private val ProfitColor = Color(0xFF2E7D32)
private val LossColor = Color(0xFFC62828)
private val WarnBg = Color(0xFFFFF3E0)

// 번개장터 상품상태 표기와 맞춘 등급 설명
private fun Grade.hint(): String = when (this) {
    Grade.S -> "새상품"
    Grade.A -> "사용감 없음"
    Grade.B -> "사용감 적음"
    Grade.C -> "사용감 많음"
}

/**
 * 시세·가격 추천 화면 (F2·F3)
 * 기종 선택 → 시세(A급 기준) → 등급·목표 수익률로 최대 매입가 → 매입가 넣으면 판매가 3안 + 순이익
 */
@Composable
fun PriceScreen(modifier: Modifier = Modifier, vm: PriceViewModel = viewModel()) {
    val s by vm.state.collectAsState()
    val a = vm.analyze(s)
    val model = PhoneCatalog.find(s.selectedKey)

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("시세 · 가격 추천", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = vm::refresh) { Text("새로고침") }
        }
        Text(
            if (s.fromServer) "서버 시세 (매일 자동 집계)" else "앱 내장 시세 스냅샷 (서버 연결 전)",
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(12.dp))

        // 기종 선택
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PhoneCatalog.models.forEach { m ->
                val label = "${m.name} ${m.storage}"
                if (m.key == s.selectedKey) Button(onClick = {}) { Text(label) }
                else OutlinedButton(onClick = { vm.select(m.key) }) { Text(label) }
            }
        }
        Spacer(Modifier.height(12.dp))

        if (s.isLoading) {
            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Column
        }

        MarketCard(model?.label ?: s.selectedKey, a.price, model?.releasePrice)
        a.price?.let { p ->
            if (p.trend.size >= 2) {
                Spacer(Modifier.height(8.dp))
                TrendCard(p.trend, rebuilt = p.historySource == "REBUILT")
            }
        }
        if (a.isFalling) {
            Spacer(Modifier.height(8.dp))
            Card(colors = CardDefaults.cardColors(containerColor = WarnBg), modifier = Modifier.fillMaxWidth()) {
                Text(
                    "⚠ 시세 하락 중 (7일 ${pct(a.price?.change7d)}) → 보유 중이면 빠른 판매를 추천해요",
                    modifier = Modifier.padding(12.dp), color = LossColor, fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(Modifier.height(16.dp))

        // 공통 조건: 등급, 판매처
        Text("상태 등급", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Grade.entries.forEach { g ->
                val label = "${g.name} ${g.hint()}"
                if (g == s.grade) Button(onClick = {}) { Text(label, style = MaterialTheme.typography.labelSmall) }
                else OutlinedButton(onClick = { vm.setGrade(g) }) { Text(label, style = MaterialTheme.typography.labelSmall) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("판매처", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Platform.entries.forEach { p ->
                val label = "${p.displayName} 수수료 ${"%.0f".format(p.feeRate * 100)}%"
                if (p == s.platform) Button(onClick = {}) { Text(label) }
                else OutlinedButton(onClick = { vm.setPlatform(p) }) { Text(label) }
            }
        }
        Spacer(Modifier.height(16.dp))
        HorizontalDivider()
        Spacer(Modifier.height(16.dp))

        // ① 살 때: 최대 매입가
        Text("① 살 때 — 얼마까지 사도 될까?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        OutlinedTextField(
            s.marginText, vm::setMargin, label = { Text("목표 수익률 (%)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth()
        )
        a.marginError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Spacer(Modifier.height(8.dp))
        when {
            a.maxBuyPrice != null -> {
                Text("최대 매입가", style = MaterialTheme.typography.bodyMedium)
                Text(a.maxBuyPrice.toWon(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    "= 시세 ${a.price!!.median!!.toWon()} × ${s.grade.name}급 ${s.grade.factor} × (1 − 수수료 ${"%.0f".format(s.platform.feeRate * 100)}%) ÷ (1 + ${s.marginText}%) → 천 원 내림",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            a.marginError == null -> Text("데이터 부족 — 판매 기록 5건 이상부터 추천해요", color = LossColor)
        }
        Spacer(Modifier.height(16.dp))
        HorizontalDivider()
        Spacer(Modifier.height(16.dp))

        // ② 팔 때: 판매가 3안
        Text("② 팔 때 — 얼마에 올릴까?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        OutlinedTextField(
            s.buyText, vm::setBuy, label = { Text("내 매입가 (원)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        val sell = a.sell
        when {
            sell != null -> sell.options.forEach { opt ->
                SellRow(opt, recommended = opt.strategy == sell.recommended)
                Spacer(Modifier.height(6.dp))
            }
            a.price?.hasPrice != true -> Text("데이터 부족 — 판매 기록 5건 이상부터 추천해요", color = LossColor)
            else -> Text("매입가를 넣으면 판매가 3안과 순이익을 계산해요", style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun MarketCard(title: String, p: MarketPrice?, releasePrice: Long?) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (p?.demo == true) Text("※ 시연용 가상 데이터", color = LossColor, style = MaterialTheme.typography.labelMedium)
            if (p == null || !p.hasPrice) {
                Text("시세 데이터 부족", color = LossColor, fontWeight = FontWeight.Bold)
                Text(
                    if (p?.source == "MANUAL_SEED") "초기 기준 데이터 ${p.sampleCount}건 (5건 이상 쌓이면 공개)"
                    else "판매 기록 ${p?.sampleCount ?: 0}건 · 판매자 ${p?.sellerCount ?: 0}명 (5건 이상 쌓이면 공개)",
                    style = MaterialTheme.typography.bodySmall
                )
                return@Column
            }
            Text("A급 시세 (중앙값)", style = MaterialTheme.typography.bodySmall)
            Text(p.median!!.toWon(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("거래 범위  ${p.p25!!.toWon()} ~ ${p.p75!!.toWon()}  (하위 25% ~ 상위 25%)")
            Spacer(Modifier.height(4.dp))
            Text(
                "${p.sampleCount}건 기준 · 이상치 ${p.outlierCount}건 제외 · ${p.sourceLabel}",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                listOfNotNull(
                    p.change7d?.let { "7일 변동 ${pct(it)}" },
                    p.residualRate?.let { "출고가 대비 ${"%.0f".format(it * 100)}%" }
                        ?: releasePrice?.let { "출고가 ${it.toWon()}" },
                    p.updatedAt?.let { "갱신 $it" }
                ).joinToString(" · ").ifEmpty { "7일 변동: 기록 쌓이는 중" },
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun SellRow(opt: SellOption, recommended: Boolean) {
    val profit = opt.result.profit
    val margin = opt.result.marginPercent?.let { " (%.1f%%)".format(it) } ?: ""
    Card(
        Modifier.fillMaxWidth(),
        colors = if (recommended) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        else CardDefaults.cardColors()
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(opt.strategy.displayName + if (recommended) "  ★추천" else "", fontWeight = FontWeight.Bold)
                Text(opt.price.toWon())
            }
            Text(
                "순이익 ${profit.toWon()}$margin",
                color = if (profit >= 0) ProfitColor else LossColor, fontWeight = FontWeight.Bold
            )
        }
    }
}

private fun pct(v: Double?): String = v?.let { "%+.1f%%".format(it * 100) } ?: "-"
