package com.taewoo.phoneteacher.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.taewoo.phoneteacher.MainActivity
import com.taewoo.phoneteacher.domain.FallingAlert
import com.taewoo.phoneteacher.domain.PriceAlert
import com.taewoo.phoneteacher.domain.StockModel
import kotlinx.coroutines.flow.first

/**
 * 앱을 열 때 내 재고 기종의 시세 하락을 확인해서 폰 알림으로 알려줌
 * (FCM 서버 푸시는 매일 자동 집계가 붙는 졸프2에서. 지금은 앱이 시세를 받을 때 기기에서 바로 판단)
 */
class AlertNotifier(private val context: Context) {

    suspend fun checkAndNotify(): List<FallingAlert> {
        val stock = InventoryRepository().observeAll().first()
            .filter { !it.isSold }
            .map { StockModel(it.modelName, it.storage) }
        val prices = PriceRepository(context).load().prices
        val alerts = PriceAlert.check(stock, prices.mapValues { it.value.change7d })
        if (alerts.isNotEmpty()) notify(alerts)
        return alerts
    }

    private fun notify(alerts: List<FallingAlert>) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return   // 알림 권한 거부 → 조용히 넘어감 (시세 화면의 하락 경고는 그대로 보임)

        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "시세 하락 알림", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "보유 재고 기종의 시세가 7일간 3% 이상 떨어지면 알려요" }
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val top = alerts.first()
        val pct = "%.1f%%".format(top.change7d * 100)
        val body = if (alerts.size == 1) "보유 ${top.stockCount}대 · 7일 $pct → 빠른 판매를 추천해요"
                   else "${top.label} 외 ${alerts.size - 1}개 기종 하락 중 → 시세 탭에서 확인하세요"
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("⚠ ${top.label} 시세 하락")
            .setContentText(body)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n) }
    }

    companion object {
        const val CHANNEL = "price_alert"
        const val NOTIFICATION_ID = 1001
    }
}
