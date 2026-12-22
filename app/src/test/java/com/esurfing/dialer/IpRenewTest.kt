package com.esurfing.dialer

import com.esurfing.dialer.core.network.IpRenew
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IpRenewTest {
    @Test
    fun classifiesChangedAndUnchanged() {
        val c = IpRenew.classify("100.2.42.69", "100.2.51.23")
        assertTrue(c.isChanged)
        assertEquals("更换 IP 成功：100.2.42.69 -> 100.2.51.23", c.message())

        val u = IpRenew.classify("100.2.42.69", "100.2.42.69")
        assertFalse(u.isChanged)
        assertTrue(u.message().contains("IP 未变化（100.2.42.69）"))
    }

    @Test
    fun handlesEmptyBeforeOrAfter() {
        assertEquals("已重新获取 IP：100.2.51.23", IpRenew.classify("", "100.2.51.23").message())
        assertTrue(IpRenew.classify("", "").message().contains("未拿到 IPv4"))
        assertEquals(IpRenew.Outcome.Unchanged("100.2.42.69"), IpRenew.classify("100.2.42.69", "  "))
    }

    @Test
    fun cooldownRemainingTracksWindow() {
        assertEquals(0L, IpRenew.cooldownRemainingSec(0L, 1_000_000L))
        assertEquals(20L, IpRenew.cooldownRemainingSec(1_000_000L, 1_010_000L))
        assertEquals(0L, IpRenew.cooldownRemainingSec(1_000_000L, 1_030_000L))
        assertEquals(30L, IpRenew.cooldownRemainingSec(1_000_000L, 1_000_000L))
        assertEquals(0L, IpRenew.cooldownRemainingSec(1_000_000L, 900_000L))
    }
}
