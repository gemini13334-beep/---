package org.orderarchive.pilot

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

class PreparedExport(
    val dir: File,
    val resolver: ContentResolver,
    val context: Context
) {
    private val manifest = AtomicFile(File(dir, "current.json"))
    private val _pending: MutableStateFlow<ExportInfo?>
    val pending: StateFlow<ExportInfo?>

    private val _working = MutableStateFlow(false)
    val working: StateFlow<Boolean> = _working.asStateFlow()

    init {
        dir.mkdirs()
        val restored = restore()
        _pending = MutableStateFlow(restored)
        pending = _pending.asStateFlow()

        val activePartName = restored?.let { partFile(it).name }
        dir.listFiles()?.forEach { file ->
            if (file.name.endsWith(".part") && file.name != activePartName) {
                file.delete()
            }
        }
    }

    private fun partFile(info: ExportInfo): File = File(dir, "${info.id}.part")

    private fun restore(): ExportInfo? = runCatching {
        val raw = manifest.readFully().toString(Charsets.UTF_8)
        val obj = JSONObject(raw)
        val id = obj.getString("id")
        UUID.fromString(id)
        val mime = obj.getString("mime")
        val name = obj.getString("name")
        val info = ExportInfo(id = id, mime = mime, name = name)
        val file = partFile(info)
        if (file.isFile && file.length() > 0L) info else null
    }.getOrNull()

    fun prepare(name: String, mime: String, writer: (OutputStream) -> Unit): ExportInfo {
        if (!_working.compareAndSet(false, true)) {
            throw IllegalStateException("Подождите завершения текущего сохранения")
        }
        val info = ExportInfo(
            id = UUID.randomUUID().toString(),
            mime = mime,
            name = name
        )
        val target = partFile(info)
        try {
            if (!dir.exists() && !dir.mkdirs()) {
                throw IOException("Не удалось открыть хранилище")
            }
            FileOutputStream(target).use { fos ->
                BufferedOutputStream(fos).use { bos ->
                    writer(bos)
                    bos.flush()
                }
                fos.fd.sync()
            }
            if (!target.isFile || target.length() == 0L) {
                throw IOException("Подготовлен пустой файл")
            }

            val payload = JSONObject()
                .put("id", info.id)
                .put("mime", info.mime)
                .put("name", info.name)
                .toString()
                .toByteArray(Charsets.UTF_8)

            val manifestOut = manifest.startWrite()
            try {
                manifestOut.write(payload)
                manifest.finishWrite(manifestOut)
            } catch (e: Exception) {
                manifest.failWrite(manifestOut)
                throw e
            }

            val previous = _pending.value
            _pending.value = info
            if (previous != null && previous.id != info.id) {
                partFile(previous).delete()
            }
            return info
        } catch (e: Exception) {
            target.delete()
            throw e
        } finally {
            _working.value = false
        }
    }

    fun save(id: String, uri: Uri): Boolean {
        if (!_working.compareAndSet(false, true)) return false
        return try {
            val info = _pending.value?.takeIf { it.id == id } ?: return false
            val src = partFile(info)
            if (!src.isFile || src.length() == 0L) {
                clear(info)
                return false
            }
            val output = resolver.openOutputStream(uri, "wt")
                ?: resolver.openOutputStream(uri)
                ?: return false
            output.use { out ->
                FileInputStream(src).use { input ->
                    input.copyTo(out)
                }
                out.flush()
            }
            clear(info)
            true
        } catch (_: Exception) {
            false
        } finally {
            _working.value = false
        }
    }

    fun shareFile(info: ExportInfo): File? = runCatching {
        val src = partFile(info)
        if (!src.isFile || src.length() == 0L) return null
        val shareDir = File(context.cacheDir, "share")
        if (!shareDir.exists() && !shareDir.mkdirs()) return null

        val cutoff = System.currentTimeMillis() - SHARE_TTL_MS
        shareDir.listFiles()?.forEach { existing ->
            if (existing.lastModified() < cutoff) {
                existing.delete()
            }
        }

        val safeName = sanitizeShareName(info.name, info.mime)
        val dest = File(shareDir, safeName)
        FileInputStream(src).use { input ->
            FileOutputStream(dest).use { output ->
                input.copyTo(output)
                output.flush()
            }
        }
        dest.takeIf { it.isFile && it.length() > 0L }
    }.getOrNull()

    fun discard(id: String): Boolean {
        if (!_working.compareAndSet(false, true)) return false
        return try {
            val info = _pending.value?.takeIf { it.id == id } ?: return false
            clear(info)
            true
        } finally {
            _working.value = false
        }
    }

    private fun clear(info: ExportInfo) {
        manifest.delete()
        _pending.value = null
        partFile(info).delete()
    }

    private fun sanitizeShareName(rawName: String, mime: String): String {
        val cleaned = rawName
            .replace(Regex("[/\\\\:*?\"<>|\\p{Cntrl}]+"), "_")
            .trim()
            .trimStart('.')
            .take(160)
        if (cleaned.isNotEmpty()) return cleaned
        val ext = when (mime) {
            "application/pdf" -> "pdf"
            "application/zip" -> "zip"
            else -> "docx"
        }
        return "vypiska.$ext"
    }

    companion object {
        private const val SHARE_TTL_MS = 60L * 60L * 1000L
    }
}
