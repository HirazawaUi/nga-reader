package com.ngareader.auth

import com.ngareader.data.auth.NgaCookieParser
import com.ngareader.data.auth.NgaSessionCookies
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NgaCookieParserTest {
    @Test
    fun parsesOnlyNgaSessionCookies() {
        val parsed = NgaCookieParser.parseSessionCookies(
            "theme=dark; ngaPassportUid=123456; tracking=abc; ngaPassportCid=syntheticCid_1",
        )
        assertEquals(NgaSessionCookies(uid = 123456, cid = "syntheticCid_1"), parsed)
    }

    @Test
    fun ignoresUnrelatedCookies() {
        assertNull(NgaCookieParser.parseSessionCookies("uid=123456; cid=syntheticCid_1"))
        assertNull(NgaCookieParser.parseSessionCookies("ngaPassportUidX=123456; ngaPassportCidX=abc"))
    }

    @Test
    fun rejectsMalformedOrMissingValues() {
        assertNull(NgaCookieParser.parseSessionCookies(null))
        assertNull(NgaCookieParser.parseSessionCookies(""))
        assertNull(NgaCookieParser.parseSessionCookies("ngaPassportUid=abc; ngaPassportCid=syntheticCid_1"))
        assertNull(NgaCookieParser.parseSessionCookies("ngaPassportUid=0; ngaPassportCid=syntheticCid_1"))
        assertNull(NgaCookieParser.parseSessionCookies("ngaPassportUid=-1; ngaPassportCid=syntheticCid_1"))
        assertNull(NgaCookieParser.parseSessionCookies("ngaPassportUid=123456"))
        assertNull(NgaCookieParser.parseSessionCookies("ngaPassportUid=123456; ngaPassportCid="))
        assertNull(NgaCookieParser.parseSessionCookies("ngaPassportUid=123456; ngaPassportCid=bad value"))
    }

    @Test
    fun acceptsGuestHandshakeCookiesWithoutRegVcode() {
        val uid = NgaCookieParser.parseSetCookie(
            "ngaPassportUid=guestTEST-0000000000; path=/; domain=.nga.cn; secure",
        )
        val oid = NgaCookieParser.parseSetCookie(
            "ngaPassportOid=0123456789abcdef0123456789abcdef; path=/; domain=bbs.nga.cn; secure",
        )
        assertEquals("guestTEST-0000000000", uid?.value)
        assertEquals("0123456789abcdef0123456789abcdef", oid?.value)
    }

    @Test
    fun firstValidDuplicateWins() {
        val parsed = NgaCookieParser.parseSessionCookies(
            "ngaPassportUid=123456; ngaPassportCid=syntheticCid_1; " +
                "ngaPassportUid=999999; ngaPassportCid=syntheticCid_2",
        )
        assertEquals(NgaSessionCookies(123456, "syntheticCid_1"), parsed)
    }

    @Test
    fun acceptsQuotedValuesAndFormatsOnlyTheSessionCookies() {
        val parsed = NgaCookieParser.parseSessionCookies(
            "ngaPassportUid=\"123456\"; ngaPassportCid=\"syntheticCid_1\"",
        )
        assertEquals(NgaSessionCookies(123456, "syntheticCid_1"), parsed)
        assertEquals(
            "ngaPassportUid=123456; ngaPassportCid=syntheticCid_1",
            parsed?.header(),
        )
    }

    @Test
    fun parsesCaptchaSetCookieOnlyWhenTheNameMatches() {
        assertEquals(
            "abc123",
            NgaCookieParser.parseSetCookieValue(
                "reg_vcode=abc123; Path=/; HttpOnly; Secure",
                NgaCookieParser.CAPTCHA_COOKIE,
            ),
        )
        assertNull(
            NgaCookieParser.parseSetCookieValue(
                "other=abc123; Path=/",
                NgaCookieParser.CAPTCHA_COOKIE,
            ),
        )
        assertNull(
            NgaCookieParser.parseSetCookieValue(
                "reg_vcode=bad value; Path=/",
                NgaCookieParser.CAPTCHA_COOKIE,
            ),
        )
        assertNull(
            NgaCookieParser.parseSetCookieValue(
                "reg_vcode",
                NgaCookieParser.CAPTCHA_COOKIE,
            ),
        )
    }

    @Test
    fun captchaHandshakeKeepsGuestUidOidAndVcodeInMemory() {
        val headers = listOf(
            "ngaPassportUid=0; Path=/; Secure",
            "ngaPassportOid=syntheticOid_1; Path=/; Secure",
            "reg_vcode=abc123; Path=/; Secure",
        )
        val cookies = headers.mapNotNull(NgaCookieParser::parseSetCookie)
        assertEquals(3, cookies.size)
        assertEquals("0", cookies.first { it.name == "ngaPassportUid" }.value)
        assertEquals("syntheticOid_1", cookies.first { it.name == "ngaPassportOid" }.value)
        assertEquals("abc123", cookies.first { it.name == "reg_vcode" }.value)
    }

    @Test
    fun captchaHandshakeIgnoresUnknownAndMalformedCookies() {
        assertNull(NgaCookieParser.parseSetCookie("sessionid=abc123; Path=/"))
        assertNull(NgaCookieParser.parseSetCookie("ngaPassportOid=bad value; Path=/"))
        assertNull(NgaCookieParser.parseSetCookie("reg_vcode=bad value; Path=/"))
        assertNull(NgaCookieParser.parseSetCookie("ngaPassportUid=; Path=/"))
    }
}
