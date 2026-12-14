package com.smartvpn.universal.core.extraction

import android.content.pm.PackageManager
import android.os.Environment
import rikka.shizuku.Shizuku
import java.io.File

class ShizukuExtractor {

    fun isShizukuAvailable(): Boolean {
        return try {
            !Shizuku.isPreV11() &&
                Shizuku.pingBinder() &&
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
            false
        }
    }

    fun requestShizukuPermission(): Boolean {
        return try {
            if (Shizuku.isPreV11() || !Shizuku.pingBinder()) return false
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
            }
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
            false
        }
    }

    fun executeAdbBackup(packageName: String): ByteArray? {
        return try {
            if (!isShizukuAvailable()) return null
            @Suppress("DEPRECATION")
            val downloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!downloadDir.exists()) downloadDir.mkdirs()
            val backupFile = File(downloadDir, "smartvpn_backup.ab")
            if (backupFile.exists()) backupFile.delete()

            val command = arrayOf("sh", "-c", "bu backup -f ${backupFile.absolutePath} -noapk $packageName")
            val newProcessMethod = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            ).apply { isAccessible = true }
            val process = newProcessMethod.invoke(null, command, null, null) as Process
            process.waitFor()

            if (process.exitValue() == 0 && backupFile.exists() && backupFile.length() > 0) {
                val bytes = backupFile.readBytes()
                backupFile.delete()
                bytes
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val SHIZUKU_PERMISSION_REQUEST_CODE = 1042
    }
}
