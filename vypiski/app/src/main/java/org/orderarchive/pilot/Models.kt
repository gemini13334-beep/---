package org.orderarchive.pilot

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ArchiveTab(val label: String) {
    ARCHIVE("Архив"),
    FOLDERS("Папки"),
    DRAFTS("Мои выписки")
}

enum class SearchMode(val label: String) {
    PEOPLE("Люди"),
    ORDERS("Приказы"),
    TEXT("Весь текст")
}

enum class SearchSort(val label: String) {
    NEWEST("Сначала новые"),
    OLDEST("Сначала старые"),
    FILENAME("По имени файла"),
    MATCHES("По числу совпадений")
}

enum class DraftKind(val label: String) {
    EDITED("Редактор"),
    MANUAL("Вручную"),
    STRUCTURED("По пункту")
}

enum class BatchFormat(val label: String) {
    BOTH("DOCX + PDF"),
    DOCX_ONLY("Только DOCX"),
    PDF_ONLY("Только PDF")
}

enum class ImportStatusFilter(val label: String) {
    ALL("Все"),
    ERROR("Ошибки"),
    SKIPPED("Пропущено"),
    ADDED("Добавлено")
}

data class FolderPart(
    val key: String,
    val label: String
)

data class FolderPath(
    val parts: List<FolderPart>
) {
    val key: String get() = parts.last().key
    val name: String get() = parts.last().label
    val title: String get() = parts.joinToString(" / ") { it.label }
    val parent: FolderPath? get() = if (parts.size > 1) FolderPath(parts.dropLast(1)) else null

    fun isIn(folder: FolderPath): Boolean {
        if (folder.parts.size > parts.size) return false
        return folder.parts.indices.all { parts[it].key == folder.parts[it].key }
    }

    fun json(): String {
        val array = JSONArray()
        for (part in parts) {
            array.put(JSONObject().put("key", part.key).put("label", part.label))
        }
        return array.toString()
    }

    companion object {
        val loose: FolderPath = FolderPath(listOf(FolderPart("loose", "Вне папок")))

        fun fromJson(raw: String): FolderPath? {
            return runCatching {
                val array = JSONArray(raw)
                val list = buildList {
                    for (i in 0 until array.length()) {
                        val obj = array.getJSONObject(i)
                        val key = obj.optString("key").trim()
                        val label = obj.optString("label").trim()
                        if (key.isNotEmpty() && label.isNotEmpty()) {
                            add(FolderPart(key, label))
                        }
                    }
                }
                list.takeIf { it.isNotEmpty() }?.let(::FolderPath)
            }.getOrNull()
        }
    }
}

data class ScopeNode(
    val key: String,
    val label: String,
    val path: FolderPath?
) {
    val children: LinkedHashMap<String, ScopeNode> = LinkedHashMap()
}

data class OrderCard(
    val id: String,
    val name: String,
    val requisites: String,
    val date: String,
    val searchOnly: Boolean,
    val versionCount: Int = 1
) {
    val displayTitle: String get() = requisites.ifBlank { name }
}

data class Source(
    val card: OrderCard,
    val order: Core.Order
)

data class EventKey(
    val source: String,
    val position: Int
) {
    override fun toString(): String = "$source:${Core.PARSER_VERSION}:$position"

    companion object {
        fun read(value: String): EventKey {
            val parts = value.split(':')
            require(parts.size == 3) { "Некорректный ключ события" }
            require(parts[1].toInt() == Core.PARSER_VERSION) { "Якорь требует повторной сверки" }
            return EventKey(parts[0], parts[2].toInt())
        }

        fun readOrNull(value: String): EventKey? = runCatching { read(value) }.getOrNull()
    }
}

data class Fragment(
    val position: Int,
    val event: Int?,
    val text: String,
    val marks: List<IntRange> = emptyList()
)

data class Hit(
    val card: OrderCard,
    val fragments: List<Fragment>
)

data class SearchPage(
    val total: Int,
    val hits: List<Hit>
)

data class RecentSearch(
    val mode: SearchMode,
    val query: String
)

data class Revision(
    val id: Long,
    val body: String,
    val basis: String,
    val time: Long
)

data class ConfirmedEvent(
    val key: EventKey,
    val source: Source,
    val entry: Core.Entry
)

data class VerifierProfile(
    val position: String = "",
    val rank: String = "",
    val name: String = ""
) {
    val isConfigured: Boolean
        get() = position.isNotBlank() || rank.isNotBlank() || name.isNotBlank()

    fun json(): JSONObject = JSONObject()
        .put("position", position)
        .put("rank", rank)
        .put("name", name)

    companion object {
        fun fromJson(obj: JSONObject?): VerifierProfile {
            if (obj == null) return VerifierProfile()
            return VerifierProfile(
                position = obj.optString("position", ""),
                rank = obj.optString("rank", ""),
                name = obj.optString("name", "")
            )
        }
    }
}

data class DraftForm(
    val header: String,
    val section: String,
    val body: String,
    val basis: String,
    val signers: String,
    val verifierPosition: String = "",
    val verifierRank: String = "",
    val verifierName: String = ""
) {
    fun withDefaultVerifier(profile: VerifierProfile): DraftForm {
        if (!profile.isConfigured) return this
        return copy(
            verifierPosition = verifierPosition.ifBlank { profile.position },
            verifierRank = verifierRank.ifBlank { profile.rank },
            verifierName = verifierName.ifBlank { profile.name }
        )
    }

    fun toCoreDraft(): Core.Draft {
        val headerLines = header.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val signerBlocks = signers
            .split(Regex("\\r?\\n\\s*\\r?\\n"))
            .map { block -> block.lines().map { it.trim() }.filter { it.isNotEmpty() } }
            .filter { it.isNotEmpty() }
        val verifier = listOf(
            verifierPosition.trim(),
            verifierRank.trim(),
            verifierName.trim()
        )
        return Core.Draft(
            header = headerLines,
            section = section.trim(),
            body = body.trim(),
            basis = basis.trim(),
            signers = signerBlocks,
            verifier = verifier
        )
    }

    fun json(): String = JSONObject()
        .put("header", header)
        .put("section", section)
        .put("body", body)
        .put("basis", basis)
        .put("signers", signers)
        .put("verifierPosition", verifierPosition)
        .put("verifierRank", verifierRank)
        .put("verifierName", verifierName)
        .toString()

    companion object {
        fun fromCoreDraft(draft: Core.Draft): DraftForm = DraftForm(
            header = draft.header.joinToString("\n"),
            section = draft.section,
            body = draft.body,
            basis = draft.basis,
            signers = draft.signers.joinToString("\n\n") { it.joinToString("\n") },
            verifierPosition = draft.verifier.getOrElse(0) { "" },
            verifierRank = draft.verifier.getOrElse(1) { "" },
            verifierName = draft.verifier.getOrElse(2) { "" }
        )

        fun fromJson(raw: String): DraftForm? = runCatching {
            val obj = JSONObject(raw)
            DraftForm(
                header = obj.optString("header", ""),
                section = obj.optString("section", ""),
                body = obj.optString("body", ""),
                basis = obj.optString("basis", ""),
                signers = obj.optString("signers", ""),
                verifierPosition = obj.optString("verifierPosition", ""),
                verifierRank = obj.optString("verifierRank", ""),
                verifierName = obj.optString("verifierName", "")
            )
        }.getOrNull()
    }
}

data class AutomaticDraft(
    val key: EventKey,
    val form: DraftForm,
    val saved: Boolean,
    val options: List<Int> = emptyList(),
    val notice: String? = null
)

data class AutomaticEdit(
    val request: String,
    val fromSelection: Boolean,
    val source: Source,
    val draft: AutomaticDraft
)

data class ManualEdit(
    val key: EventKey,
    val source: Source,
    val selection: List<Int>
)

data class SavedEditedDraft(
    val order: OrderCard,
    val key: EventKey,
    val updatedAt: Long = 0L,
    val preview: String = ""
)

data class SavedManualDraft(
    val order: OrderCard,
    val key: EventKey,
    val paragraphs: List<Int>,
    val updatedAt: Long = 0L,
    val preview: String = ""
)

data class SavedStructuredDraft(
    val order: OrderCard,
    val key: EventKey,
    val updatedAt: Long = 0L,
    val preview: String = ""
)

data class DraftList(
    val edited: List<SavedEditedDraft> = emptyList(),
    val manual: List<SavedManualDraft> = emptyList(),
    val structured: List<SavedStructuredDraft> = emptyList()
) {
    val isEmpty: Boolean get() = edited.isEmpty() && manual.isEmpty() && structured.isEmpty()
    val totalCount: Int get() = edited.size + manual.size + structured.size
}

data class ImportProgress(
    val jobId: Long = 0L,
    val status: String = "idle",
    val discovered: Int = 0,
    val total: Int = 0,
    val added: Int = 0,
    val skipped: Int = 0,
    val errors: Int = 0,
    val currentFile: String = "",
    val message: String = "",
    val remainingSeconds: Long? = null,
    val finishedAt: Long? = null
) {
    val done: Int get() = added + skipped + errors
    val active: Boolean get() = status == "inventory" || status == "running"
    val percent: Int get() = if (total <= 0) 0 else ((done * 100L) / total).toInt().coerceIn(0, 100)

    fun eta(): String? {
        val rem = remainingSeconds ?: return null
        if (rem < 0L) return null
        val mins = rem / 60L
        val secs = rem % 60L
        val duration = if (mins > 0) "$mins мин $secs сек" else "$secs сек"
        val endTime = SimpleDateFormat("HH:mm", Locale.getDefault())
            .format(Date(System.currentTimeMillis() + rem * 1000L))
        return "Осталось ≈ $duration · окончание около $endTime"
    }

    fun finishedTime(): String? {
        val ts = finishedAt ?: return null
        return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts))
    }
}

data class ImportResult(
    val id: Long,
    val uri: String,
    val title: String,
    val folder: String,
    val status: String,
    val message: String
)

data class ExportInfo(
    val id: String,
    val mime: String,
    val name: String
)

data class BatchItem(
    val event: ConfirmedEvent,
    val confirmed: Boolean
)

data class BatchResult(
    val written: Int,
    val failed: Set<EventKey>,
    val review: Set<EventKey>
)

sealed interface SearchQuery {
    data object All : SearchQuery
    data class Term(
        val value: String,
        val field: String? = null,
        val phrase: Boolean = false,
        val prefix: Boolean = false
    ) : SearchQuery
    data class And(val left: SearchQuery, val right: SearchQuery) : SearchQuery
    data class Or(val left: SearchQuery, val right: SearchQuery) : SearchQuery
    data class Except(val include: SearchQuery, val exclude: SearchQuery) : SearchQuery
}
