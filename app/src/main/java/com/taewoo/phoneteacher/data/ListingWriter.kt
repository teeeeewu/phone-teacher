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
        return try {
            val model = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(MODEL)
            val text = withTimeout(15_000) { model.generateContent(ListingTemplate.prompt(input)).text }
                ?.trim()
            if (text.isNullOrEmpty() || !text.startsWith("[제목]")) {
                Result(ListingTemplate.template(input), false, "AI 응답 형식이 맞지 않아 기본 템플릿 사용")
            } else {
                Result(text, true)
            }
        } catch (e: CancellationException) {
            if (e is kotlinx.coroutines.TimeoutCancellationException) {
                Result(ListingTemplate.template(input), false, "AI 응답이 늦어 기본 템플릿 사용")
            } else throw e
        } catch (e: Exception) {
            Result(ListingTemplate.template(input), false, "AI 사용 불가(${e.javaClass.simpleName}) → 기본 템플릿 사용")
        }
    }

    companion object {
        const val MODEL = "gemini-3.5-flash"   // 모델이 바뀌면 여기만 수정
    }
}
