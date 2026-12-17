package com.taewoo.phoneteacher.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream

/**
 * 재고 사진 → 작은 JPEG → Base64 문자열 (Firestore 문서에 바로 저장)
 * Cloud Storage는 Blaze(종량제) 요금제가 필요해서 v1과 같은 방식으로 무료 요금제 유지
 * Firestore 문서 최대 1MB → 긴 변 800px, 품질 70으로 보통 50~150KB, 그래도 크면 품질을 낮춰 재압축
 */
object ImageCompressor {
    const val MAX_SIDE = 800
    const val MAX_BASE64_CHARS = 300_000   // 보안 규칙과 같은 값

    fun toBase64(context: Context, uri: Uri): String? = runCatching {
        // 1) 크기만 먼저 읽어서 축소 비율 결정 (큰 사진을 통째로 메모리에 올리지 않기)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2

        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        // 2) 긴 변을 MAX_SIDE에 맞춤
        val scale = MAX_SIDE.toFloat() / maxOf(decoded.width, decoded.height)
        val bitmap = if (scale < 1f)
            Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt(), (decoded.height * scale).toInt(), true)
        else decoded

        // 3) 용량 초과면 품질을 낮춰 다시 압축
        for (quality in listOf(70, 55, 40)) {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            val encoded = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            if (encoded.length <= MAX_BASE64_CHARS) return encoded
        }
        null
    }.getOrNull()

    fun decode(base64: String): Bitmap? = runCatching {
        val bytes = Base64.decode(base64, Base64.NO_WRAP)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()
}
