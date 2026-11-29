package com.ngareader.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageJumpTest {

    @Test
    fun acceptsFirstAndLargePages() {
        assertEquals(PageJumpValidation.Valid(1), PageJump.validate("1"))
        assertEquals(PageJumpValidation.Valid(10_000), PageJump.validate("10000"))
        assertEquals(PageJumpValidation.Valid(10_001), PageJump.validate("10001"))
        assertEquals(PageJumpValidation.Valid(1_000_000), PageJump.validate("1000000"))
    }

    @Test
    fun trimsSurroundingWhitespace() {
        assertEquals(PageJumpValidation.Valid(10_000), PageJump.validate("  10000  "))
    }

    @Test
    fun rejectsZeroAndNegativePages() {
        assertEquals(
            PageJumpValidation.Invalid(PageJumpError.OutOfRange),
            PageJump.validate("0"),
        )
        assertEquals(
            PageJumpValidation.Invalid(PageJumpError.OutOfRange),
            PageJump.validate("-1"),
        )
    }

    @Test
    fun rejectsPagesAboveOneMillion() {
        assertEquals(
            PageJumpValidation.Invalid(PageJumpError.TooLarge),
            PageJump.validate("1000001"),
        )
        assertEquals(
            PageJumpValidation.Invalid(PageJumpError.TooLarge),
            PageJump.validate("999999999999999999999"),
        )
    }

    @Test
    fun rejectsNonNumericInput() {
        listOf("", " ", "abc", "12x", "1.5", "--1").forEach { input ->
            assertEquals(
                "input=$input",
                PageJumpValidation.Invalid(PageJumpError.NotANumber),
                PageJump.validate(input),
            )
        }
    }

    @Test
    fun invalidMessagesAreUseful() {
        PageJumpError.entries.forEach { error ->
            assertTrue(PageJump.errorMessage(error).isNotBlank())
        }
    }
}
