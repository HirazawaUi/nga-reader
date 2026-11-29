package com.ngareader.auth

import com.ngareader.data.auth.IdentityParseResult
import com.ngareader.data.auth.LoginParseResult
import com.ngareader.data.auth.LoginRejection
import com.ngareader.data.auth.NgaAuthParser
import java.nio.charset.Charset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NgaAuthParserTest {
    private val utf8 = Charsets.UTF_8

    @Test
    fun loginSuccessParsesUidCidAndUsername() {
        val body = """
            {"data":[0,1,2,{"uid":123456,"token":"syntheticCid_123","username":"synthetic_user"}]}
        """.trimIndent()
        val parsed = NgaAuthParser.parseLogin(body.toByteArray(utf8))
        assertTrue(parsed is LoginParseResult.Success)
        parsed as LoginParseResult.Success
        assertEquals(123456L, parsed.uid)
        assertEquals("syntheticCid_123", parsed.cid)
        assertEquals("synthetic_user", parsed.username)
    }

    @Test
    fun loginSuccessAcceptsNgaWrapperPrefix() {
        val body = "window.script_muti_get_var_store=" +
            """{"data":{"uid":"123456","cid":"syntheticCid_123","username":"synthetic_user"}}"""
        val parsed = NgaAuthParser.parseLogin(body.toByteArray(utf8))
        assertTrue(parsed is LoginParseResult.Success)
    }

    @Test
    fun loginSuccessFallsBackToDataArrayUidAndCid() {
        val body = """
            {"data":["登录成功",123456,"syntheticCid_123",{"uid":123456,"username":"synthetic_user"}]}
        """.trimIndent()
        val parsed = NgaAuthParser.parseLogin(body.toByteArray(utf8))
        assertTrue(parsed is LoginParseResult.Success)
        parsed as LoginParseResult.Success
        assertEquals(123456L, parsed.uid)
        assertEquals("syntheticCid_123", parsed.cid)
        assertEquals("synthetic_user", parsed.username)
    }

    @Test
    fun loginCaptchaErrorIsTyped() {
        val body = """{"error":{"0":"验证码错误"}}"""
        val parsed = NgaAuthParser.parseLogin(body.toByteArray(utf8))
        assertTrue(parsed is LoginParseResult.Rejected)
        parsed as LoginParseResult.Rejected
        assertEquals(LoginRejection.CAPTCHA, parsed.kind)
        assertEquals("验证码错误", parsed.message)
    }

    @Test
    fun http200PublicPageIsNotTreatedAsSuccess() {
        val body = """{"data":{"0":"welcome","1":"not an account"}}"""
        val parsed = NgaAuthParser.parseLogin(body.toByteArray(utf8))
        assertTrue(parsed is LoginParseResult.Malformed)
    }

    @Test
    fun loginWithoutAccountFieldsIsNotTreatedAsSuccess() {
        val parsed = NgaAuthParser.parseLogin("<html>login</html>".toByteArray(utf8))
        assertTrue(parsed is LoginParseResult.Malformed)
    }

    @Test
    fun identityInvalidSessionIsExplicit() {
        val body = """{"error":{"0":"未登录"}}"""
        val parsed = NgaAuthParser.parseIdentity(body.toByteArray(utf8))
        assertTrue(parsed is IdentityParseResult.InvalidSession)
    }

    @Test
    fun identityAcceptsDataArrayProfileResponse() {
        val body = """
            {"data":[{"uid":123456,"username":"synthetic_user","groupid":0}],"time":1700000000}
        """.trimIndent()
        val parsed = NgaAuthParser.parseIdentity(body.toByteArray(utf8))
        assertTrue(parsed is IdentityParseResult.Success)
        parsed as IdentityParseResult.Success
        assertEquals(123456L, parsed.identity.uid)
        assertEquals("synthetic_user", parsed.identity.username)
    }

    @Test
    fun identityMalformedIsNotInvalidSession() {
        val body = """{"data":{"0":"temporary page"}}"""
        val parsed = NgaAuthParser.parseIdentity(body.toByteArray(utf8))
        assertTrue(parsed is IdentityParseResult.Malformed)
    }

    @Test
    fun identityDecodesGb18030Username() {
        val body = """{"data":{"uid":123456,"username":"合成用户"}}"""
        val bytes = body.toByteArray(Charset.forName("GB18030"))
        val parsed = NgaAuthParser.parseIdentity(bytes)
        assertTrue(parsed is IdentityParseResult.Success)
        parsed as IdentityParseResult.Success
        assertEquals("合成用户", parsed.identity.username)
    }
}
