package com.frlite.mcd2

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import java.io.InputStream

/**
 * Android 10+ 通过 MediaStore 写入系统「下载」目录，无需存储权限。
 * 单独放在一个类里，避免低版本设备加载到 API 29 才有的 MediaStore.Downloads。
 */
@RequiresApi(Build.VERSION_CODES.Q)
object MediaStoreDownloader {

    fun save(context: Context, open: () -> InputStream, name: String, mime: String): String {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("insert failed")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                open().use { input -> input.copyTo(out) }
            } ?: throw IllegalStateException("open failed")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri.toString()
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }
}
