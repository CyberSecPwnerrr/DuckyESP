package com.duckyesp.app.data.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.duckyesp.app.domain.script.ScriptFileFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

class ScriptFileIo(context: Context) {
    private val appContext = context.applicationContext

    suspend fun read(uri: Uri): Pair<String, String> = withContext(Dispatchers.IO) {
        val name = queryName(uri) ?: "Imported script"
        val bytes = appContext.contentResolver.openInputStream(uri)?.use { input ->
            val buffer = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(8192)
            var total = 0
            while (true) {
                val n = input.read(chunk)
                if (n < 0) break
                total += n
                if (total > MAX_IMPORT_BYTES) throw IOException("File is larger than ${MAX_IMPORT_BYTES / 1024} KB")
                buffer.write(chunk, 0, n)
            }
            buffer.toByteArray()
        } ?: throw IOException("Could not open the selected file")
        name to String(bytes, Charsets.UTF_8)
    }

    suspend fun write(uri: Uri, text: String) = withContext(Dispatchers.IO) {
        val out = appContext.contentResolver.openOutputStream(uri, "wt")
            ?: throw IOException("Could not open the destination file")
        out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    suspend fun shareIntent(scriptName: String, text: String, chooserTitle: String): Intent = withContext(Dispatchers.IO) {
        val dir = File(appContext.cacheDir, "shared").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, ScriptFileFormat.fileNameFor(scriptName))
        file.writeText(text, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, scriptName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        Intent.createChooser(send, chooserTitle).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private fun queryName(uri: Uri): String? {
        if (uri.scheme == "content") {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return c.getString(idx)
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private companion object {
        const val MAX_IMPORT_BYTES = 256 * 1024
    }
}
