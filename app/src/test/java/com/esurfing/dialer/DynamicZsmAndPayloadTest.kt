package com.esurfing.dialer

import com.esurfing.dialer.core.crypto.CipherFactory
import com.esurfing.dialer.core.protocol.DialerState
import com.esurfing.dialer.core.protocol.SessionManager
import com.esurfing.dialer.core.protocol.XmlPayloadHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.Instant

class DynamicZsmAndPayloadTest {

    private val dynamicAid = "B809531F-0007-4B5B-923B-4BD560398113"

    private fun dynamicModuleFixture(aid: String): ByteArray {
        val out = ByteArrayOutputStream()
        out.write('0'.code)
        out.write('0'.code)
        out.write('1'.code)
        out.write(64)
        out.write("K".repeat(64).toByteArray(Charsets.US_ASCII))
        val aidBytes = aid.toByteArray(Charsets.US_ASCII)
        out.write(aidBytes.size)
        out.write(aidBytes)
        out.write(byteArrayOf(0x5d, 0, 0, 0, 1))
        out.write(byteArrayOf(0xa8.toByte(), 0x98.toByte(), 0, 0))
        out.write(0x00)
        return out.toByteArray()
    }

    @Test
    fun normalizeNativePayloadMatchesGoReference() {
        val input = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<request>\n<local-time>ignored</local-time>\n</request>"
        val want = "<?xml version=\"1.0\" encoding=\"utf-8\"?><request>\n<local-time>2026-08-31 12:34:56</local-time>\n" +
            "<sysinfo><sysname>Linux</sysname><machine>armv8l</machine><ifname>wlan0</ifname>" +
            "<gsm.network.type>Unknown</gsm.network.type><ro.build.version.sdk>23</ro.build.version.sdk></sysinfo></request>"
        val instant = Instant.parse("2026-08-31T12:34:56Z")
        val got = SessionManager.normalizeNativePayload(input, instant)
        assertEquals(want, got)
    }

    @Test
    fun initializeDynamicModuleParsesAidAndEncrypts() {
        val state = DialerState()
        val session = SessionManager(state)
        session.initializeDynamicModule(dynamicModuleFixture(dynamicAid))

        assertTrue(session.isInitialized)
        assertEquals(dynamicAid, state.algoId)

        val plain = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<request>\n<client-id>vector</client-id>\n</request>"
        val enc = session.encrypt(plain)
        val dec = CipherFactory.create(dynamicAid).decrypt(enc)
        assertTrue(dec.contains("<sysinfo>"))
        assertTrue(dec.contains("<client-id>vector</client-id>"))
        assertFalse(dec.contains("?>\n<request>"))
    }

    @Test
    fun extractTagAndSanitizedLoginSummary() {
        val xml = "<response><error-code>300</error-code><error-message>Auth failed</error-message><secret>123456</secret></response>"
        assertEquals("300", XmlPayloadHelper.extractTag(xml, "error-code"))
        assertEquals("Auth failed", XmlPayloadHelper.extractTag(xml, "error-message"))
        val summary = XmlPayloadHelper.summarizeLoginFailure(xml)
        assertTrue(summary.contains("error-code=300"))
        assertTrue(summary.contains("error-message=Auth failed"))
        assertTrue(summary.contains("sha256="))
        assertFalse(summary.contains("123456"))
    }
}
