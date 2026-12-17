package com.taewoo.phoneteacher.ui.price

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.taewoo.phoneteacher.data.TrendPoint
import com.taewoo.phoneteacher.domain.toWon

private val UpColor = Color(0xFF2E7D32)
private val DownColor = Color(0xFFC62828)
private val GridColor = Color(0x22000000)

/**
 * 최근 30일 시세 추이 (중간보고서 FR-05)
 * 첫날보다 내려갔으면 빨강, 아니면 초록. 세로축은 최저~최고 사이를 꽉 채워서 작은 변화도 보이게 함
 */
@Composable
fun TrendCard(points: List<TrendPoint>, rebuilt: Boolean) {
    val first = points.first().median
    val last = points.last().median
    val lineColor = if (last < first) DownColor else UpColor
    val min = points.minOf { it.median }
    val max = points.maxOf { it.median }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("최근 30일 시세 추이", fontWeight = FontWeight.Bold)
            Text(
                "${points.first().date.substring(5).replace('-', '/')} ${first.toWon()} → ${points.last().date.substring(5).replace('-', '/')} ${last.toWon()}",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(8.dp))
            Canvas(Modifier.fillMaxWidth().height(120.dp)) {
                val range = (max - min).coerceAtLeast(1L).toFloat()
                // 위아래 여백 10%
                fun y(v: Long) = size.height * (0.9f - 0.8f * (v - min) / range)
                fun x(i: Int) = if (points.size == 1) 0f else size.width * i / (points.size - 1)

                for (k in 0..2) {   // 가로 보조선 3개
                    val gy = size.height * (0.1f + 0.4f * k)
                    drawLine(GridColor, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1.dp.toPx())
                }
                val path = Path()
                points.forEachIndexed { i, p ->
                    if (i == 0) path.moveTo(x(i), y(p.median)) else path.lineTo(x(i), y(p.median))
                }
                drawPath(path, lineColor, style = Stroke(width = 3.dp.toPx()))
                drawCircle(lineColor, radius = 5.dp.toPx(), center = Offset(x(points.lastIndex), y(last)))
            }
            Row {
                Text("최저 ${min.toWon()} · 최고 ${max.toWon()}", style = MaterialTheme.typography.bodySmall)
            }
            if (rebuilt) Text(
                "※ 서버 이력이 쌓이기 전이라 판매일 기준으로 다시 계산한 추이예요",
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}
