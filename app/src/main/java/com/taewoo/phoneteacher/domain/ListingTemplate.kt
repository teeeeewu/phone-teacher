package com.taewoo.phoneteacher.domain

/**
 * 판매글 만들기 (중간보고서 FR-11)
 * - template(): 규칙 기반 판매글. AI가 실패해도 항상 이걸로 대체되므로 네트워크 없이 동작
 * - prompt(): Gemini에 보낼 요청문. 없는 사실을 지어내지 않게 입력값만 쓰도록 지시
 */
data class ListingInput(
    val modelName: String,
    val storage: String,
    val grade: Grade,
    val price: Long?,        // 희망 판매가 (없으면 가격 줄 생략)
    val memo: String,
    val platform: Platform
)

object ListingTemplate {

    // 번개장터 상품상태 표기와 맞춤 (시세 화면의 등급 안내와 같은 기준)
    fun conditionText(grade: Grade): String = when (grade) {
        Grade.S -> "새 상품에 가까워요. 사용감이 거의 없습니다."
        Grade.A -> "사용감 없이 깨끗합니다."
        Grade.B -> "생활기스 정도의 사용감이 조금 있습니다."
        Grade.C -> "사용감이 많지만 기능은 정상입니다."
    }

    fun title(input: ListingInput): String =
        listOf(input.modelName.trim(), input.storage.trim(), input.grade.displayName)
            .filter { it.isNotBlank() }.joinToString(" ")

    fun template(input: ListingInput): String = buildString {
        appendLine("[제목] ${title(input)}")
        appendLine()
        appendLine("${input.modelName.trim()} ${input.storage.trim()}".trim() + " 판매합니다.")
        appendLine()
        appendLine("■ 상태: ${input.grade.displayName} - ${conditionText(input.grade)}")
        if (input.memo.isNotBlank()) appendLine("■ 참고: ${input.memo.trim()}")
        input.price?.let { appendLine("■ 가격: ${it.toWon()}") }
        appendLine()
        when (input.platform) {
            Platform.BUNJANG -> appendLine("번개페이 안전결제 가능합니다. 궁금한 점은 번개톡 주세요.")
            Platform.DIRECT -> appendLine("직거래 원합니다. 만나서 직접 확인하고 구매하셔도 됩니다.")
        }
        append("초기화 완료된 상태로 드립니다.")
    }

    fun prompt(input: ListingInput): String = """
        너는 한국 중고거래 앱에 올릴 중고폰 판매글을 쓰는 도우미야.
        아래 정보만 사용해서 ${input.platform.displayName}에 올릴 판매글을 한국어로 써 줘.
        규칙:
        - 첫 줄은 "[제목] "으로 시작하는 40자 이내 제목
        - 본문은 5~8줄, 과장 광고 문구와 이모지 금지
        - 주어진 정보에 없는 사실(배터리 효율, 구성품, 수리 이력 등)은 절대 지어내지 마
        - 가격이 주어지면 본문에 그대로 적고, 없으면 가격을 쓰지 마
        정보:
        - 기종: ${input.modelName.trim()} ${input.storage.trim()}
        - 상태 등급: ${input.grade.displayName} (${conditionText(input.grade)})
        - 판매자 메모: ${input.memo.ifBlank { "없음" }}
        - 희망 가격: ${input.price?.toWon() ?: "없음"}
        - 판매처: ${input.platform.displayName}
    """.trimIndent()
}
