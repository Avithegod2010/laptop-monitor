package io.github.avithegod.laptopmonitor.data

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.OutputStream

/** Writes a downloaded file somewhere the user can find it. */
object FileDownloads {

    private val MIME = mapOf(
        "txt" to "text/plain",
        "log" to "text/plain",
        "json" to "application/json",
        "csv" to "text/csv",
        "pdf" to "application/pdf",
        "png" to "image/png",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "webp" to "image/webp",
        "mp4" to "video/mp4",
        "mp3" to "audio/mpeg",
        "zip" to "application/zip",
        "apk" to "application/vnd.android.package-archive",
    )

    private val ILLEGAL = charArrayOf('\\', '/', ':', '*', '?', '"', '<', '>', '|')

    fun mimeFor(name: String): String =
        MIME[name.substringAfterLast('.', "").lowercase()] ?: "application/octet-stream"

    /** Returns a short message describing where the file went. */
    fun save(context: Context, name: String, write: (OutputStream) -> Unit): String {
        val mime = mimeFor(name)
        val safeName = name.map { if (it in ILLEGAL) '_' else it }.joinToString("")
            .ifBlank { "download" }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("could not create the file")
            try {
                resolver.openOutputStream(uri)?.use(write) ?: error("could not open the file")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (error: Throwable) {
                resolver.delete(uri, null, null)
                throw error
            }
            return "Saved to Downloads/" + safeName
        }

        // Android 8-9 have no MediaStore.Downloads, so use the app folder.
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        dir.mkdirs()
        val file = File(dir, safeName)
        file.outputStream().use(write)
        return "Saved to " + file.absolutePath
    }
}
