package com.taewoo.phoneteacher.data

import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.taewoo.phoneteacher.domain.ListingInput
import com.taewoo.phoneteacher.domain.ListingTemplate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeout

/**
 * 판매글 작성: Gemini(Firebase AI Logic) 우선, 실패하면 규칙 기반 템플릿
 * 실패 경우: Firebase 콘솔에서 AI Logic 미설정, 네트워크 없음, 15초 초과, 빈 응답, 제목 형식 불일치
 */
class ListingWriter {
    data class Result(val text: String, val fromAi: Boolean, val failReason: String? = null)

    suspend fun write(input: ListingInput): Result {
        var lastError = ""
        // 모델이 바뀌거나 지역에 따라 없는 경우가 있어서 순서대로 시도
        for (name in MODELS) {
            try {
                val model = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(name)
                val text = withTimeout(15_000) { model.generateContent(ListingTemplate.prompt(input)).text }?.trim()
                if (!text.isNullOrEmpty() && text.startsWith("[제목]")) return Result(text, true)
                lastError = "응답 형식 불일치"
            } catch (e: CancellationException) {
                if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                lastError = "응답 시간 초과"
            } catch (e: Exception) {
                lastError = "${e.javaClass.simpleName}: ${e.message?.take(120) ?: ""}"
            }
        }
        return Result(ListingTemplate.template(input), false, "AI 사용 불가 → 기본 템플릿 사용\n($lastError)")
    }

    companion object {
        val MODELS = listOf("gemini-3.5-flash", "gemini-2.5-flash", "gemini-flash-latest")   // 앞에서부터 시도
    }
}
