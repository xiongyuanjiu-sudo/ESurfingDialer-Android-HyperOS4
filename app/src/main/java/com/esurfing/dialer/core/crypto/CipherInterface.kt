package com.esurfing.dialer.core.crypto

interface CipherInterface {
    val algorithmName: String
    fun encrypt(text: String): String
    fun decrypt(hexText: String): String
}
