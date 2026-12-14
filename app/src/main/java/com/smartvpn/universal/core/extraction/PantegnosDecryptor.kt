package com.smartvpn.universal.core.extraction

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.InflaterInputStream

class PantegnosDecryptor {
    fun decryptPayload(payload: ByteArray): String {
        val rawText = String(payload, Charsets.UTF_8)
        val inflatedBytes = if (rawText.startsWith("ANDROID BACKUP")) {
            val headerEnd = findFourthNewline(payload)
            if (headerEnd in 1 until payload.size) {
                try {
                    val compressedStream = ByteArrayInputStream(payload, headerEnd, payload.size - headerEnd)
                    val inflater = InflaterInputStream(compressedStream)
                    val out = ByteArrayOutputStream()
                    inflater.copyTo(out)
                    out.toByteArray()
                } catch (_: Exception) {
                    payload
                }
            } else {
                payload
            }
        } else {
            payload
        }

        // Strip null bytes from tar headers so multi-file text configs are cleanly parseable
        val cleaned = StringBuilder(inflatedBytes.size)
        for (b in inflatedBytes) {
            val ch = b.toInt() and 0xFF
            if (ch == 0) {
                cleaned.append('\n')
            } else if (ch == 9 || ch == 10 || ch == 13 || ch >= 32) {
                cleaned.append(ch.toChar())
            }
        }
        return cleaned.toString()
    }

    private fun findFourthNewline(data: ByteArray): Int {
        var count = 0
        for (i in data.indices) {
            if (data[i] == '\n'.code.toByte()) {
                count++
                if (count == 4) return i + 1
            }
        }
        return -1
    }
}
