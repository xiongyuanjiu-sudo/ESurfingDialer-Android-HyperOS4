package com.esurfing.dialer

import com.esurfing.dialer.core.network.LinkHealth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkHealthTest {

    @Test
    fun classifiesLinkUnreachableErrors() {
        assertTrue(LinkHealth.isLinkUnreachableError("connect failed: EHOSTUNREACH (No route to host)"))
        assertTrue(LinkHealth.isLinkUnreachableError("java.net.NoRouteToHostException: Host is unreachable"))
        assertTrue(LinkHealth.isLinkUnreachableError("Network is unreachable"))
    }

    @Test
    fun doesNotClassifyApplicationErrorsAsLinkUnreachable() {
        assertFalse(LinkHealth.isLinkUnreachableError("connect timed out"))
        assertFalse(LinkHealth.isLinkUnreachableError("unexpected status: 503"))
        assertFalse(LinkHealth.isLinkUnreachableError(null))
    }

    @Test
    fun buildsPortalAwareExternalOnlineMessage() {
        assertTrue(LinkHealth.externalOnlineMessage(true, 15).contains("Portal 已登录"))
        assertTrue(LinkHealth.externalOnlineMessage(true, 15).contains("15s 后巡检"))
        assertFalse(LinkHealth.externalOnlineMessage(false, 15).contains("Portal"))
        assertTrue(LinkHealth.externalOnlineMessage(true, null).contains("每 25s 巡检"))
    }

    @Test
    fun backoffEscalatesAndCaps() {
        assertEquals(5_000L, LinkHealth.linkUnreachableBackoffMs(1))
        assertEquals(10_000L, LinkHealth.linkUnreachableBackoffMs(2))
        assertEquals(20_000L, LinkHealth.linkUnreachableBackoffMs(3))
        assertEquals(30_000L, LinkHealth.linkUnreachableBackoffMs(4))
        assertEquals(30_000L, LinkHealth.linkUnreachableBackoffMs(99))
    }
}
