package com.esurfing.dialer

import com.esurfing.dialer.core.protocol.DialerState
import com.esurfing.dialer.core.protocol.PortalConfigParser
import com.esurfing.dialer.core.protocol.ProtocolConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLEncoder
import java.util.Base64

class PortalAndStateTest {

    @Test
    fun parsePortalConfigFuncfgAttributeOrderAndQuotes() {
        val raw = """
            <!--
            <auth-url>https://auth.example</auth-url>
            <ticket-url>https://ticket.example</ticket-url>
            <funcfg>
              <QueryVerificateCodeStatus url="https://example/status" enable="1" />
              <QueryAuthCode enable='1' url='https://example/code' />
              <Disabled url="https://example/disabled" enable="0" />
            </funcfg>
            -->
        """.trimIndent()

        val cfg = PortalConfigParser.parsePortalConfig(raw)
        assertEquals("https://auth.example", cfg.authUrl)
        assertEquals("https://ticket.example", cfg.ticketUrl)
        assertEquals("https://example/status", cfg.funcfg["QueryVerificateCodeStatus"])
        assertEquals("https://example/code", cfg.funcfg["QueryAuthCode"])
        assertFalse(cfg.funcfg.containsKey("Disabled"))
    }

    @Test
    fun parseH3cPortalHiddenFieldsAndResponse() {
        val html = """
            <form action="/portal/login.do">
              <input type="hidden" name="userip" value="10.1.2.3" />
              <input type="hidden" name="nasip" value="172.16.0.1" />
            </form>
        """.trimIndent()
        val fields = PortalConfigParser.parsePortalHiddenFields(html)
        assertEquals("10.1.2.3", fields["userip"])
        assertEquals("172.16.0.1", fields["nasip"])

        val jsonPayload = """{"errorNumber":"1","portalLink":"http://portal.example","e_c":"code","e_d":"desc","code":"0","desc":"OK"}"""
        val encoded = Base64.getEncoder().encodeToString(
            URLEncoder.encode(jsonPayload, "UTF-8").toByteArray(Charsets.UTF_8)
        )
        val res = PortalConfigParser.decodePortalResponse(encoded.toByteArray(Charsets.UTF_8))
        assertEquals("1", res.errorNumber)
        assertEquals("http://portal.example", res.portalLink)
        assertEquals("0", res.errorCode)
        assertEquals("OK", res.errorDescription)
    }

    @Test
    fun dialerStateClientIdRotationAndIdentity() {
        val state = DialerState()
        state.initRandomIdentity(ProtocolConstants.DEFAULT_USER_AGENT)
        val firstId = state.clientId
        assertTrue(firstId.length == 36)
        assertTrue(state.mac.split(":").size == 6)
        assertEquals(10, state.hostName.length)

        val secondId = state.rotateClientId()
        assertNotEquals(firstId, secondId)
        assertEquals(secondId, state.clientId)
    }
}
