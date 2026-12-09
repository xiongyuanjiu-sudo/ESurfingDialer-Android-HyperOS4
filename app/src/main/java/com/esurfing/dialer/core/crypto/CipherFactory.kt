package com.esurfing.dialer.core.crypto

object CipherFactory {
    val ALL_ALGO_IDS: List<String> = listOf(
        "CAFBCBAD-B6E7-4CAB-8A67-14D39F00CE1E",
        "A474B1C2-3DE0-4EA2-8C5F-7093409CE6C4",
        "5BFBA864-BBA9-42DB-8EAD-49B5F412BD81",
        "6E0B65FF-0B5B-459C-8FCE-EC7F2BEA9FF5",
        "B809531F-0007-4B5B-923B-4BD560398113",
        "F3974434-C0DD-4C20-9E87-DDB6814A1C48",
        "ED382482-F72C-4C41-A76D-28EEA0F1F2AF",
        "B3047D4E-67DF-4864-A6A5-DF9B9E525C79",
        "C32C68F9-CA81-4260-A329-BBAFD1A9CCD1",
    )

    fun create(algoId: String): CipherInterface = when (algoId) {
        "CAFBCBAD-B6E7-4CAB-8A67-14D39F00CE1E" -> AesCbcCipher(
            KeyData.key1CAFBCBAD,
            KeyData.key2CAFBCBAD,
            KeyData.ivCAFBCBAD,
        )
        "A474B1C2-3DE0-4EA2-8C5F-7093409CE6C4" -> AesEcbCipher(
            KeyData.key1A474B1C2,
            KeyData.key2A474B1C2,
        )
        "5BFBA864-BBA9-42DB-8EAD-49B5F412BD81" -> DesEdeCbcCipher(
            KeyData.key15BFBA864,
            KeyData.key25BFBA864,
            KeyData.iv5BFBA864,
        )
        "6E0B65FF-0B5B-459C-8FCE-EC7F2BEA9FF5" -> DesEdeEcbCipher(
            KeyData.key16E0B65FF,
            KeyData.key26E0B65FF,
        )
        "B809531F-0007-4B5B-923B-4BD560398113" -> ZucCipher(
            KeyData.keyB809531F,
            KeyData.ivB809531F,
        )
        "F3974434-C0DD-4C20-9E87-DDB6814A1C48" -> Sm4CbcCipher(
            KeyData.keyF3974434,
            KeyData.ivF3974434,
        )
        "ED382482-F72C-4C41-A76D-28EEA0F1F2AF" -> Sm4EcbCipher(
            KeyData.keyED382482,
        )
        "B3047D4E-67DF-4864-A6A5-DF9B9E525C79" -> ModXteaCipher(
            KeyData.key1B3047D4E,
            KeyData.key2B3047D4E,
            KeyData.key3B3047D4E,
        )
        "C32C68F9-CA81-4260-A329-BBAFD1A9CCD1" -> ModXteaIvCipher(
            KeyData.key1C32C68F9,
            KeyData.key2C32C68F9,
            KeyData.key3C32C68F9,
            KeyData.ivC32C68F9,
        )
        else -> throw IllegalArgumentException("unknown algorithm: $algoId")
    }
}
