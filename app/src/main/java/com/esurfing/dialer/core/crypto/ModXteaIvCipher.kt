package com.esurfing.dialer.core.crypto

class ModXteaIvCipher(
    private val key1: IntArray,
    private val key2: IntArray,
    private val key3: IntArray,
    private val iv: IntArray,
) : CipherInterface {
    override val algorithmName: String = "ModXTEA-IV"

    override fun encrypt(text: String): String {
        val blocks = CipherUtils.padZeroString(text, 8)
        var prev0 = iv[0]
        var prev1 = iv[1]
        val tmp = IntArray(2)
        var i = 0
        while (i < blocks.size) {
            val v0 = ModXteaBase.getIntBE(blocks, i) xor prev0
            val v1 = ModXteaBase.getIntBE(blocks, i + 4) xor prev1
            ModXteaBase.encryptBlock(v0, v1, key3, tmp)
            ModXteaBase.encryptBlock(tmp[0], tmp[1], key2, tmp)
            ModXteaBase.encryptBlock(tmp[0], tmp[1], key1, tmp)
            ModXteaBase.setIntBE(blocks, i, tmp[0])
            ModXteaBase.setIntBE(blocks, i + 4, tmp[1])
            prev0 = tmp[0]
            prev1 = tmp[1]
            i += 8
        }
        return CipherUtils.encodeHexUpper(blocks)
    }

    override fun decrypt(hexText: String): String {
        val blocks = CipherUtils.decodeHexString(hexText)
        if (blocks.size % 8 != 0) {
            throw IllegalArgumentException("invalid ciphertext length")
        }
        var prev0 = iv[0]
        var prev1 = iv[1]
        val tmp = IntArray(2)
        var i = 0
        while (i < blocks.size) {
            val v0 = ModXteaBase.getIntBE(blocks, i)
            val v1 = ModXteaBase.getIntBE(blocks, i + 4)
            ModXteaBase.decryptBlock(v0, v1, key1, tmp)
            ModXteaBase.decryptBlock(tmp[0], tmp[1], key2, tmp)
            ModXteaBase.decryptBlock(tmp[0], tmp[1], key3, tmp)
            val r0 = tmp[0] xor prev0
            val r1 = tmp[1] xor prev1
            ModXteaBase.setIntBE(blocks, i, r0)
            ModXteaBase.setIntBE(blocks, i + 4, r1)
            prev0 = v0
            prev1 = v1
            i += 8
        }
        return String(CipherUtils.trimZeroSuffix(blocks), Charsets.UTF_8)
    }
}
