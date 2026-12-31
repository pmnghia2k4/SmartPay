package com.example.smartpay.notifications

import java.security.MessageDigest

internal fun notificationHash(value: String): String {
    val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
    val hex = "0123456789abcdef"
    return buildString(bytes.size * 2) {
        for (byte in bytes) {
            val unsigned = byte.toInt() and 0xff
            append(hex[unsigned ushr 4]); append(hex[unsigned and 0x0f])
        }
    }
}
