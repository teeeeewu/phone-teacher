package com.taewoo.phoneteacher.ui.inventory

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.taewoo.phoneteacher.data.ImageCompressor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.taewoo.phoneteacher.data.InventoryItem
import com.taewoo.phoneteacher.domain.ListingTemplate
import com.taewoo.phoneteacher.domain.ListingInput
import com.taewoo.phoneteacher.domain.Grade
import com.taewoo.phoneteacher.domain.Platform
import com.taewoo.phoneteacher.domain.PriceInput
import com.taewoo.phoneteacher.domain.ProfitCalculator
import com.taewoo.phoneteacher.domain.toWon

private val ProfitColor = Color(0xFF2E7D32)   // 이익: 초록
private val LossColor = Color(0xFFC62828)     // 손해: 빨강

/**
 * 재고 화면 (F1): 목록 + 매입 등록 + 판매 처리 + 삭제
 * uid를 key로 써서 다른 계정으로 다시 로그인하면 ViewModel을 새로 만듦 (이전 사람 재고가 보이는 버그 방지)
 */
@Composable
fun InventoryScreen(
    uid: String,
    email: String?,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
    vm: InventoryViewModel = viewModel(key = uid)
) {
    val state by vm.state.collectAsState()
    var showAdd by remember { mutableStateOf(false) }
    var selling by remember { mutableStateOf<InventoryItem?>(null) }
    var deleting by remember { mutableStateOf<InventoryItem?>(null) }
    var editing by remember { mutableStateOf<InventoryItem?>(null) }
    var writing by remember { mutableStateOf<InventoryItem?>(null) }

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            // 상단: 제목 + 계정
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("내 재고", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onSignOut) { Text("로그아웃") }
            }
            Text(email ?: "", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            Text(
                "재고 ${state.stockCount}대 · 묶인 돈 ${state.stockBuyTotal.toWon()}",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(Modifier.height(8.dp))

            OutlinedTextField(
                value = state.query,
                onValueChange = vm::setQuery,
                label = { Text("검색 (예: s23 256, 아이폰)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))

            // 필터 버튼
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InventoryFilter.entries.forEach { f ->
                    if (f == state.filter) Button(onClick = {}) { Text(f.displayName) }
                    else OutlinedButton(onClick = { vm.setFilter(f) }) { Text(f.displayName) }
                }
            }

            state.errorMessage?.let {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                    TextButton(onClick = vm::clearError) { Text("닫기") }
                }
            }
            Spacer(Modifier.height(8.dp))

            when {
                state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                state.visibleItems.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(if (state.query.isBlank()) "폰이 없어요. 아래 '매입 등록'으로 추가해 보세요" else "'${state.query}'에 맞는 폰이 없어요")
                }
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.visibleItems, key = { it.id }) { item ->
                        InventoryCard(item, onSell = { selling = item }, onListing = { writing = item }, onEdit = { editing = item }, onDelete = { deleting = item })
                    }
                    item { Spacer(Modifier.height(80.dp)) }   // 버튼에 마지막 카드가 가리지 않게
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { showAdd = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
        ) { Text("+ 매입 등록") }
    }

    if (showAdd) AddItemDialog(
        onDismiss = { showAdd = false },
        onSubmit = { name, storage, grade, price, memo, image ->
            vm.addItem(name, storage, grade, price, memo, image).also { if (it == null) showAdd = false }
        }
    )
    writing?.let { item ->
        ListingDialog(item = item, vm = vm, onDismiss = { writing = null })
    }
    editing?.let { item ->
        AddItemDialog(
            initial = item,
            onDismiss = { editing = null },
            onSubmit = { name, storage, grade, price, memo, image ->
                vm.editItem(item, name, storage, grade, price, memo, image).also { if (it == null) editing = null }
            }
        )
    }
    selling?.let { item ->
        SellDialog(
            item = item,
            onDismiss = { selling = null },
            onSubmit = { price, platform -> vm.sell(item, price, platform).also { if (it == null) selling = null } }
        )
    }
    deleting?.let { item ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("삭제할까요?") },
            text = { Text("${item.modelName} 기록을 지우면 되돌릴 수 없어요") },
            confirmButton = { TextButton(onClick = { vm.delete(item); deleting = null }) { Text("삭제", color = LossColor) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("취소") } }
        )
    }
}

@Composable
private fun InventoryCard(item: InventoryItem, onSell: () -> Unit, onListing: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            if (item.imageBase64.isNotEmpty()) {
                Thumbnail(item.imageBase64, 96)
                Spacer(Modifier.height(8.dp))
            }
            Text(
                listOf(item.modelName, item.storage, item.grade.displayName).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text("매입 ${item.buyPrice.toWon()}")
            if (item.memo.isNotBlank()) Text(item.memo, style = MaterialTheme.typography.bodySmall)

            item.profit()?.let { result ->
                val platform = item.sellPlatform?.displayName ?: ""
                Text("판매 ${item.sellPrice!!.toWon()} ($platform)")
                ProfitText(result.profit, result.marginPercent)
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (!item.isSold) TextButton(onClick = onSell) { Text("판매 처리") }
                if (!item.isSold) TextButton(onClick = onListing) { Text(if (item.listingText.isEmpty()) "판매글" else "판매글 ✓") }
                TextButton(onClick = onEdit) { Text("수정") }
                TextButton(onClick = onDelete) { Text("삭제", color = LossColor) }
            }
        }
    }
}

@Composable
private fun ProfitText(profit: Long, marginPercent: Double?) {
    val margin = marginPercent?.let { " (%.1f%%)".format(it) } ?: ""
    Text(
        "순이익 ${profit.toWon()}$margin",
        color = if (profit >= 0) ProfitColor else LossColor,
        fontWeight = FontWeight.Bold
    )
}

@Composable
private fun AddItemDialog(
    initial: InventoryItem? = null,   // null이면 새 등록, 있으면 그 폰 수정
    onDismiss: () -> Unit,
    onSubmit: (String, String, Grade, String, String, String) -> String?   // 에러 문구 or null (마지막 = 사진 Base64)
) {
    var name by remember { mutableStateOf(initial?.modelName ?: "") }
    var storage by remember { mutableStateOf(initial?.storage ?: "") }
    var grade by remember { mutableStateOf(initial?.grade ?: Grade.A) }
    var price by remember { mutableStateOf(initial?.buyPrice?.toString() ?: "") }
    var memo by remember { mutableStateOf(initial?.memo ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    var image by remember { mutableStateOf(initial?.imageBase64 ?: "") }
    var compressing by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 갤러리 사진 선택 (Photo Picker: 저장소 권한 필요 없음)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            compressing = true
            scope.launch {
                val encoded = withContext(Dispatchers.Default) { ImageCompressor.toBase64(context, uri) }
                compressing = false
                if (encoded != null) image = encoded else error = "사진을 불러오지 못했어요"
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "매입 등록" else "재고 수정") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it; error = null }, label = { Text("모델명 (예: 갤럭시 S23)") }, singleLine = true)
                OutlinedTextField(storage, { storage = it }, label = { Text("용량 (예: 256GB)") }, singleLine = true)
                OutlinedTextField(
                    price, { price = it; error = null }, label = { Text("매입가 (원)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                Spacer(Modifier.height(8.dp))
                Text("상태 등급")
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Grade.entries.forEach { g ->
                        if (g == grade) Button(onClick = {}) { Text(g.name) }
                        else OutlinedButton(onClick = { grade = g }) { Text(g.name) }
                    }
                }
                OutlinedTextField(memo, { memo = it }, label = { Text("메모 (선택)") }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (image.isNotEmpty()) Thumbnail(image, 64)
                    TextButton(enabled = !compressing, onClick = {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) { Text(if (compressing) "압축 중…" else if (image.isEmpty()) "사진 추가" else "사진 바꾸기") }
                    if (image.isNotEmpty()) TextButton(onClick = { image = "" }) { Text("사진 삭제", color = LossColor) }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(enabled = !compressing, onClick = { error = onSubmit(name, storage, grade, price, memo, image) }) { Text("저장") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } }
    )
}

@Composable
private fun SellDialog(
    item: InventoryItem,
    onDismiss: () -> Unit,
    onSubmit: (String, Platform) -> String?
) {
    var price by remember { mutableStateOf("") }
    var platform by remember { mutableStateOf(Platform.BUNJANG) }
    var error by remember { mutableStateOf<String?>(null) }
    // 입력하는 동안 순이익을 미리 보여줌
    val preview = PriceInput.parse(price)?.let { ProfitCalculator().calculate(it, platform.feeRate, item.buyPrice) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("판매 처리") },
        text = {
            Column {
                Text("${item.modelName} · 매입 ${item.buyPrice.toWon()}")
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    price, { price = it; error = null }, label = { Text("판매가 (원)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Platform.entries.forEach { p ->
                        val label = "${p.displayName} ${"%.0f".format(p.feeRate * 100)}%"
                        if (p == platform) Button(onClick = {}) { Text(label) }
                        else OutlinedButton(onClick = { platform = p }) { Text(label) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                preview?.let { ProfitText(it.profit, it.marginPercent) }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = { error = onSubmit(price, platform) }) { Text("판매 완료") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } }
    )
}

/** 판매글 작성: AI 초안 → 직접 수정 → 저장·복사 (번장 앱에 붙여넣기) */
@Composable
private fun ListingDialog(item: InventoryItem, vm: InventoryViewModel, onDismiss: () -> Unit) {
    var price by remember { mutableStateOf("") }
    var platform by remember { mutableStateOf(Platform.BUNJANG) }
    var text by remember {
        mutableStateOf(item.listingText.ifEmpty {
            ListingTemplate.template(ListingInput(item.modelName, item.storage, item.grade, null, item.memo, Platform.BUNJANG))
        })
    }
    var loading by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf(if (item.listingText.isEmpty()) "기본 템플릿이에요. 'AI로 쓰기'를 누르면 Gemini가 초안을 써요" else "저장된 판매글") }
    var error by remember { mutableStateOf<String?>(null) }
    val clipboard = LocalClipboardManager.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("판매글 작성") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    price, { price = it }, label = { Text("희망 판매가 (선택)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Platform.entries.forEach { p ->
                        if (p == platform) Button(onClick = {}) { Text(p.displayName) }
                        else OutlinedButton(onClick = { platform = p }) { Text(p.displayName) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (loading) Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.height(20.dp).width(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("작성 중…")
                }
                Text(note, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(text, { text = it; error = null }, label = { Text("판매글 (직접 고칠 수 있어요)") },
                    modifier = Modifier.fillMaxWidth().height(220.dp))
                Row {
                    TextButton(enabled = !loading, onClick = {
                        loading = true
                        vm.writeListing(item, price, platform) { r ->
                            loading = false
                            text = r.text
                            note = if (r.fromAi) "Gemini가 쓴 초안이에요. 사실과 다른 내용이 없는지 확인하세요" else (r.failReason ?: "기본 템플릿")
                        }
                    }) { Text("AI로 쓰기") }
                    TextButton(enabled = !loading, onClick = {
                        text = ListingTemplate.template(ListingInput(item.modelName, item.storage, item.grade, PriceInput.parse(price), item.memo, platform))
                        note = "기본 템플릿"
                    }) { Text("템플릿") }
                    TextButton(onClick = { clipboard.setText(AnnotatedString(text)); note = "복사했어요. 판매 앱에 붙여넣으세요" }) { Text("복사") }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(enabled = !loading, onClick = { error = vm.saveListing(item, text); if (error == null) onDismiss() }) { Text("저장") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("닫기") } }
    )
}

/** Base64 사진을 정사각형 썸네일로 표시. 같은 문자열이면 다시 디코딩하지 않음 */
@Composable
private fun Thumbnail(base64: String, sizeDp: Int) {
    val bitmap: Bitmap? = remember(base64) { ImageCompressor.decode(base64) }
    bitmap?.let {
        Image(
            bitmap = it.asImageBitmap(),
            contentDescription = "재고 사진",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(sizeDp.dp).clip(RoundedCornerShape(8.dp))
        )
    }
}

