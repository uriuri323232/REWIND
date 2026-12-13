package com.rewind.app.engine

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/** חישוב SHA-256 בזרם, במקטעים. קובץ גדול לעולם לא נטען כולו לזיכרון. */
object HashEngine {
    const val BUFFER = 256 * 1024

    suspend fun sha256(input: InputStream, onChunk: (suspend () -> Unit)? = null): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(BUFFER)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            md.update(buf, 0, n)
            currentCoroutineContext().ensureActive()
            onChunk?.invoke()
        }
        return md.digest().toHex()
    }

    suspend fun sha256(file: File, onChunk: (suspend () -> Unit)? = null): String =
        file.inputStream().use { sha256(it, onChunk) }

    fun ByteArray.toHex(): String {
        val hex = "0123456789abcdef"
        val sb = StringBuilder(size * 2)
        for (b in this) {
            val v = b.toInt() and 0xff
            sb.append(hex[v ushr 4]).append(hex[v and 0x0f])
        }
        return sb.toString()
    }
}
