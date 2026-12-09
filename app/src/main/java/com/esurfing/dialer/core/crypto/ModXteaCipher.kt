package com.esurfing.dialer.core.crypto

class ModXteaCipher(
    private val key1: IntArray,
    private val key2: IntArray,
    private val key3: IntArray,
) : CipherInterface {
    override val algorithmName: String = "ModXTEA"

    override fun encrypt(text: String): String {
        val blocks = CipherUtils.padZeroString(text, 8)
        val tmp = IntArray(2)
        var i = 0
        while (i < blocks.size) {
            val v0 = ModXteaBase.getIntBE(blocks, i)
            val v1 = ModXteaBase.getIntBE(blocks, i + 4)
            ModXteaBase.encryptBlock(v0, v1, key1, tmp)
            ModXteaBase.encryptBlock(tmp[0], tmp[1], key2, tmp)
            ModXteaBase.encryptBlock(tmp[0], tmp[1], key3, tmp)
            ModXteaBase.setIntBE(blocks, i, tmp[0])
            ModXteaBase.setIntBE(blocks, i + 4, tmp[1])
            i += 8
        }
        return CipherUtils.encodeHexUpper(blocks)
    }

    override fun decrypt(hexText: String): String {
        val blocks = CipherUtils.decodeHexString(hexText)
        if (blocks.size % 8 != 0) {
            throw IllegalArgumentException("invalid ciphertext length")
        }
        val tmp = IntArray(2)
        var i = 0
        while (i < blocks.size) {
            val v0 = ModXteaBase.getIntBE(blocks, i)
            val v1 = ModXteaBase.getIntBE(blocks, i + 4)
            ModXteaBase.decryptBlock(v0, v1, key3, tmp)
            ModXteaBase.decryptBlock(tmp[0], tmp[1], key2, tmp)
            ModXteaBase.decryptBlock(tmp[0], tmp[1], key1, tmp)
            ModXteaBase.setIntBE(blocks, i, tmp[0])
            ModXteaBase.setIntBE(blocks, i + 4, tmp[1])
            i += 8
        }
        return String(CipherUtils.trimZeroSuffix(blocks), Charsets.UTF_8)
    }
}
