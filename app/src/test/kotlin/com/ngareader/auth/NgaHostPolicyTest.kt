package com.ngareader.auth

import com.ngareader.data.auth.NgaHostPolicy
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NgaHostPolicyTest {
    @Test
    fun allowsOnlyExactHttpsNgaHosts() {
        assertTrue(NgaHostPolicy.isAllowedHttpsUrl("https://bbs.nga.cn/nuke.php"))
        assertTrue(NgaHostPolicy.isAllowedHttpsUrl("https://ngabbs.com/nuke.php"))
        assertTrue(NgaHostPolicy.isAllowedHttpsUrl("https://BBS.NGA.CN/nuke.php"))
        assertTrue(NgaHostPolicy.isAllowedHttpsUrl("https://bbs.nga.cn:443/nuke.php"))
        assertEquals(setOf("bbs.nga.cn", "ngabbs.com"), NgaHostPolicy.allowedHosts)
    }

    @Test
    fun rejectsCleartextAndLookalikeHosts() {
        assertFalse(NgaHostPolicy.isAllowedHttpsUrl("http://bbs.nga.cn/nuke.php"))
        assertFalse(NgaHostPolicy.isAllowedHttpsUrl("https://bbs.nga.cn.evil.test/nuke.php"))
        assertFalse(NgaHostPolicy.isAllowedHttpsUrl("https://evil-bbs.nga.cn/nuke.php"))
        assertFalse(NgaHostPolicy.isAllowedHttpsUrl("https://nga.cn/nuke.php"))
        assertFalse(NgaHostPolicy.isAllowedHttpsUrl("https://www.nga.cn/nuke.php"))
        assertFalse(NgaHostPolicy.isAllowedHttpsUrl("https://nga.178.com/nuke.php"))
        assertFalse(NgaHostPolicy.isAllowedHttpsUrl("not a url"))
        assertFalse(NgaHostPolicy.isAllowedHttpsUrl(null as String?))
    }

    @Test
    fun rejectsSubdomainsAndTrailingDot() {
        assertFalse(NgaHostPolicy.isAllowedHttpsUrl("https://sub.bbs.nga.cn/nuke.php"))
        assertFalse(NgaHostPolicy.isAllowedHttpsUrl("https://bbs.nga.cn./nuke.php"))
        assertFalse(NgaHostPolicy.isAllowedHttpsUrl("https://bbs.nga.cn@evil.test/nuke.php"))
        assertFalse(NgaHostPolicy.isAllowedHttpsUrl("https://user@bbs.nga.cn/nuke.php"))
        assertFalse(NgaHostPolicy.isAllowedHttpsUrl("https://bbs.nga.cn:8443/nuke.php"))
    }

    @Test
    fun followsRedirectsOnlyInsideTheNgaHttpsAllowList() {
        val from = "https://bbs.nga.cn/nuke.php".toHttpUrl()
        val allowed = "https://ngabbs.com/nuke.php".toHttpUrl()
        val external = "https://evil.test/nuke.php".toHttpUrl()
        val downgrade = "http://bbs.nga.cn/nuke.php".toHttpUrl()
        val subdomain = "https://sub.bbs.nga.cn/nuke.php".toHttpUrl()
        val otherPort = "https://bbs.nga.cn:8443/nuke.php".toHttpUrl()

        assertTrue(NgaHostPolicy.checkRedirect(from, allowed) is NgaHostPolicy.RedirectDecision.Allowed)
        assertTrue(NgaHostPolicy.checkRedirect(from, external) is NgaHostPolicy.RedirectDecision.Rejected)
        assertTrue(NgaHostPolicy.checkRedirect(from, downgrade) is NgaHostPolicy.RedirectDecision.Rejected)
        assertTrue(NgaHostPolicy.checkRedirect(from, subdomain) is NgaHostPolicy.RedirectDecision.Rejected)
        assertTrue(NgaHostPolicy.checkRedirect(from, otherPort) is NgaHostPolicy.RedirectDecision.Rejected)
        assertTrue(
            NgaHostPolicy.checkRedirect("http://bbs.nga.cn/", allowed.toString()) is
                NgaHostPolicy.RedirectDecision.Rejected,
        )
    }
}
