package org.orderarchive.pilot

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File
import java.util.UUID
import org.json.JSONArray

class ArchiveStore(
    context: Context,
    name: String = "orders.db",
    val originalsDir: File = File(context.filesDir, "originals")
) : SQLiteOpenHelper(context, name, null, DB_VERSION) {

    init {
        originalsDir.mkdirs()
    }

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE orders (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                number TEXT NOT NULL,
                date TEXT NOT NULL,
                issuer TEXT NOT NULL,
                requisites TEXT NOT NULL,
                search_only INTEGER NOT NULL,
                extension TEXT NOT NULL,
                norm_name TEXT NOT NULL,
                version_group TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX order_number ON orders(number)")
        db.execSQL("CREATE INDEX order_date ON orders(date)")
        db.execSQL("CREATE INDEX order_versions ON orders(version_group)")

        db.execSQL(
            """
            CREATE TABLE locations (
                source TEXT REFERENCES orders(id) ON DELETE CASCADE,
                folder TEXT NOT NULL,
                path TEXT NOT NULL,
                PRIMARY KEY(source, folder)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX location_folder ON locations(folder)")

        db.execSQL(
            """
            CREATE TABLE fragments (
                id INTEGER PRIMARY KEY,
                source TEXT REFERENCES orders(id) ON DELETE CASCADE,
                position INTEGER NOT NULL,
                event INTEGER,
                text TEXT NOT NULL,
                section TEXT NOT NULL,
                UNIQUE(source, position)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE VIRTUAL TABLE fragment_search USING fts4(body, people, tokenize=unicode61)")
        db.execSQL(
            """
            CREATE TRIGGER fragment_delete AFTER DELETE ON fragments
            BEGIN
                DELETE FROM fragment_search WHERE docid=old.id;
            END
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE import_jobs (
                id INTEGER PRIMARY KEY,
                selection TEXT NOT NULL,
                status TEXT NOT NULL,
                message TEXT NOT NULL DEFAULT '',
                finished INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE import_files (
                id INTEGER PRIMARY KEY,
                job INTEGER REFERENCES import_jobs(id) ON DELETE CASCADE,
                uri TEXT NOT NULL,
                title TEXT NOT NULL,
                folder TEXT NOT NULL,
                status TEXT NOT NULL DEFAULT 'pending',
                message TEXT NOT NULL DEFAULT '',
                UNIQUE(job, uri, folder)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX import_pending ON import_files(job, status, id)")

        db.execSQL(
            """
            CREATE TABLE revisions (
                id INTEGER PRIMARY KEY,
                source TEXT REFERENCES orders(id) ON DELETE CASCADE,
                anchor INTEGER NOT NULL,
                body TEXT NOT NULL,
                basis TEXT NOT NULL,
                time INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX revision_event ON revisions(source, anchor, id)")

        db.execSQL(
            "CREATE TABLE suggestions(profile TEXT NOT NULL, type TEXT NOT NULL, PRIMARY KEY(profile, type))"
        )

        createManualDrafts(db)
        createFolders(db)
        createEditedDrafts(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 1 || oldVersion >= DB_VERSION || newVersion != DB_VERSION) {
            throw IllegalStateException("Нет миграции базы архива с версии $oldVersion")
        }
        if (oldVersion == 1) {
            createManualDrafts(db)
        }
        if (oldVersion <= 2) {
            createFolders(db)
            db.execSQL(
                "INSERT OR IGNORE INTO archive_folders(folder, path) SELECT folder, path FROM locations ORDER BY source"
            )
        }
        createEditedDrafts(db)
    }

    private fun createManualDrafts(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE manual_drafts (
                source TEXT NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
                anchor INTEGER NOT NULL,
                selection TEXT NOT NULL,
                time INTEGER NOT NULL,
                PRIMARY KEY(source, anchor)
            )
            """.trimIndent()
        )
    }

    private fun createFolders(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE archive_folders (folder TEXT PRIMARY KEY, path TEXT NOT NULL)")
    }

    private fun createEditedDrafts(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE edited_drafts (
                source TEXT NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
                anchor INTEGER NOT NULL,
                form TEXT NOT NULL,
                time INTEGER NOT NULL,
                PRIMARY KEY(source, anchor)
            )
            """.trimIndent()
        )
    }

    private fun registerFolder(db: SQLiteDatabase, path: FolderPath) {
        db.execSQL(
            "INSERT OR IGNORE INTO archive_folders(folder, path) VALUES(?, ?)",
            arrayOf(path.key, path.json())
        )
    }

    internal fun <T> transaction(action: (SQLiteDatabase) -> T): T {
        val db = writableDatabase
        db.beginTransactionNonExclusive()
        return try {
            val result = action(db)
            db.setTransactionSuccessful()
            result
        } finally {
            db.endTransaction()
        }
    }

    internal fun hasSource(id: String): Boolean {
        return readableDatabase.rawQuery(
            "SELECT 1 FROM orders WHERE id=?",
            arrayOf(id)
        ).use { it.moveToFirst() }
    }

    internal fun original(id: String, extension: String): File =
        File(originalsDir, "$id.$extension")

    internal fun publish(
        db: SQLiteDatabase,
        id: String,
        title: String,
        folder: FolderPath,
        extension: String,
        order: Core.Order?
    ): Boolean {
        if (order != null) {
            val date = Search.dateFromHeader(order.requisites)
            val issuer = Core.fold(order.issuer)
            val number = Search.number(order.number)
            val versionGroup = if (number.isNotEmpty() && date.isNotEmpty() && issuer.isNotEmpty()) {
                "$number|$date|$issuer"
            } else {
                id
            }
            val values = ContentValues().apply {
                put("id", id)
                put("name", title)
                put("number", number)
                put("date", date)
                put("issuer", issuer)
                put("requisites", order.requisites)
                put("search_only", if (order.manualStructure) 1 else 0)
                put("extension", extension)
                put("norm_name", Core.fold(title))
                put("version_group", versionGroup)
            }
            db.insertOrThrow("orders", null, values)
            putFragments(db, id, order)
        }
        registerFolder(db, folder)
        val loc = ContentValues().apply {
            put("source", id)
            put("folder", folder.key)
            put("path", folder.json())
        }
        return db.insertWithOnConflict("locations", null, loc, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }

    private fun putFragments(db: SQLiteDatabase, source: String, order: Core.Order) {
        val entryAnchors = HashSet<Int>(order.entries.size * 2)
        val lineToEvent = HashMap<Int, Int>()
        for (entry in order.entries) {
            entryAnchors.add(entry.anchor)
            for (lineAnchor in entry.lineAnchors) {
                lineToEvent[lineAnchor] = entry.anchor
            }
        }

        var currentSection = ""
        order.paragraphs.forEachIndexed { index, text ->
            val trimmed = text.trim()
            if (SECTION_HEADER.matches(trimmed)) {
                currentSection = Core.fold(trimmed)
            }
            val eventAnchor = if (order.manualStructure) null else lineToEvent[index]
            val values = ContentValues().apply {
                put("source", source)
                put("position", index)
                put("text", text)
                put("section", currentSection)
                if (eventAnchor == null) {
                    putNull("event")
                } else {
                    put("event", eventAnchor)
                }
            }
            val docId = db.insertOrThrow("fragments", null, values)
            if (text.isNotBlank()) {
                val bodyWords = Search.words(text).joinToString(" ")
                val shouldIndexPeople =
                    eventAnchor != null || index in entryAnchors || order.manualStructure
                val people = if (shouldIndexPeople) Search.personIndex(text) else ""
                db.execSQL(
                    "INSERT INTO fragment_search(docid, body, people) VALUES(?, ?, ?)",
                    arrayOf<Any>(docId, bodyWords, people)
                )
            }
        }
    }

    fun folders(): List<FolderPath> {
        return readableDatabase.rawQuery(
            "SELECT path FROM archive_folders ORDER BY path",
            null
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    FolderPath.fromJson(c.getString(0))?.let(::add)
                }
            }
        }
    }

    fun folderOrderCounts(): Map<String, Int> {
        val sourcesByFolder = LinkedHashMap<String, MutableSet<String>>()
        readableDatabase.rawQuery("SELECT folder, path FROM archive_folders", null).use { c ->
            while (c.moveToNext()) {
                val key = c.getString(0)
                sourcesByFolder.getOrPut(key) { LinkedHashSet() }
                FolderPath.fromJson(c.getString(1))?.parts?.forEach { part ->
                    sourcesByFolder.getOrPut(part.key) { LinkedHashSet() }
                }
            }
        }
        readableDatabase.rawQuery("SELECT source, folder, path FROM locations", null).use { c ->
            while (c.moveToNext()) {
                val source = c.getString(0)
                val folderKey = c.getString(1)
                val parsed = FolderPath.fromJson(c.getString(2))
                if (parsed != null) {
                    for (part in parsed.parts) {
                        sourcesByFolder.getOrPut(part.key) { LinkedHashSet() }.add(source)
                    }
                } else {
                    sourcesByFolder.getOrPut(folderKey) { LinkedHashSet() }.add(source)
                }
            }
        }
        return sourcesByFolder.mapValues { it.value.size }
    }

    fun years(): List<String> {
        return readableDatabase.rawQuery(
            "SELECT DISTINCT substr(date, 1, 4) FROM orders WHERE length(date) >= 4 ORDER BY 1 DESC",
            null
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val year = c.getString(0)
                    if (!year.isNullOrBlank()) {
                        add(year)
                    }
                }
            }
        }
    }

    fun createFolder(parent: FolderPath?, label: String): FolderPath {
        val trimmed = validateFolderLabel(label)
        require(parent != FolderPath.loose) { "Нельзя создать подпапку в этом разделе" }

        return transaction { db ->
            val allLocations = folderLocations(foldersInDb(db))
            val duplicate = allLocations.any { existing ->
                existing.parent?.key == parent?.key &&
                    Core.fold(existing.name) == Core.fold(trimmed)
            }
            require(!duplicate) { "Папка с таким названием уже есть" }

            val parts = (parent?.parts ?: emptyList()) +
                FolderPart("local:${UUID.randomUUID()}", trimmed)
            val created = FolderPath(parts)
            registerFolder(db, created)
            created
        }
    }

    fun renameFolder(path: FolderPath, newLabel: String): FolderPath {
        require(path != FolderPath.loose) { "Эту папку нельзя переименовать" }
        val trimmed = validateFolderLabel(newLabel)

        return transaction { db ->
            val allLocations = folderLocations(foldersInDb(db))
            val duplicate = allLocations.any { existing ->
                existing.key != path.key &&
                    existing.parent?.key == path.parent?.key &&
                    Core.fold(existing.name) == Core.fold(trimmed)
            }
            require(!duplicate) { "Папка с таким названием уже есть" }

            val renamed = FolderPath(
                path.parts.dropLast(1) + FolderPart(path.key, trimmed)
            )
            val targetIdx = path.parts.lastIndex

            fun rewrite(candidate: FolderPath): FolderPath? {
                if (!candidate.isIn(path)) return null
                val updatedParts = candidate.parts.mapIndexed { idx, part ->
                    if (idx == targetIdx) FolderPart(part.key, trimmed) else part
                }
                return FolderPath(updatedParts)
            }

            var updatedDirectRow = false
            val folderUpdates = ArrayList<Pair<String, String>>()
            db.rawQuery("SELECT folder, path FROM archive_folders", null).use { c ->
                while (c.moveToNext()) {
                    val key = c.getString(0)
                    val parsed = FolderPath.fromJson(c.getString(1)) ?: continue
                    val rewritten = rewrite(parsed)
                    if (rewritten != null) {
                        folderUpdates.add(key to rewritten.json())
                        if (key == path.key) updatedDirectRow = true
                    }
                }
            }
            for ((key, newJson) in folderUpdates) {
                db.execSQL(
                    "UPDATE archive_folders SET path=? WHERE folder=?",
                    arrayOf(newJson, key)
                )
            }
            if (!updatedDirectRow) {
                registerFolder(db, renamed)
            }

            val locationUpdates = ArrayList<Triple<String, String, String>>()
            db.rawQuery("SELECT source, folder, path FROM locations", null).use { c ->
                while (c.moveToNext()) {
                    val source = c.getString(0)
                    val folderKey = c.getString(1)
                    val parsed = FolderPath.fromJson(c.getString(2)) ?: continue
                    val rewritten = rewrite(parsed)
                    if (rewritten != null) {
                        locationUpdates.add(Triple(source, folderKey, rewritten.json()))
                    }
                }
            }
            for ((source, folderKey, newJson) in locationUpdates) {
                db.execSQL(
                    "UPDATE locations SET path=? WHERE source=? AND folder=?",
                    arrayOf(newJson, source, folderKey)
                )
            }
            renamed
        }
    }

    fun deleteEmptyFolder(path: FolderPath): Boolean {
        if (path == FolderPath.loose) return false
        return transaction { db ->
            var hasOrders = false
            db.rawQuery("SELECT folder, path FROM locations", null).use { c ->
                while (c.moveToNext()) {
                    val folderKey = c.getString(0)
                    val parsed = FolderPath.fromJson(c.getString(1))
                    if (folderKey == path.key || (parsed != null && parsed.isIn(path))) {
                        hasOrders = true
                        break
                    }
                }
            }
            if (hasOrders) return@transaction false

            var hasChildren = false
            db.rawQuery("SELECT folder, path FROM archive_folders", null).use { c ->
                while (c.moveToNext()) {
                    val folderKey = c.getString(0)
                    if (folderKey == path.key) continue
                    val parsed = FolderPath.fromJson(c.getString(1))
                    if (parsed != null && parsed.isIn(path)) {
                        hasChildren = true
                        break
                    }
                }
            }
            if (hasChildren) return@transaction false

            db.delete("archive_folders", "folder=?", arrayOf(path.key)) > 0
        }
    }

    fun moveOrders(ids: Set<String>, from: FolderPath, to: FolderPath): Int {
        if (ids.isEmpty() || from.key == to.key) return 0
        return transaction { db ->
            registerFolder(db, to)
            val destJson = to.json()
            var moved = 0
            for (id in ids) {
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO locations(source, folder, path)
                    SELECT source, ?, ? FROM locations WHERE source=? AND folder=?
                    """.trimIndent(),
                    arrayOf(to.key, destJson, id, from.key)
                )
                moved += db.delete(
                    "locations",
                    "source=? AND folder=?",
                    arrayOf(id, from.key)
                )
            }
            moved
        }
    }

    fun ordersInFolder(folder: FolderPath, limit: Int, offset: Int = 0): SearchPage {
        val db = readableDatabase
        val safeLimit = limit.coerceAtLeast(1)
        val safeOffset = offset.coerceAtLeast(0)
        val total = db.rawQuery(
            "SELECT COUNT(*) FROM locations WHERE folder=?",
            arrayOf(folder.key)
        ).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
        if (total == 0) return SearchPage(0, emptyList())

        val hits = db.rawQuery(
            """
            $CARD_SELECT
            JOIN locations l ON l.source = o.id
            WHERE l.folder = ?
            ORDER BY o.date DESC, o.number, o.id
            LIMIT ? OFFSET ?
            """.trimIndent(),
            arrayOf(folder.key, safeLimit.toString(), safeOffset.toString())
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(Hit(card = readCard(c), fragments = emptyList()))
                }
            }
        }
        return SearchPage(total = total, hits = hits)
    }

    fun searchPage(
        query: String,
        mode: SearchMode,
        sort: SearchSort,
        folders: Set<String>?,
        years: Set<String>?,
        limit: Int,
        offset: Int = 0
    ): SearchPage {
        val parsedQuery = Search.parse(query, mode)
        if (folders != null && folders.isEmpty()) return SearchPage(0, emptyList())
        if (years != null && years.isEmpty()) return SearchPage(0, emptyList())

        val safeLimit = limit.coerceAtLeast(1)
        val safeOffset = offset.coerceAtLeast(0)
        val db = readableDatabase

        val whereClauses = ArrayList<String>()
        val whereArgs = ArrayList<String>()

        if (years != null) {
            val placeholders = years.joinToString(",") { "?" }
            whereClauses.add("substr(o.date, 1, 4) IN ($placeholders)")
            whereArgs.addAll(years)
        }

        val pushFoldersToSql = folders != null && folders.size <= SQL_IN_LIMIT
        if (pushFoldersToSql && folders != null) {
            val placeholders = folders.joinToString(",") { "?" }
            whereClauses.add(
                "EXISTS (SELECT 1 FROM locations l WHERE l.source = o.id AND l.folder IN ($placeholders))"
            )
            whereArgs.addAll(folders)
        }

        val whereSql = if (whereClauses.isEmpty()) "" else "WHERE " + whereClauses.joinToString(" AND ")
        val orderBySql = when (sort) {
            SearchSort.OLDEST -> "o.date='', o.date ASC, o.number, o.id"
            SearchSort.FILENAME -> "o.norm_name ASC, o.date DESC, o.number, o.id"
            SearchSort.NEWEST, SearchSort.MATCHES -> "o.date DESC, o.number, o.id"
        }

        // Fast path when no text query is present and folders were pushed into SQL
        if (parsedQuery === SearchQuery.All && (folders == null || pushFoldersToSql)) {
            val total = db.rawQuery(
                "SELECT COUNT(*) FROM orders o $whereSql",
                whereArgs.toTypedArray()
            ).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
            if (total == 0) return SearchPage(0, emptyList())

            val pageArgs = ArrayList(whereArgs).apply {
                add(safeLimit.toString())
                add(safeOffset.toString())
            }
            val hits = db.rawQuery(
                "$CARD_SELECT $whereSql ORDER BY $orderBySql LIMIT ? OFFSET ?",
                pageArgs.toTypedArray()
            ).use { c ->
                buildList {
                    while (c.moveToNext()) {
                        add(Hit(card = readCard(c), fragments = emptyList()))
                    }
                }
            }
            return SearchPage(total = total, hits = hits)
        }

        val scopedCards = LinkedHashMap<String, OrderCard>()
        db.rawQuery(
            "$CARD_SELECT $whereSql ORDER BY $orderBySql",
            whereArgs.toTypedArray()
        ).use { c ->
            while (c.moveToNext()) {
                val card = readCard(c)
                scopedCards[card.id] = card
            }
        }

        if (folders != null && !pushFoldersToSql && scopedCards.isNotEmpty()) {
            val allowedIds = HashSet<String>()
            db.rawQuery("SELECT source, folder FROM locations", null).use { c ->
                while (c.moveToNext()) {
                    if (c.getString(1) in folders) {
                        allowedIds.add(c.getString(0))
                    }
                }
            }
            scopedCards.keys.retainAll(allowedIds)
        }

        if (scopedCards.isEmpty()) return SearchPage(0, emptyList())

        val matched = evaluate(db, parsedQuery, mode, scopedCards.keys)
        if (matched.isEmpty()) return SearchPage(0, emptyList())

        val orderedIds = scopedCards.keys.filter { it in matched }
        val finalIds = if (sort == SearchSort.MATCHES) {
            val counts = HashMap<String, Int>(orderedIds.size)
            for (id in orderedIds) {
                val frags = matched[id].orEmpty()
                counts[id] = frags.map { it.event ?: it.position }.distinct().size
            }
            orderedIds.sortedByDescending { counts[it] ?: 0 }
        } else {
            orderedIds
        }

        val pageHits = finalIds
            .asSequence()
            .drop(safeOffset)
            .take(safeLimit)
            .map { id ->
                val rawFragments = matched[id].orEmpty()
                val mergedFragments = rawFragments
                    .groupBy { it.position }
                    .values
                    .map { group ->
                        val first = group.first()
                        val mergedMarks = mergeRanges(group.flatMap { it.marks })
                        first.copy(marks = mergedMarks)
                    }
                    .sortedBy { it.position }
                Hit(card = scopedCards.getValue(id), fragments = mergedFragments)
            }
            .toList()

        return SearchPage(total = finalIds.size, hits = pageHits)
    }

    private fun evaluate(
        db: SQLiteDatabase,
        query: SearchQuery,
        mode: SearchMode,
        scope: Set<String>
    ): Map<String, List<Fragment>> {
        if (scope.isEmpty()) return emptyMap()
        return when (query) {
            SearchQuery.All -> scope.associateWith { emptyList() }
            is SearchQuery.Term -> find(db, query, mode, scope)
            is SearchQuery.Except -> {
                val included = evaluate(db, query.include, mode, scope)
                if (included.isEmpty()) return emptyMap()
                val excluded = evaluate(db, query.exclude, mode, included.keys)
                included - excluded.keys
            }
            is SearchQuery.And -> {
                val left = evaluate(db, query.left, mode, scope)
                if (left.isEmpty()) return emptyMap()
                val right = evaluate(db, query.right, mode, left.keys)
                val out = LinkedHashMap<String, List<Fragment>>(right.size)
                for ((id, rightFrags) in right) {
                    out[id] = left.getValue(id) + rightFrags
                }
                out
            }
            is SearchQuery.Or -> {
                val left = evaluate(db, query.left, mode, scope)
                val right = evaluate(db, query.right, mode, scope)
                val allIds = LinkedHashSet<String>(left.size + right.size).apply {
                    addAll(left.keys)
                    addAll(right.keys)
                }
                val out = LinkedHashMap<String, List<Fragment>>(allIds.size)
                for (id in allIds) {
                    out[id] = left[id].orEmpty() + right[id].orEmpty()
                }
                out
            }
        }
    }

    private fun find(
        db: SQLiteDatabase,
        term: SearchQuery.Term,
        mode: SearchMode,
        scope: Set<String>
    ): Map<String, List<Fragment>> {
        if (scope.isEmpty()) return emptyMap()
        val field = term.field
        val folded = Core.fold(term.value)

        if (field == "раздел") {
            if (folded.isEmpty()) return emptyMap()
            val isPureNumber = folded.all { it in '0'..'9' }
            val numberBoundary = if (isPureNumber) {
                Regex("(?:^|\\D)${Regex.escape(folded)}(?:\\D|$)")
            } else {
                null
            }
            return db.rawQuery(
                "SELECT DISTINCT source, section FROM fragments WHERE instr(section, ?) > 0",
                arrayOf(folded)
            ).use { c ->
                val out = LinkedHashMap<String, List<Fragment>>()
                while (c.moveToNext()) {
                    val src = c.getString(0)
                    if (src !in scope) continue
                    val section = c.getString(1)
                    if (numberBoundary == null || numberBoundary.containsMatchIn(section)) {
                        out[src] = emptyList()
                    }
                }
                out
            }
        }

        if (field != null) {
            val (sqlWhere, sqlArgs) = when (field) {
                "издатель" -> "instr(issuer, ?) > 0" to arrayOf(folded)
                "файл" -> "instr(norm_name, ?) > 0" to arrayOf(folded)
                "номер" -> "number = ?" to arrayOf(Search.number(term.value))
                "дата" -> {
                    val range = Search.parseDateFilter(term.value)
                    if (range != null) {
                        "date BETWEEN ? AND ?" to arrayOf(range.first, range.second)
                    } else {
                        val parts = folded.split("..")
                        "date BETWEEN ? AND ?" to arrayOf(parts.first(), parts.last())
                    }
                }
                else -> "instr(issuer, ?) > 0 OR instr(norm_name, ?) > 0 OR instr(date, ?) > 0" to
                    arrayOf(folded, folded, folded)
            }
            return db.rawQuery("SELECT id FROM orders WHERE $sqlWhere", sqlArgs).use { c ->
                collectIds(c, scope)
            }
        }

        if (mode == SearchMode.ORDERS) {
            val normalizedNum = Search.number(term.value)
            val out = LinkedHashMap<String, List<Fragment>>()
            db.rawQuery(
                "SELECT id, issuer, norm_name, date, number, requisites FROM orders",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    if (id !in scope) continue
                    val issuer = c.getString(1)
                    val normName = c.getString(2)
                    val date = c.getString(3)
                    val number = c.getString(4)
                    val requisites = c.getString(5)
                    val matched = issuer.contains(folded) ||
                        normName.contains(folded) ||
                        date.contains(folded) ||
                        (normalizedNum.isNotEmpty() && number == normalizedNum) ||
                        Core.fold(requisites).contains(folded)
                    if (matched) {
                        out[id] = emptyList()
                    }
                }
            }
            return out
        }

        val words = Search.words(term.value)
        if (words.isEmpty()) return emptyMap()

        if (mode == SearchMode.PEOPLE) {
            val peopleFtsExpr = buildPeopleFtsQuery(term, words)
            val fromPeopleIndex = runFtsQuery(
                db = db,
                column = "people",
                matchExpr = peopleFtsExpr,
                peopleOnlyFilter = true,
                scope = scope,
                matcher = { text -> Search.highlightQuery(text, term, SearchMode.PEOPLE) }
            )
            if (fromPeopleIndex.isNotEmpty()) {
                return fromPeopleIndex
            }

            // Graceful fallback to body FTS column (e.g., pre-v1.4 index or non-standard name phrasing)
            val bodyFtsExpr = buildBodyFallbackFtsQuery(term, words)
            return runFtsQuery(
                db = db,
                column = "body",
                matchExpr = bodyFtsExpr,
                peopleOnlyFilter = true,
                scope = scope,
                matcher = { text ->
                    val personMarks = Search.highlightQuery(text, term, SearchMode.PEOPLE)
                    if (personMarks.isNotEmpty()) {
                        personMarks
                    } else if (Search.matchesPerson(text, term.value)) {
                        Search.highlight(text, term)
                    } else {
                        emptyList()
                    }
                }
            )
        }

        val textFtsExpr = if (term.prefix) {
            "${words.single()}*"
        } else {
            "\"${words.joinToString(" ")}\""
        }
        return runFtsQuery(
            db = db,
            column = "body",
            matchExpr = textFtsExpr,
            peopleOnlyFilter = false,
            scope = scope,
            matcher = { text -> Search.highlight(text, term) }
        )
    }

    private fun buildPeopleFtsQuery(term: SearchQuery.Term, words: List<String>): String {
        if (term.prefix) {
            return "${words.single()}*"
        }
        if (term.phrase) {
            return words.joinToString(" ")
        }
        return words.joinToString(" ") { w ->
            if (w.length <= 2) {
                w
            } else {
                val variants = Search.personTerms(w)
                val stem = variants
                    .filter { it.length >= 2 }
                    .minByOrNull { it.length }
                    ?: w.take((w.length - 2).coerceAtLeast(2))
                "$stem*"
            }
        }
    }

    private fun buildBodyFallbackFtsQuery(term: SearchQuery.Term, words: List<String>): String {
        if (term.prefix) {
            return "${words.single()}*"
        }
        if (term.phrase) {
            return "\"${words.joinToString(" ")}\""
        }
        val longest = words.maxBy { it.length }
        return if (longest.length <= 2) {
            longest
        } else {
            "${longest.take((longest.length - 2).coerceAtLeast(2))}*"
        }
    }

    private fun runFtsQuery(
        db: SQLiteDatabase,
        column: String,
        matchExpr: String,
        peopleOnlyFilter: Boolean,
        scope: Set<String>,
        matcher: (String) -> List<IntRange>
    ): Map<String, List<Fragment>> {
        if (matchExpr.isBlank()) return emptyMap()
        val extraWhere = if (peopleOnlyFilter) "AND (f.event IS NOT NULL OR o.search_only = 1)" else ""
        val sql = """
            SELECT f.source, f.position, f.event, f.text
            FROM fragment_search
            JOIN fragments f ON f.id = fragment_search.docid
            JOIN orders o ON o.id = f.source
            WHERE fragment_search.$column MATCH ? $extraWhere
        """.trimIndent()

        return runCatching {
            db.rawQuery(sql, arrayOf(matchExpr)).use { c ->
                val out = LinkedHashMap<String, MutableList<Fragment>>()
                while (c.moveToNext()) {
                    val sourceId = c.getString(0)
                    if (sourceId !in scope) continue
                    val text = c.getString(3)
                    val marks = matcher(text)
                    if (marks.isEmpty()) continue
                    val event = if (c.isNull(2)) null else c.getInt(2)
                    out.getOrPut(sourceId) { ArrayList() }.add(
                        Fragment(
                            position = c.getInt(1),
                            event = event,
                            text = text,
                            marks = marks
                        )
                    )
                }
                out
            }
        }.getOrElse { emptyMap() }
    }

    private fun collectIds(cursor: Cursor, scope: Set<String>): Map<String, List<Fragment>> {
        val out = LinkedHashMap<String, List<Fragment>>()
        while (cursor.moveToNext()) {
            val id = cursor.getString(0)
            if (id in scope) {
                out[id] = emptyList()
            }
        }
        return out
    }

    fun source(id: String): Source? {
        val card = orderById(id) ?: return null
        val paragraphs = readableDatabase.rawQuery(
            "SELECT text FROM fragments WHERE source=? ORDER BY position",
            arrayOf(id)
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(c.getString(0))
                }
            }
        }
        val order = Core.fromParagraphs(paragraphs, manualStructure = card.searchOnly)
        return Source(card = card, order = order)
    }

    fun orderById(id: String): OrderCard? {
        return readableDatabase.rawQuery(
            "$CARD_SELECT WHERE o.id = ?",
            arrayOf(id)
        ).use { c ->
            if (c.moveToFirst()) readCard(c) else null
        }
    }

    @Synchronized
    fun remove(id: String): Boolean {
        val deleted = transaction { db ->
            db.delete("orders", "id=?", arrayOf(id))
        }
        original(id, "docx").delete()
        original(id, "doc").delete()
        return deleted > 0
    }

    fun rebuildIndex(onProgress: ((Int, Int) -> Unit)? = null): Int {
        data class Row(val id: String, val ext: String, val searchOnly: Boolean)

        val rows = readableDatabase.rawQuery(
            "SELECT id, extension, search_only FROM orders ORDER BY id",
            null
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(Row(c.getString(0), c.getString(1), c.getInt(2) == 1))
                }
            }
        }

        val total = rows.size
        onProgress?.invoke(0, total)
        var completed = 0

        for (row in rows) {
            val parsedFromOriginal = parseOriginalFile(row.id, row.ext)
            val order = parsedFromOriginal ?: run {
                val paragraphs = readableDatabase.rawQuery(
                    "SELECT text FROM fragments WHERE source=? ORDER BY position",
                    arrayOf(row.id)
                ).use { c ->
                    buildList {
                        while (c.moveToNext()) {
                            add(c.getString(0))
                        }
                    }
                }
                Core.fromParagraphs(paragraphs, manualStructure = row.searchOnly)
            }

            transaction { db ->
                val date = Search.dateFromHeader(order.requisites)
                val issuer = Core.fold(order.issuer)
                val number = Search.number(order.number)
                val versionGroup =
                    if (number.isNotEmpty() && date.isNotEmpty() && issuer.isNotEmpty()) {
                        "$number|$date|$issuer"
                    } else {
                        row.id
                    }
                val values = ContentValues().apply {
                    put("number", number)
                    put("date", date)
                    put("issuer", issuer)
                    put("requisites", order.requisites)
                    put("search_only", if (order.manualStructure) 1 else 0)
                    put("version_group", versionGroup)
                }
                db.update("orders", values, "id=?", arrayOf(row.id))
                db.delete("fragments", "source=?", arrayOf(row.id))
                putFragments(db, row.id, order)
            }

            completed++
            onProgress?.invoke(completed, total)
        }
        return completed
    }

    private fun parseOriginalFile(id: String, ext: String): Core.Order? {
        val candidates = listOf(
            ext to original(id, ext),
            "docx" to original(id, "docx"),
            "doc" to original(id, "doc")
        ).distinctBy { it.second.absolutePath }

        for ((candidateExt, file) in candidates) {
            if (!file.isFile) continue
            val parsed = runCatching {
                val bytes = file.readBytes()
                if (candidateExt.equals("doc", ignoreCase = true)) {
                    LegacyDoc.read(bytes)
                } else {
                    Core.parse(bytes)
                }
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    fun revisions(key: EventKey): List<Revision> {
        return readableDatabase.rawQuery(
            "SELECT id, body, basis, time FROM revisions WHERE source=? AND anchor=? ORDER BY id DESC",
            arrayOf(key.source, key.position.toString())
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        Revision(
                            id = c.getLong(0),
                            body = c.getString(1),
                            basis = c.getString(2),
                            time = c.getLong(3)
                        )
                    )
                }
            }
        }
    }

    fun latestRevision(key: EventKey): Revision? {
        return readableDatabase.rawQuery(
            "SELECT id, body, basis, time FROM revisions WHERE source=? AND anchor=? ORDER BY id DESC LIMIT 1",
            arrayOf(key.source, key.position.toString())
        ).use { c ->
            if (c.moveToFirst()) {
                Revision(
                    id = c.getLong(0),
                    body = c.getString(1),
                    basis = c.getString(2),
                    time = c.getLong(3)
                )
            } else {
                null
            }
        }
    }

    fun saveRevision(key: EventKey, baseId: Long?, body: String, basis: String): Revision? {
        return transaction { db ->
            saveRevisionInTx(db, key, baseId, body, basis)
        }
    }

    internal fun saveRevisionInTx(
        db: SQLiteDatabase,
        key: EventKey,
        baseId: Long?,
        body: String,
        basis: String
    ): Revision? {
        val latest = db.rawQuery(
            "SELECT id, body, basis, time FROM revisions WHERE source=? AND anchor=? ORDER BY id DESC LIMIT 1",
            arrayOf(key.source, key.position.toString())
        ).use { c ->
            if (c.moveToFirst()) {
                Revision(
                    id = c.getLong(0),
                    body = c.getString(1),
                    basis = c.getString(2),
                    time = c.getLong(3)
                )
            } else {
                null
            }
        }

        if (baseId != null && (latest?.id ?: 0L) != baseId) {
            return null
        }

        require(body.isNotBlank() && body.length <= 60_000 && basis.length <= 15_000) {
            "Проверьте длину полей"
        }

        if (latest != null && latest.body == body && latest.basis == basis) {
            return latest
        }

        val now = System.currentTimeMillis()
        val id = db.insertOrThrow(
            "revisions",
            null,
            ContentValues().apply {
                put("source", key.source)
                put("anchor", key.position)
                put("body", body)
                put("basis", basis)
                put("time", now)
            }
        )
        return Revision(id = id, body = body, basis = basis, time = now)
    }

    fun deleteRevisions(key: EventKey) {
        writableDatabase.delete(
            "revisions",
            "source=? AND anchor=?",
            arrayOf(key.source, key.position.toString())
        )
    }

    fun manualDraft(key: EventKey): List<Int> {
        return readableDatabase.rawQuery(
            "SELECT selection FROM manual_drafts WHERE source=? AND anchor=?",
            arrayOf(key.source, key.position.toString())
        ).use { c ->
            if (c.moveToFirst()) readSelection(c.getString(0)) else emptyList()
        }
    }

    fun saveManualDraft(key: EventKey, paragraphs: List<Int>) {
        require(key.position >= -1 && paragraphs.all { it >= 0 }) {
            "Некорректный выбор абзацев"
        }
        val db = writableDatabase
        if (paragraphs.isEmpty()) {
            deleteManualDraft(key)
            return
        }
        val sorted = paragraphs.distinct().sorted()
        db.execSQL(
            "INSERT OR REPLACE INTO manual_drafts(source, anchor, selection, time) VALUES(?, ?, ?, ?)",
            arrayOf<Any>(
                key.source,
                key.position,
                JSONArray(sorted).toString(),
                System.currentTimeMillis()
            )
        )
    }

    fun deleteManualDraft(key: EventKey) {
        writableDatabase.delete(
            "manual_drafts",
            "source=? AND anchor=?",
            arrayOf(key.source, key.position.toString())
        )
    }

    fun editedDraft(key: EventKey): DraftForm? {
        return readableDatabase.rawQuery(
            "SELECT form FROM edited_drafts WHERE source=? AND anchor=?",
            arrayOf(key.source, key.position.toString())
        ).use { c ->
            if (c.moveToFirst()) DraftForm.fromJson(c.getString(0)) else null
        }
    }

    fun saveEditedDraft(key: EventKey, form: DraftForm) {
        require(form.body.isNotBlank()) { "Введите текст выписки" }
        writableDatabase.execSQL(
            "INSERT OR REPLACE INTO edited_drafts(source, anchor, form, time) VALUES(?, ?, ?, ?)",
            arrayOf<Any>(key.source, key.position, form.json(), System.currentTimeMillis())
        )
    }

    fun deleteEditedDraft(key: EventKey) {
        writableDatabase.delete(
            "edited_drafts",
            "source=? AND anchor=?",
            arrayOf(key.source, key.position.toString())
        )
    }

    fun draftList(): DraftList {
        val db = readableDatabase

        val edited = db.rawQuery(
            """
            SELECT $CARD_COLUMNS, d.anchor, d.form, d.time
            FROM edited_drafts d
            JOIN orders o ON o.id = d.source
            $VERSION_COUNT_JOIN
            ORDER BY d.time DESC, d.source, d.anchor
            """.trimIndent(),
            null
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val card = readCard(c)
                    val anchor = c.getInt(6)
                    val form = DraftForm.fromJson(c.getString(7))
                    val updatedAt = c.getLong(8)
                    val snippet = makePreview(form?.body.orEmpty())
                    add(
                        SavedEditedDraft(
                            order = card,
                            key = EventKey(card.id, anchor),
                            updatedAt = updatedAt,
                            preview = snippet
                        )
                    )
                }
            }
        }

        val manualRows = db.rawQuery(
            """
            SELECT $CARD_COLUMNS, m.anchor, m.selection, m.time
            FROM manual_drafts m
            JOIN orders o ON o.id = m.source
            $VERSION_COUNT_JOIN
            ORDER BY m.time DESC, m.source, m.anchor
            """.trimIndent(),
            null
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val card = readCard(c)
                    val anchor = c.getInt(6)
                    val paragraphs = readSelection(c.getString(7))
                    val updatedAt = c.getLong(8)
                    add(SavedManualDraft(card, EventKey(card.id, anchor), paragraphs, updatedAt, ""))
                }
            }
        }

        val manual = if (manualRows.isEmpty()) {
            emptyList()
        } else {
            val previewTexts = HashMap<Pair<String, Int>, String>()
            val sourceIds = manualRows.map { it.key.source }.distinct()
            val neededPositions = manualRows
                .flatMap { draft -> draft.paragraphs.take(2).map { draft.key.source to it } }
                .toSet()

            for (chunk in sourceIds.chunked(SQL_IN_LIMIT)) {
                val placeholders = chunk.joinToString(",") { "?" }
                db.rawQuery(
                    "SELECT source, position, text FROM fragments WHERE source IN ($placeholders)",
                    chunk.toTypedArray()
                ).use { c ->
                    while (c.moveToNext()) {
                        val pair = c.getString(0) to c.getInt(1)
                        if (pair in neededPositions) {
                            previewTexts[pair] = c.getString(2)
                        }
                    }
                }
            }

            manualRows.map { draft ->
                val rawPreview = draft.paragraphs
                    .take(2)
                    .mapNotNull { pos -> previewTexts[draft.key.source to pos]?.trim()?.takeIf { it.isNotEmpty() } }
                    .joinToString(" ")
                draft.copy(preview = makePreview(rawPreview))
            }
        }

        val structured = db.rawQuery(
            """
            SELECT $CARD_COLUMNS, r.anchor, r.body, r.time
            FROM revisions r
            JOIN (
                SELECT source, anchor, MAX(id) AS max_id
                FROM revisions
                GROUP BY source, anchor
            ) latest ON latest.max_id = r.id
            JOIN orders o ON o.id = r.source
            $VERSION_COUNT_JOIN
            ORDER BY r.time DESC, r.id DESC
            """.trimIndent(),
            null
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val card = readCard(c)
                    val anchor = c.getInt(6)
                    val body = c.getString(7)
                    val updatedAt = c.getLong(8)
                    add(
                        SavedStructuredDraft(
                            order = card,
                            key = EventKey(card.id, anchor),
                            updatedAt = updatedAt,
                            preview = makePreview(body)
                        )
                    )
                }
            }
        }

        return DraftList(edited = edited, manual = manual, structured = structured)
    }

    fun suggestions(profile: String): Set<String> {
        return readableDatabase.rawQuery(
            "SELECT type FROM suggestions WHERE profile=?",
            arrayOf(profile)
        ).use { c ->
            buildSet {
                while (c.moveToNext()) {
                    add(c.getString(0))
                }
            }
        }
    }

    fun toggleSuggestion(profile: String, type: String, enabled: Boolean) {
        if (enabled) {
            writableDatabase.execSQL(
                "INSERT OR IGNORE INTO suggestions(profile, type) VALUES(?, ?)",
                arrayOf(profile, type)
            )
        } else {
            writableDatabase.delete(
                "suggestions",
                "profile=? AND type=?",
                arrayOf(profile, type)
            )
        }
    }

    fun scopeTree(folders: List<FolderPath>): ScopeNode {
        val root = ScopeNode(key = "root", label = "Приказы", path = null)
        for (folder in folders) {
            var current = root
            folder.parts.forEachIndexed { index, part ->
                val child = current.children.getOrPut(part.key) {
                    ScopeNode(
                        key = part.key,
                        label = part.label,
                        path = FolderPath(folder.parts.take(index + 1))
                    )
                }
                current = child
            }
        }
        return root
    }

    fun pruneOldJobs(keepLatest: Int = 5) {
        val keep = keepLatest.coerceAtLeast(1)
        writableDatabase.execSQL(
            """
            DELETE FROM import_jobs
            WHERE status NOT IN ('inventory', 'running')
              AND id NOT IN (
                  SELECT id FROM import_jobs
                  WHERE status NOT IN ('inventory', 'running')
                  ORDER BY id DESC
                  LIMIT ?
              )
            """.trimIndent(),
            arrayOf<Any>(keep)
        )
    }

    private fun foldersInDb(db: SQLiteDatabase): List<FolderPath> {
        return db.rawQuery("SELECT path FROM archive_folders ORDER BY path", null).use { c ->
            buildList {
                while (c.moveToNext()) {
                    FolderPath.fromJson(c.getString(0))?.let(::add)
                }
            }
        }
    }

    private fun validateFolderLabel(raw: String): String {
        val trimmed = raw.trim()
        require(
            trimmed.length in 1..100 &&
                trimmed != "." &&
                trimmed != ".." &&
                trimmed.none { it == '/' || it == '\\' || it.isISOControl() }
        ) {
            "Введите название папки без косых черт"
        }
        return trimmed
    }

    private fun readCard(c: Cursor): OrderCard = OrderCard(
        id = c.getString(0),
        name = c.getString(1),
        requisites = c.getString(2),
        date = c.getString(3),
        searchOnly = c.getInt(4) == 1,
        versionCount = c.getInt(5).coerceAtLeast(1)
    )

    private fun readSelection(raw: String): List<Int> = runCatching {
        val array = JSONArray(raw)
        List(array.length()) { array.getInt(it) }
    }.getOrElse { emptyList() }

    private fun makePreview(text: String, maxChars: Int = 140): String {
        val normalized = text
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(2)
            .joinToString(" ")
            .replace(MULTI_SPACE, " ")
            .trim()
        if (normalized.length <= maxChars) return normalized
        return normalized.take(maxChars - 1).trimEnd() + "…"
    }

    private fun mergeRanges(ranges: List<IntRange>): List<IntRange> {
        if (ranges.size <= 1) return ranges
        val sorted = ranges.sortedWith(compareBy<IntRange> { it.first }.thenBy { it.last })
        val merged = ArrayList<IntRange>(sorted.size)
        for (range in sorted) {
            val prev = merged.lastOrNull()
            if (prev == null || range.first > prev.last) {
                merged.add(range)
            } else {
                merged[merged.lastIndex] = prev.first..maxOf(prev.last, range.last)
            }
        }
        return merged
    }

    companion object {
        private const val DB_VERSION = 4
        private const val SQL_IN_LIMIT = 450

        private val SECTION_HEADER = Regex("^§\\s*\\d+.*")
        private val MULTI_SPACE = Regex("\\s+")

        private const val CARD_COLUMNS =
            "o.id, o.name, o.requisites, o.date, o.search_only, COALESCE(vc.cnt, 1)"

        private const val VERSION_COUNT_JOIN =
            "LEFT JOIN (SELECT version_group, COUNT(*) AS cnt FROM orders GROUP BY version_group) vc ON vc.version_group = o.version_group"

        private const val CARD_SELECT =
            "SELECT $CARD_COLUMNS FROM orders o $VERSION_COUNT_JOIN"
    }
}

internal fun folderLocations(paths: List<FolderPath>): List<FolderPath> {
    return (paths.asSequence().flatMap { path ->
        path.parts.indices.asSequence().map { idx ->
            FolderPath(path.parts.take(idx + 1))
        }
    } + FolderPath.loose)
        .distinctBy { it.key }
        .sortedBy { Core.fold(it.title) }
        .toList()
}
