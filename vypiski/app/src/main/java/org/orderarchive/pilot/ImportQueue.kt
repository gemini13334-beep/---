package org.orderarchive.pilot

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.ArrayDeque
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

class ImportQueue(
    private val context: Context,
    private val store: ArchiveStore
) : AutoCloseable {

    private val worker: ExecutorService = Executors.newSingleThreadExecutor()
    private val clock: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor()
    private val stop = AtomicBoolean(false)
    private val resolver: ContentResolver = context.contentResolver
    private val stage: File = File(context.filesDir, "staging").apply { mkdirs() }

    private val _initialized = MutableStateFlow(false)
    val initialized: StateFlow<Boolean> = _initialized.asStateFlow()

    private val _progress = MutableStateFlow(ImportProgress())
    val progress: StateFlow<ImportProgress> = _progress.asStateFlow()

    private val _published = MutableStateFlow(0L)
    val published: StateFlow<Long> = _published.asStateFlow()

    @Volatile
    private var processingSince: Long = 0L

    @Volatile
    private var estimateMillis: Long = 0L

    private data class Candidate(
        val uri: Uri,
        val title: String,
        val folder: FolderPath
    )

    private data class Job(
        val id: Long,
        val selection: JSONObject,
        val status: String
    )

    private data class Task(
        val id: Long,
        val candidate: Candidate
    )

    private class ImportException(message: String) : IOException(message)

    init {
        clock.scheduleWithFixedDelay(
            { tickEta() },
            1L,
            1L,
            TimeUnit.SECONDS
        )
        worker.execute {
            try {
                cleanStaging()
                migratePilot()
                val activeJob = nextJob()
                if (activeJob != null) {
                    update(activeJob.id)
                } else {
                    update(null)
                }
                _initialized.value = true
                if (activeJob != null) {
                    work()
                }
            } catch (_: Exception) {
                _progress.value = ImportProgress(
                    status = "failed",
                    message = "Не удалось открыть очередь. Проверьте свободное место."
                )
            } finally {
                _initialized.value = true
            }
        }
    }

    private fun tickEta() {
        val current = _progress.value
        val startedAt = processingSince
        val estimate = estimateMillis
        if (!current.active || current.remainingSeconds == null || startedAt == 0L || estimate <= 0L) {
            return
        }
        val elapsed = SystemClock.elapsedRealtime() - startedAt
        val remainingItems = (current.total - current.done).coerceAtLeast(1)
        val stallThreshold = maxOf(8000L, (3L * estimate) / remainingItems.toLong())
        val updatedRemaining = if (elapsed < stallThreshold) {
            ((estimate - elapsed + 999L) / 1000L).coerceAtLeast(1L)
        } else {
            null
        }
        _progress.compareAndSet(current, current.copy(remainingSeconds = updatedRemaining))
    }

    private fun cleanStaging() {
        stage.listFiles()?.forEach { it.delete() }
        store.originalsDir.listFiles()?.forEach { file ->
            if (!store.hasSource(file.nameWithoutExtension)) {
                file.delete()
            }
        }
    }

    private fun migratePilot() {
        val legacyPrefs = context.getSharedPreferences("private-archive", Context.MODE_PRIVATE)
        val migrationPrefs = context.getSharedPreferences("migration", Context.MODE_PRIVATE)
        if (migrationPrefs.getBoolean("pilot", false)) return

        val legacyDir = File(context.filesDir, "orders")
        val files = legacyDir.listFiles()?.filter {
            LEGACY_FILE_REGEX.matches(it.name)
        }.orEmpty()

        var anyError = false
        for (file in files) {
            val id = file.nameWithoutExtension
            try {
                if (store.hasSource(id)) continue
                val order = Core.parse(file.readBytes())
                val title = legacyPrefs.getString("$id.name", "Приказ.docx") ?: "Приказ.docx"
                val rawDir = legacyPrefs.getString("$id.dir", "") ?: ""
                val folder = if (rawDir.isBlank() || rawDir == FolderPath.loose.name) {
                    FolderPath.loose
                } else {
                    val segments = rawDir.split(" / ").filter { it.isNotBlank() }
                    if (segments.isEmpty()) {
                        FolderPath.loose
                    } else {
                        FolderPath(
                            segments.indices.map { idx ->
                                FolderPart(
                                    key = "pilot:" + segments.take(idx + 1).joinToString(" / "),
                                    label = segments[idx]
                                )
                            }
                        )
                    }
                }
                file.copyTo(store.original(id, "docx"), overwrite = true)
                store.transaction { db ->
                    store.publish(db, id, title, folder, "docx", order)
                    for (entry in order.entries) {
                        val rawRevs = legacyPrefs.getString("revision.$id.${entry.anchor}", "[]") ?: "[]"
                        val array = runCatching { JSONArray(rawRevs) }.getOrElse { JSONArray() }
                        var baseId: Long? = null
                        for (i in 0 until array.length()) {
                            val obj = array.optJSONObject(i) ?: continue
                            val body = obj.optString("body", "")
                            if (body.isBlank()) continue
                            val basis = obj.optString("basis", "")
                            baseId = store.saveRevisionInTx(
                                db = db,
                                key = EventKey(id, entry.anchor),
                                baseId = baseId,
                                body = body,
                                basis = basis
                            )?.id ?: baseId
                        }
                    }
                }
            } catch (_: Exception) {
                anyError = true
            }
        }
        if (!anyError) {
            migrationPrefs.edit().putBoolean("pilot", true).apply()
        }
        if (files.isNotEmpty()) {
            notifyPublished()
        }
    }

    fun add(tree: Uri?, files: List<Uri>, destination: FolderPath = FolderPath.loose) {
        if (tree == null && files.isEmpty()) return

        val toPersist = if (tree != null) listOf(tree) else files.distinct()
        for (uri in toPersist) {
            runCatching {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }

        stop.set(false)

        // Synchronously transition to an active state BEFORE ImportService starts
        // to eliminate the startup race where ImportService observes idle and stops itself.
        if (!_progress.value.active) {
            _progress.value = ImportProgress(
                jobId = _progress.value.jobId,
                status = "inventory",
                discovered = 0,
                total = 0,
                added = 0,
                skipped = 0,
                errors = 0,
                currentFile = "",
                message = "Подготовка очереди импорта…",
                remainingSeconds = null,
                finishedAt = null
            )
        }

        val selection = JSONObject()
            .put("tree", tree?.toString())
            .put("files", JSONArray(files.distinct().map { it.toString() }))
            .put("destination", destination.json())

        worker.execute {
            try {
                val jobId = store.writableDatabase.insertOrThrow(
                    "import_jobs",
                    null,
                    ContentValues().apply {
                        put("selection", selection.toString())
                        put("status", "inventory")
                    }
                )
                update(jobId)
                work()
            } catch (_: Exception) {
                _progress.value = ImportProgress(
                    status = "failed",
                    message = "Не удалось записать очередь импорта. Проверьте свободное место."
                )
            }
        }
    }

    fun cancel() {
        stop.set(true)
        _progress.update { current ->
            if (current.active) {
                current.copy(message = "Останавливаем после текущего файла…")
            } else {
                current
            }
        }
    }

    fun retry() {
        val current = _progress.value
        if (current.jobId == 0L || current.active) return

        stop.set(false)
        val resumeStatus = if (current.total > 0) "running" else "inventory"
        _progress.value = current.copy(
            status = resumeStatus,
            message = "",
            finishedAt = null
        )

        worker.execute {
            try {
                store.transaction { db ->
                    val hasFiles = current.total > 0
                    if (hasFiles) {
                        db.execSQL(
                            "UPDATE import_files SET status='pending', message='' WHERE job=? AND status='error'",
                            arrayOf(current.jobId)
                        )
                    }
                    jobState(
                        db = db,
                        jobId = current.jobId,
                        status = if (hasFiles) "running" else "inventory",
                        message = "",
                        finished = 0L
                    )
                }
                update(current.jobId)
                work()
            } catch (_: Exception) {
                _progress.value = current.copy(message = "Не удалось возобновить импорт")
            }
        }
    }

    fun dismissFinished() {
        _progress.update { current ->
            if (current.active) current else ImportProgress(status = "idle")
        }
    }

    fun notifyPublished() {
        _published.update { it + 1L }
    }

    fun results(
        jobId: Long = progress.value.jobId,
        filter: ImportStatusFilter = ImportStatusFilter.ALL,
        limit: Int = 500
    ): List<ImportResult> {
        if (jobId <= 0L) return emptyList()
        val whereStatus = when (filter) {
            ImportStatusFilter.ALL -> "status!='pending'"
            ImportStatusFilter.ERROR -> "status='error'"
            ImportStatusFilter.SKIPPED -> "status='skipped'"
            ImportStatusFilter.ADDED -> "status='added'"
        }
        val sql = """
            SELECT id, uri, title, folder, status, message
            FROM import_files
            WHERE job=? AND $whereStatus
            ORDER BY CASE status
                WHEN 'error' THEN 0
                WHEN 'skipped' THEN 1
                WHEN 'added' THEN 2
                ELSE 3
            END, id ASC
            LIMIT ?
        """.trimIndent()
        return store.readableDatabase.rawQuery(
            sql,
            arrayOf(jobId.toString(), limit.coerceAtLeast(1).toString())
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val rawFolder = c.getString(3)
                    val folderLabel = FolderPath.fromJson(rawFolder)?.title ?: rawFolder
                    add(
                        ImportResult(
                            id = c.getLong(0),
                            uri = c.getString(1),
                            title = c.getString(2),
                            folder = folderLabel,
                            status = c.getString(4),
                            message = c.getString(5)
                        )
                    )
                }
            }
        }
    }

    private fun work() {
        while (!stop.get()) {
            val job = nextJob() ?: return
            try {
                if (job.status == "inventory") {
                    scan(job)
                }
                if (stop.get()) {
                    return
                }
                if (_progress.value.status == "running") {
                    importFiles(job.id)
                }
            } catch (_: SecurityException) {
                finish(
                    job.id,
                    "waiting_permission",
                    "Папка недоступна. Выберите её снова в системном диалоге."
                )
            } catch (_: Exception) {
                finish(
                    job.id,
                    "failed",
                    "Не удалось сохранить очередь или прочитать папку. Проверьте свободное место и доступ."
                )
            }
        }
    }

    private fun nextJob(): Job? {
        return store.readableDatabase.rawQuery(
            "SELECT id, selection, status FROM import_jobs WHERE status IN ('inventory','running') ORDER BY id LIMIT 1",
            null
        ).use { c ->
            if (c.moveToFirst()) {
                Job(
                    id = c.getLong(0),
                    selection = JSONObject(c.getString(1)),
                    status = c.getString(2)
                )
            } else {
                null
            }
        }
    }

    private fun scan(job: Job) {
        update(job.id)
        val candidates = LinkedHashMap<Pair<String, String>, Candidate>()
        val rawTree = job.selection.optString("tree", "").takeIf { it.isNotBlank() }
        val treeUri = rawTree?.let { Uri.parse(it) }
        if (treeUri != null) {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            val rootFolder = FolderPath(
                listOf(FolderPart("tree:$rootDocUri", queryDisplayName(rootDocUri)))
            )
            inventory(treeUri, docId, rootFolder, candidates, LinkedHashSet(), 0)
        } else {
            val filesArray = job.selection.optJSONArray("files") ?: JSONArray()
            val rawDestination = job.selection.optString("destination", "").takeIf { it.isNotBlank() }
            val destination = rawDestination?.let { FolderPath.fromJson(it) } ?: FolderPath.loose
            for (i in 0 until filesArray.length()) {
                if (stop.get()) break
                val uri = Uri.parse(filesArray.getString(i))
                val key = uri.toString() to destination.key
                candidates[key] = Candidate(uri, queryDisplayName(uri), destination)
                _progress.update { it.copy(discovered = candidates.size) }
            }
        }

        if (stop.get()) {
            finish(job.id, "cancelled", "")
            return
        }

        store.transaction { db ->
            for (candidate in candidates.values) {
                db.insertWithOnConflict(
                    "import_files",
                    null,
                    ContentValues().apply {
                        put("job", job.id)
                        put("uri", candidate.uri.toString())
                        put("title", candidate.title)
                        put("folder", candidate.folder.json())
                    },
                    SQLiteDatabase.CONFLICT_IGNORE
                )
            }
            val nextStatus = if (candidates.isEmpty()) "empty" else "running"
            val finishedAt = if (candidates.isEmpty()) System.currentTimeMillis() else 0L
            jobState(db, job.id, nextStatus, "", finishedAt)
        }
        update(job.id)
        if (candidates.isEmpty()) {
            store.pruneOldJobs()
        }
    }

    private fun queryDisplayName(uri: Uri): String {
        val cursor = resolver.query(
            uri,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null
        ) ?: return "Документ"
        return cursor.use { c ->
            if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } ?: "Документ"
            else "Документ"
        }
    }

    private fun inventory(
        tree: Uri,
        documentId: String,
        folder: FolderPath,
        out: MutableMap<Pair<String, String>, Candidate>,
        visited: MutableSet<String>,
        depth: Int
    ) {
        if (!visited.add(documentId) || stop.get()) return
        if (depth > MAX_TREE_DEPTH || visited.size > MAX_CANDIDATES || out.size > MAX_CANDIDATES) {
            throw IOException("Превышен предел глубины или числа файлов")
        }

        val childDirs = ArrayList<Pair<String, FolderPath>>()
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)
        val cursor = resolver.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            ),
            null,
            null,
            null
        ) ?: throw IOException("Не удалось прочитать содержимое папки")

        cursor.use { c ->
            while (!stop.get() && c.moveToNext()) {
                val childId = c.getString(0) ?: continue
                val childName = c.getString(1)?.takeIf { it.isNotBlank() } ?: "Документ"
                val mime = c.getString(2)
                val childUri = DocumentsContract.buildDocumentUriUsingTree(tree, childId)

                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    val subFolder = FolderPath(
                        folder.parts + FolderPart("tree:$childUri", childName)
                    )
                    childDirs.add(childId to subFolder)
                } else {
                    val lower = childName.lowercase(Locale.ROOT)
                    if (!lower.endsWith(".docx") && !lower.endsWith(".doc")) {
                        continue
                    }
                    out[childUri.toString() to folder.key] = Candidate(childUri, childName, folder)
                    if (out.size > MAX_CANDIDATES) {
                        throw IOException("Слишком много файлов в выбранной папке")
                    }
                    if (out.size % 16 == 1) {
                        _progress.update { it.copy(discovered = out.size) }
                    }
                }
            }
        }

        for ((subId, subFolder) in childDirs) {
            if (stop.get()) return
            inventory(tree, subId, subFolder, out, visited, depth + 1)
        }
    }

    private fun importFiles(jobId: Long) {
        val recentDurations = ArrayDeque<Long>()
        val batchStart = SystemClock.elapsedRealtime()

        while (!stop.get()) {
            val task = store.readableDatabase.rawQuery(
                "SELECT id, uri, title, folder FROM import_files WHERE job=? AND status='pending' ORDER BY id LIMIT 1",
                arrayOf(jobId.toString())
            ).use { c ->
                if (c.moveToFirst()) {
                    val id = c.getLong(0)
                    val uri = Uri.parse(c.getString(1))
                    val title = c.getString(2)
                    val folder = FolderPath.fromJson(c.getString(3)) ?: FolderPath.loose
                    Task(id, Candidate(uri, title, folder))
                } else {
                    null
                }
            } ?: break

            val itemStart = SystemClock.elapsedRealtime()
            val current = _progress.value
            val remaining = (current.total - current.done).coerceAtLeast(0)
            estimateMillis = if (
                recentDurations.size >= 3 &&
                itemStart - batchStart >= 3000L &&
                remaining > 0
            ) {
                val sorted = recentDurations.sorted()
                val median = sorted[sorted.size / 2]
                (median * remaining.toLong()).coerceAtLeast(1L)
            } else {
                0L
            }
            processingSince = itemStart
            _progress.value = current.copy(
                currentFile = task.candidate.title,
                remainingSeconds = if (estimateMillis > 0L) (estimateMillis + 999L) / 1000L else null
            )

            try {
                importOne(task)
            } catch (_: SecurityException) {
                processingSince = 0L
                finish(
                    jobId,
                    "waiting_permission",
                    "Доступ к файлу отозван. Выберите файл или папку снова."
                )
                return
            } catch (e: Exception) {
                val msg = if (e is ImportException) {
                    e.message ?: "Ошибка импорта файла"
                } else {
                    "Не удалось прочитать или сохранить файл. Проверьте целостность и свободное место."
                }
                store.transaction { db ->
                    fileState(db, task.id, "error", msg)
                }
            }

            processingSince = 0L
            if (recentDurations.size == 8) {
                recentDurations.removeFirst()
            }
            recentDurations.addLast(SystemClock.elapsedRealtime() - itemStart)
            update(jobId)
        }

        val finalProgress = _progress.value
        val finalState = when {
            stop.get() && finalProgress.done < finalProgress.total -> "cancelled"
            finalProgress.errors > 0 -> "completed_with_errors"
            else -> "completed"
        }
        finish(jobId, finalState, "")
    }

    private fun importOne(task: Task) {
        val candidate = task.candidate
        val declaredExt = candidate.title.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (declaredExt != "docx" && declaredExt != "doc") {
            fileState(
                store.writableDatabase,
                task.id,
                "skipped",
                "Поддерживаются только DOC и DOCX"
            )
            return
        }

        val mime = resolver.getType(candidate.uri)
        if (mime != null && mime.startsWith("image/", ignoreCase = true)) {
            throw ImportException("Файл не является документом Word")
        }

        val stageFile = File.createTempFile("source-", ".part", stage)
        var targetFile: File? = null
        var sourceId: String? = null
        try {
            val input = resolver.openInputStream(candidate.uri)
                ?: throw IOException("Не удалось открыть файл")

            val digest = MessageDigest.getInstance("SHA-256")
            val header = ByteArray(8)
            var headerLen = 0
            var totalBytes = 0L

            input.use { rawIn ->
                DigestInputStream(rawIn, digest).use { digIn ->
                    FileOutputStream(stageFile).use { fos ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = digIn.read(buffer)
                            if (read < 0) break
                            totalBytes += read
                            if (totalBytes > MAX_FILE_BYTES) {
                                throw ImportException("Файл слишком большой (максимум 20 МБ)")
                            }
                            if (headerLen < header.size) {
                                val take = minOf(read, header.size - headerLen)
                                System.arraycopy(buffer, 0, header, headerLen, take)
                                headerLen += take
                            }
                            fos.write(buffer, 0, read)
                        }
                        fos.flush()
                        fos.fd.sync()
                    }
                }
            }

            if (totalBytes == 0L) {
                throw ImportException("Файл пуст")
            }

            val actualExt = detectFormat(header, headerLen)
                ?: throw ImportException(
                    if (declaredExt == "doc") {
                        "Неверный формат DOC. Локально пересохраните копию как DOCX."
                    } else {
                        "Сигнатура файла не соответствует DOCX"
                    }
                )

            val id = toHex(digest.digest())
            sourceId = id

            // Fast dedup path before parsing
            val alreadyPresent = synchronized(store) {
                if (store.hasSource(id)) {
                    store.transaction { db ->
                        val addedLocation = store.publish(
                            db,
                            id,
                            candidate.title,
                            candidate.folder,
                            actualExt,
                            null
                        )
                        if (addedLocation) {
                            fileState(db, task.id, "added", "Добавлен в папку из архива")
                        } else {
                            fileState(db, task.id, "skipped", "Этот приказ уже есть в папке")
                        }
                    }
                    true
                } else {
                    false
                }
            }
            if (alreadyPresent) {
                notifyPublished()
                return
            }

            // Parse OUTSIDE synchronized(store) so search & UI stay responsive
            val bytes = stageFile.readBytes()
            val order = if (actualExt == "doc") {
                try {
                    LegacyDoc.read(bytes)
                } catch (_: LinkageError) {
                    throw ImportException(
                        "DOC не поддержан на этом устройстве. Локально пересохраните копию как DOCX."
                    )
                } catch (_: Exception) {
                    throw ImportException(
                        "DOC не прочитан. Локально пересохраните копию как DOCX."
                    )
                }
            } else {
                try {
                    Core.parse(bytes)
                } catch (e: Exception) {
                    throw ImportException(
                        e.message?.takeIf { it.isNotBlank() }
                            ?: "Не удалось прочитать DOCX. Проверьте целостность файла."
                    )
                }
            }

            if (order.paragraphs.size > MAX_PARAGRAPHS ||
                order.paragraphs.any { it.length > MAX_PARAGRAPH_CHARS }
            ) {
                throw ImportException("Документ превышает предел размера текста")
            }

            // Hold synchronized(store) ONLY around dedup check + rename + DB publish
            val dest = store.original(id, actualExt)
            targetFile = dest
            synchronized(store) {
                if (store.hasSource(id)) {
                    store.transaction { db ->
                        val addedLocation = store.publish(
                            db,
                            id,
                            candidate.title,
                            candidate.folder,
                            actualExt,
                            null
                        )
                        if (addedLocation) {
                            fileState(db, task.id, "added", "Добавлен в папку из архива")
                        } else {
                            fileState(db, task.id, "skipped", "Этот приказ уже есть в папке")
                        }
                    }
                } else {
                    store.transaction { db ->
                        moveFile(stageFile, dest)
                        store.publish(db, id, candidate.title, candidate.folder, actualExt, order)
                        fileState(
                            db,
                            task.id,
                            "added",
                            if (order.manualStructure) "Доступен текст для поиска и ручного просмотра" else ""
                        )
                    }
                }
            }
            notifyPublished()
        } finally {
            stageFile.delete()
            val dest = targetFile
            val id = sourceId
            if (dest != null && id != null && dest.exists() && !store.hasSource(id)) {
                dest.delete()
            }
        }
    }

    private fun detectFormat(header: ByteArray, length: Int): String? {
        if (length >= ZIP_MAGIC.size &&
            ZIP_MAGIC.indices.all { header[it] == ZIP_MAGIC[it] }
        ) {
            return "docx"
        }
        if (length >= OLE2_MAGIC.size &&
            OLE2_MAGIC.indices.all { header[it] == OLE2_MAGIC[it] }
        ) {
            return "doc"
        }
        return null
    }

    private fun moveFile(src: File, dest: File) {
        dest.parentFile?.mkdirs()
        if (src.renameTo(dest)) return
        src.copyTo(dest, overwrite = true)
        src.delete()
    }

    private fun toHex(bytes: ByteArray): String {
        val hex = CharArray(bytes.size * 2)
        val digits = "0123456789abcdef"
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            hex[i * 2] = digits[v ushr 4]
            hex[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(hex)
    }

    private fun fileState(db: SQLiteDatabase, fileId: Long, status: String, message: String) {
        db.execSQL(
            "UPDATE import_files SET status=?, message=? WHERE id=?",
            arrayOf<Any>(status, message, fileId)
        )
    }

    private fun jobState(
        db: SQLiteDatabase,
        jobId: Long,
        status: String,
        message: String,
        finished: Long
    ) {
        db.execSQL(
            "UPDATE import_jobs SET status=?, message=?, finished=? WHERE id=?",
            arrayOf<Any>(status, message, finished, jobId)
        )
    }

    private fun finish(jobId: Long, status: String, message: String) {
        processingSince = 0L
        estimateMillis = 0L
        jobState(store.writableDatabase, jobId, status, message, System.currentTimeMillis())
        update(jobId)
        store.pruneOldJobs()
    }

    private fun update(jobId: Long?) {
        val where = if (jobId == null) "" else "WHERE id=?"
        val args = jobId?.let { arrayOf(it.toString()) }
        val db = store.readableDatabase

        val updated = db.rawQuery(
            "SELECT id, status, message, finished FROM import_jobs $where ORDER BY id DESC LIMIT 1",
            args
        ).use { c ->
            if (!c.moveToFirst()) return
            val id = c.getLong(0)
            val status = c.getString(1)
            val message = c.getString(2)
            val finished = c.getLong(3)

            val counts = HashMap<String, Int>()
            db.rawQuery(
                "SELECT status, COUNT(*) FROM import_files WHERE job=? GROUP BY status",
                arrayOf(id.toString())
            ).use { fc ->
                while (fc.moveToNext()) {
                    counts[fc.getString(0)] = fc.getInt(1)
                }
            }

            val total = counts.values.sum()
            val added = counts["added"] ?: 0
            val skipped = counts["skipped"] ?: 0
            val errors = counts["error"] ?: 0
            val prev = _progress.value
            val isActive = status == "inventory" || status == "running"

            ImportProgress(
                jobId = id,
                status = status,
                discovered = if (status == "inventory") prev.discovered else total,
                total = total,
                added = added,
                skipped = skipped,
                errors = errors,
                currentFile = if (isActive) prev.currentFile else "",
                message = message,
                remainingSeconds = if (isActive) prev.remainingSeconds else null,
                finishedAt = finished.takeIf { it > 0L }
            )
        }
        _progress.value = updated
    }

    override fun close() {
        stop.set(true)
        clock.shutdownNow()
        worker.shutdown()
        worker.awaitTermination(5L, TimeUnit.SECONDS)
    }

    companion object {
        private const val MAX_FILE_BYTES = 20L * 1024L * 1024L
        private const val MAX_TREE_DEPTH = 48
        private const val MAX_CANDIDATES = 50_000
        private const val MAX_PARAGRAPHS = 75_000
        private const val MAX_PARAGRAPH_CHARS = 200_000

        private val LEGACY_FILE_REGEX = Regex("[a-f0-9]{64}\\.docx")
        private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
        private val OLE2_MAGIC = byteArrayOf(
            0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(),
            0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte()
        )
    }
}
