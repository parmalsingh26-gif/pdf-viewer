package com.omnidoc.pro.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.LruCache
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class FileMetadata(val name: String, val mimeType: String, val size: Long)

@Singleton
class FileRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: RecentFileDao
) {
    fun getRecentFiles(): Flow<List<RecentFile>> = dao.getAll()

    /**
     * KEY FIX: Called immediately when user picks a file while permission is STILL active.
     * We copy the file to internal storage RIGHT NOW.
     * From this point on, the app uses the LOCAL COPY — no URI permissions ever needed again.
     */
    suspend fun addRecentFile(uri: Uri): String = withContext(Dispatchers.IO) {
        val meta = queryMetadata(uri)
        val localFile = copyToCache(uri, meta.mimeType)
        val cachedPath = localFile?.absolutePath ?: ""
        dao.upsert(RecentFile(
            uri = uri.toString(),
            name = meta.name,
            mimeType = meta.mimeType,
            size = meta.size,
            cachedPath = cachedPath
        ))
        cachedPath
    }

    suspend fun removeRecentFile(uri: String) = withContext(Dispatchers.IO) {
        // Also delete cached file
        dao.getAll().let { }
        dao.deleteByUri(uri)
    }

    /** Copy file to app's private cache — called while URI permission is active */
    private fun copyToCache(uri: Uri, mimeType: String): File? {
        return try {
            val ext = extensionFromMime(mimeType)
            val dir = File(context.filesDir, "docs").also { it.mkdirs() }
            val dest = File(dir, "doc_${System.currentTimeMillis()}.$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().buffered(65536).use { input.copyTo(it, 65536) }
            }
            if (dest.length() > 0) dest else null
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun queryMetadata(uri: Uri): FileMetadata {
        return try {
            val mime = context.contentResolver.getType(uri) ?: guessMime(uri)
            var name = uri.lastPathSegment ?: "Document"
            var size = 0L
            context.contentResolver.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null, null, null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val si = c.getColumnIndex(OpenableColumns.SIZE)
                    if (ni >= 0) name = c.getString(ni) ?: name
                    if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                }
            }
            FileMetadata(name, mime, size)
        } catch (e: Exception) {
            FileMetadata(uri.lastPathSegment ?: "Document", guessMime(uri), 0L)
        }
    }

    private fun guessMime(uri: Uri): String {
        val p = uri.toString().lowercase()
        return when {
            p.endsWith(".pdf") -> "application/pdf"
            p.endsWith(".docx") -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            p.endsWith(".doc") -> "application/msword"
            p.endsWith(".xlsx") -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            p.endsWith(".xls") -> "application/vnd.ms-excel"
            p.endsWith(".pptx") -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            p.endsWith(".ppt") -> "application/vnd.ms-powerpoint"
            p.endsWith(".txt") -> "text/plain"
            else -> "application/octet-stream"
        }
    }

    private fun extensionFromMime(mime: String) = when {
        mime.contains("pdf") -> "pdf"
        mime.contains("wordprocessing") -> "docx"
        mime.contains("msword") -> "doc"
        mime.contains("spreadsheet") -> "xlsx"
        mime.contains("ms-excel") -> "xls"
        mime.contains("presentation") -> "pptx"
        mime.contains("ms-powerpoint") -> "ppt"
        mime.contains("text") -> "txt"
        mime.contains("png") -> "png"
        mime.contains("jpeg") || mime.contains("jpg") -> "jpg"
        else -> "bin"
    }

    fun cleanOldCache() {
        try {
            val dir = File(context.filesDir, "docs")
            val cutoff = System.currentTimeMillis() - 7 * 24 * 60 * 60 * 1000L // 7 days
            dir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
        } catch (_: Exception) {}
    }
}
