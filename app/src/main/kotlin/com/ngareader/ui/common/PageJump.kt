package com.ngareader.ui.common

/** Result of validating a page number typed by the reader. */
sealed interface PageJumpValidation {
    data class Valid(val page: Int) : PageJumpValidation

    data class Invalid(val reason: PageJumpError) : PageJumpValidation
}

enum class PageJumpError {
    /** Empty input or something that is not an integer. */
    NotANumber,

    /** Zero or a negative number. */
    OutOfRange,

    /** Above [PageJump.MAX_PAGE]; refusing absurd page numbers locally. */
    TooLarge,
}

/**
 * Pure validation for the direct page-jump field.
 *
 * Page numbers are 1-based. A direct jump is a single request for exactly the
 * supplied page; this object never expands a request into intermediate pages.
 */
object PageJump {
    /** Upper bound accepted locally; larger values are rejected without a request. */
    const val MAX_PAGE: Int = 1_000_000

    private val SIGNED_DIGITS = Regex("[+-]?\\d+")

    fun validate(raw: String): PageJumpValidation {
        val text = raw.trim()
        if (text.isEmpty() || !SIGNED_DIGITS.matches(text)) {
            return PageJumpValidation.Invalid(PageJumpError.NotANumber)
        }

        // Values with more digits than Long can hold are still numeric, but are
        // either absurdly large or non-positive; classify them without a request.
        val parsed = text.toLongOrNull()
        if (parsed == null) {
            return if (text.startsWith("-")) {
                PageJumpValidation.Invalid(PageJumpError.OutOfRange)
            } else {
                PageJumpValidation.Invalid(PageJumpError.TooLarge)
            }
        }

        return when {
            parsed <= 0L -> PageJumpValidation.Invalid(PageJumpError.OutOfRange)
            parsed > MAX_PAGE -> PageJumpValidation.Invalid(PageJumpError.TooLarge)
            else -> PageJumpValidation.Valid(parsed.toInt())
        }
    }

    fun errorMessage(error: PageJumpError): String = when (error) {
        PageJumpError.NotANumber -> "请输入有效的页码"
        PageJumpError.OutOfRange -> "页码必须大于 0"
        PageJumpError.TooLarge -> "页码不能超过 $MAX_PAGE"
    }
}
