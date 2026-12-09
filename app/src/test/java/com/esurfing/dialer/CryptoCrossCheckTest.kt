package com.esurfing.dialer

import com.esurfing.dialer.core.crypto.CipherFactory
import com.esurfing.dialer.core.crypto.CipherUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CryptoCrossCheckTest {

    private val allAlgos = listOf(
        "CAFBCBAD-B6E7-4CAB-8A67-14D39F00CE1E", // AES-CBC
        "A474B1C2-3DE0-4EA2-8C5F-7093409CE6C4", // AES-ECB
        "5BFBA864-BBA9-42DB-8EAD-49B5F412BD81", // 3DES-CBC
        "6E0B65FF-0B5B-459C-8FCE-EC7F2BEA9FF5", // 3DES-ECB
        "B809531F-0007-4B5B-923B-4BD560398113", // ZUC
        "F3974434-C0DD-4C20-9E87-DDB6814A1C48", // SM4-CBC
        "ED382482-F72C-4C41-A76D-28EEA0F1F2AF", // SM4-ECB
        "B3047D4E-67DF-4864-A6A5-DF9B9E525C79", // ModXTEA
        "C32C68F9-CA81-4260-A329-BBAFD1A9CCD1"  // ModXTEA-IV
    )

    private fun testPlaintexts(): List<String> {
        val pattern = "0123456789abcdefghijklmnopqrstuvwxyz"
        val longText = buildString {
            while (length < 1024) append(pattern)
        }.substring(0, 1024)
        return listOf(
            "",
            "A",
            "01234567",
            "0123456789abcdef",
            "0123456789abcde",
            "你好世界测试啊",
            longText
        )
    }

    @Test
    fun allNineCiphersRoundTrip() {
        val plains = testPlaintexts()
        for (algo in allAlgos) {
            val cipher = CipherFactory.create(algo)
            for ((idx, plain) in plains.withIndex()) {
                val enc = cipher.encrypt(plain)
                assertTrue(
                    "Encrypted output for $algo p${idx + 1} must be uppercase hex",
                    enc.all { it in '0'..'9' || it in 'A'..'F' }
                )
                val dec = cipher.decrypt(enc)
                assertEquals("Round-trip mismatch for $algo p${idx + 1}", plain, dec)
            }
        }
    }

    @Test
    fun md5HexMatchesStandardVector() {
        assertEquals("900150983cd24fb0d6963f7d28e17f72", CipherUtils.md5HexLower("abc"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun unknownAlgoIdThrows() {
        CipherFactory.create("00000000-0000-0000-0000-000000000000")
    }
}
