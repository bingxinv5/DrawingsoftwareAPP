package com.bltcy.aiart.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.webkit.MimeTypeMap
import java.io.ByteArrayOutputStream

/**
 * 文件/图片处理工具类
 */
object FileUtils {

    /**
     * 将图片 URI 压缩并编码为 Base64 data URI
     * @param maxDim 最大边长 (px), 默认 1024
     * @param quality JPEG 压缩质量, 默认 80
     */
    fun imageUriToBase64(context: Context, uri: Uri, maxDim: Int = 1024, quality: Int = 80): String? {
        return try {
            val inputStream = context.contentResolver.openInputStream(uri) ?: return null
            val originalBitmap = BitmapFactory.decodeStream(inputStream)
            inputStream.close()

            if (originalBitmap == null) return null

            val scale = minOf(maxDim.toFloat() / originalBitmap.width, maxDim.toFloat() / originalBitmap.height)
            val finalBitmap = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    originalBitmap,
                    (originalBitmap.width * scale).toInt(),
                    (originalBitmap.height * scale).toInt(),
                    true
                )
            } else {
                originalBitmap
            }

            val outputStream = ByteArrayOutputStream()
            finalBitmap.compress(Bitmap.CompressFormat.JPEG, quality, outputStream)
            val bytes = outputStream.toByteArray()

            if (finalBitmap != originalBitmap) finalBitmap.recycle()
            originalBitmap.recycle()

            val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            "data:image/jpeg;base64,$b64"
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * 获取文件名
     */
    fun getFileName(context: Context, uri: Uri): String {
        var name = "未知文件"
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex >= 0 && cursor.moveToFirst()) {
                    name = cursor.getString(nameIndex)
                }
            }
        } catch (_: Exception) {}
        return name
    }

    /**
     * 获取文件 MIME 类型
     */
    fun getFileMimeType(context: Context, uri: Uri): String {
        return context.contentResolver.getType(uri) ?: "application/octet-stream"
    }

    /**
     * 获取文件大小 (bytes)
     */
    fun getFileSize(context: Context, uri: Uri): Long {
        var size = 0L
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIndex >= 0 && cursor.moveToFirst()) {
                    size = cursor.getLong(sizeIndex)
                }
            }
        } catch (_: Exception) {}
        return size
    }

    /**
     * 将任意文件 URI 编码为 Base64
     */
    fun fileUriToBase64(context: Context, uri: Uri): String? {
        return try {
            val inputStream = context.contentResolver.openInputStream(uri) ?: return null
            val bytes = inputStream.readBytes()
            inputStream.close()
            val mimeType = getFileMimeType(context, uri)
            val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            "data:$mimeType;base64,$b64"
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * 判断 URI 是否是图片
     */
    fun isImageUri(context: Context, uri: Uri): Boolean {
        val mime = getFileMimeType(context, uri)
        return mime.startsWith("image/")
    }

    /**
     * 格式化文件大小
     */
    fun formatFileSize(bytes: Long): String {
        return when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> "${bytes / 1024} KB"
            bytes < 1024 * 1024 * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
            else -> String.format("%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        }
    }

    /**
     * 读取文件内容为文本
     * @param maxLength 最大读取字符数，超出则截断
     */
    fun readFileAsText(context: Context, uri: Uri, maxLength: Int = 50000): String? {
        return try {
            val inputStream = context.contentResolver.openInputStream(uri) ?: return null
            val text = inputStream.bufferedReader().use { it.readText() }
            if (text.length > maxLength) text.take(maxLength) + "\n...(内容已截断)" else text
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * 判断 MIME 类型是否为文本类文件
     */
    fun isTextBasedFile(mimeType: String): Boolean {
        if (mimeType.startsWith("text/")) return true
        return mimeType in setOf(
            "application/json", "application/xml", "application/javascript",
            "application/x-python", "application/x-sh", "application/sql",
            "application/yaml", "application/x-yaml", "application/csv",
            "application/xhtml+xml", "application/x-httpd-php",
            "application/x-latex", "application/x-tex",
            "application/markdown"
        )
    }
}
