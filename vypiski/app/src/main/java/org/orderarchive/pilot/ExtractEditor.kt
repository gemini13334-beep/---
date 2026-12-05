package org.orderarchive.pilot

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val DOCX_MIME =
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
private const val PDF_MIME = "application/pdf"
private const val A4_ASPECT_RATIO = 595f / 842f
private const val STRUCTURED_BODY_LIMIT = 60_000
private const val STRUCTURED_BASIS_LIMIT = 15_000

fun structuredIssue(event: ConfirmedEvent): String? {
    if (event.source.card.searchOnly) {
        return "Структура источника требует ручной проверки"
    }
    if (event.entry.issue.isNotBlank()) {
        return event.entry.issue
    }
    val preview = event.entry.preview()
    if (Search.personRanges(preview).size != 1) {
        return "В пункте не удалось выделить ровно одно лицо"
    }
    if (event.entry.basis.isBlank()) {
        return "Нет привязки к основанию"
    }
    return null
}

fun suggestionProfile(order: Core.Order): String {
    val folded = Core.fold("${order.issuer}|${order.type}")
    val digest = MessageDigest.getInstance("SHA-256").digest(folded.toByteArray(Charsets.UTF_8))
    val hex = buildString(digest.size * 2) {
        for (byte in digest) {
            append(Character.forDigit((byte.toInt() ushr 4) and 0xF, 16))
            append(Character.forDigit(byte.toInt() and 0xF, 16))
        }
    }
    return "docx-v1|$hex"
}

private enum class DiffOp { EQUAL, REMOVED, ADDED }

private data class DiffChunk(val op: DiffOp, val text: String)

private val DIFF_TOKEN_REGEX = Regex("\\S+|\\s+")

internal fun buildDiffAnnotatedString(
    oldText: String,
    newText: String,
    isDark: Boolean
): AnnotatedString {
    if (oldText == newText) return AnnotatedString(newText)

    val removedStyle = SpanStyle(
        background = if (isDark) Color(0x44EF5350) else Color(0x33D32F2F),
        color = if (isDark) Color(0xFFFF8A80) else Color(0xFFB71C1C),
        textDecoration = TextDecoration.LineThrough
    )
    val addedStyle = SpanStyle(
        background = if (isDark) Color(0x4426A69A) else Color(0x3300897B),
        color = if (isDark) Color(0xFF80CBC4) else Color(0xFF00695C),
        fontWeight = FontWeight.SemiBold
    )

    val wordOld = DIFF_TOKEN_REGEX.findAll(oldText).map { it.value }.toList()
    val wordNew = DIFF_TOKEN_REGEX.findAll(newText).map { it.value }.toList()

    val chunks = computeTokenDiff(wordOld, wordNew)
    return buildAnnotatedString {
        for (chunk in chunks) {
            when (chunk.op) {
                DiffOp.EQUAL -> append(chunk.text)
                DiffOp.REMOVED -> {
                    val start = length
                    append(chunk.text)
                    addStyle(removedStyle, start, length)
                }
                DiffOp.ADDED -> {
                    val start = length
                    append(chunk.text)
                    addStyle(addedStyle, start, length)
                }
            }
        }
    }
}

private fun computeTokenDiff(oldTokens: List<String>, newTokens: List<String>): List<DiffChunk> {
    var prefix = 0
    val minSize = minOf(oldTokens.size, newTokens.size)
    while (prefix < minSize && oldTokens[prefix] == newTokens[prefix]) {
        prefix++
    }
    var suffix = 0
    while (suffix < (minSize - prefix) &&
        oldTokens[oldTokens.lastIndex - suffix] == newTokens[newTokens.lastIndex - suffix]
    ) {
        suffix++
    }

    val midOld = oldTokens.subList(prefix, oldTokens.size - suffix)
    val midNew = newTokens.subList(prefix, newTokens.size - suffix)

    val result = ArrayList<DiffChunk>()
    if (prefix > 0) {
        result.add(DiffChunk(DiffOp.EQUAL, oldTokens.subList(0, prefix).joinToString("")))
    }

    if (midOld.isEmpty() && midNew.isEmpty()) {
        // Nothing changed in middle
    } else if (midOld.isEmpty()) {
        result.add(DiffChunk(DiffOp.ADDED, midNew.joinToString("")))
    } else if (midNew.isEmpty()) {
        result.add(DiffChunk(DiffOp.REMOVED, midOld.joinToString("")))
    } else if (midOld.size.toLong() * midNew.size.toLong() > 250_000L) {
        // Fallback to line-level diff for very large documents to stay instant
        val lineOld = midOld.joinToString("").split('\n')
        val lineNew = midNew.joinToString("").split('\n')
        if (lineOld.size.toLong() * lineNew.size.toLong() <= 250_000L) {
            result.addAll(runLcsDiff(lineOld, lineNew, separator = "\n"))
        } else {
            result.add(DiffChunk(DiffOp.REMOVED, midOld.joinToString("")))
            result.add(DiffChunk(DiffOp.ADDED, midNew.joinToString("")))
        }
    } else {
        result.addAll(runLcsDiff(midOld, midNew, separator = ""))
    }

    if (suffix > 0) {
        result.add(
            DiffChunk(
                DiffOp.EQUAL,
                oldTokens.subList(oldTokens.size - suffix, oldTokens.size).joinToString("")
            )
        )
    }

    return mergeAdjacentChunks(result)
}

private fun runLcsDiff(
    a: List<String>,
    b: List<String>,
    separator: String
): List<DiffChunk> {
    val n = a.size
    val m = b.size
    val dp = Array(n + 1) { IntArray(m + 1) }
    for (i in n - 1 downTo 0) {
        val row = dp[i]
        val nextRow = dp[i + 1]
        val ai = a[i]
        for (j in m - 1 downTo 0) {
            row[j] = if (ai == b[j]) {
                nextRow[j + 1] + 1
            } else {
                maxOf(nextRow[j], row[j + 1])
            }
        }
    }

    val chunks = ArrayList<DiffChunk>()
    var i = 0
    var j = 0
    while (i < n || j < m) {
        when {
            i < n && j < m && a[i] == b[j] -> {
                val token = if (separator.isNotEmpty() && i < n - 1) a[i] + separator else a[i]
                chunks.add(DiffChunk(DiffOp.EQUAL, token))
                i++
                j++
            }
            i < n && (j == m || dp[i + 1][j] >= dp[i][j + 1]) -> {
                val token = if (separator.isNotEmpty() && i < n - 1) a[i] + separator else a[i]
                chunks.add(DiffChunk(DiffOp.REMOVED, token))
                i++
            }
            else -> {
                val token = if (separator.isNotEmpty() && j < m - 1) b[j] + separator else b[j]
                chunks.add(DiffChunk(DiffOp.ADDED, token))
                j++
            }
        }
    }
    return chunks
}

private fun mergeAdjacentChunks(chunks: List<DiffChunk>): List<DiffChunk> {
    if (chunks.isEmpty()) return emptyList()
    val merged = ArrayList<DiffChunk>(chunks.size)
    var currentOp = chunks[0].op
    val buffer = StringBuilder(chunks[0].text)
    for (idx in 1 until chunks.size) {
        val chunk = chunks[idx]
        if (chunk.op == currentOp) {
            buffer.append(chunk.text)
        } else {
            merged.add(DiffChunk(currentOp, buffer.toString()))
            currentOp = chunk.op
            buffer.setLength(0)
            buffer.append(chunk.text)
        }
    }
    merged.add(DiffChunk(currentOp, buffer.toString()))
    return merged
}

@Composable
private fun CheckLine(
    text: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = onCheckedChange
            )
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
            },
            modifier = Modifier.weight(1f)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExtractEditorDialog(
    event: ConfirmedEvent,
    runtime: ArchiveRuntime,
    confirmed: Boolean,
    inBatch: Boolean,
    onToggleConfirmed: (Boolean) -> Unit,
    onToggleBatch: (Boolean) -> Unit,
    onOpenManual: () -> Unit,
    onPreview: (Core.Draft, String, Boolean) -> Unit,
    onSaved: () -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val key = event.key
    val stateKey = key.toString()
    val originalBody = remember(stateKey) { event.entry.preview() }
    val originalBasis = remember(stateKey) { event.entry.basis }
    val profile = remember(stateKey) { suggestionProfile(event.source.order) }
    val issue = remember(stateKey) { structuredIssue(event) }

    var revisions by remember(stateKey) { mutableStateOf<List<Revision>?>(null) }
    var hints by remember(stateKey) { mutableStateOf<Set<String>>(emptySet()) }
    var baseId by rememberSaveable(stateKey) { mutableLongStateOf(-1L) }
    var body by rememberSaveable(stateKey) { mutableStateOf(originalBody) }
    var basis by rememberSaveable(stateKey) { mutableStateOf(originalBasis) }
    var identityChecked by rememberSaveable(stateKey) { mutableStateOf(confirmed) }
    var occurrenceChecked by rememberSaveable(stateKey) { mutableStateOf(confirmed) }

    var showSourceDialog by rememberSaveable(stateKey) { mutableStateOf(false) }
    var showCompareDialog by rememberSaveable(stateKey) { mutableStateOf(false) }
    var showHistoryDialog by rememberSaveable(stateKey) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }

    LaunchedEffect(key) {
        val loaded = withContext(Dispatchers.IO) {
            val revs = runCatching { runtime.store.revisions(key) }.getOrDefault(emptyList())
            val profHints = runCatching { runtime.store.suggestions(profile) }.getOrDefault(emptySet())
            revs to profHints
        }
        revisions = loaded.first
        hints = loaded.second
        val latest = loaded.first.firstOrNull()
        if (latest != null && baseId < 0L) {
            baseId = latest.id
            body = latest.body
            basis = latest.basis
            if (latest.body != originalBody || latest.basis != originalBasis) {
                identityChecked = false
                occurrenceChecked = false
                onToggleConfirmed(false)
            }
        } else if (baseId < 0L) {
            baseId = 0L
        }
    }

    val changedFromSource = body != originalBody || basis != originalBasis
    val fullyConfirmed = identityChecked && occurrenceChecked
    val structuredReady = issue == null && !changedFromSource

    fun updateFields(newBody: String, newBasis: String) {
        body = newBody
        basis = newBasis
        identityChecked = false
        occurrenceChecked = false
        onToggleConfirmed(false)
        statusMessage = null
        statusIsError = false
    }

    fun saveRevision(targetBody: String, targetBasis: String) {
        if (saving || baseId < 0L) return
        saving = true
        statusMessage = null
        statusIsError = false
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val savedRev = runtime.store.saveRevision(key, baseId, targetBody, targetBasis)
                    val allRevs = runtime.store.revisions(key)
                    savedRev to allRevs
                }
            }
            saving = false
            result.onSuccess { (savedRev, updatedRevs) ->
                revisions = updatedRevs
                updatedRevs.firstOrNull()?.let { baseId = it.id }
                if (savedRev != null) {
                    statusMessage = "Версия сохранена"
                    statusIsError = false
                    onSaved()
                } else {
                    statusMessage = "Обнаружена более новая версия. Проверьте текст и сохраните снова."
                    statusIsError = true
                }
            }.onFailure { err ->
                statusMessage = err.message ?: "Не удалось сохранить версию"
                statusIsError = true
            }
        }
    }

    fun toggleHint(type: String, enabled: Boolean) {
        scope.launch {
            val updated = withContext(Dispatchers.IO) {
                runCatching {
                    runtime.store.toggleSuggestion(profile, type, enabled)
                    runtime.store.suggestions(profile)
                }.getOrNull()
            }
            if (updated != null) {
                hints = updated
            }
        }
    }

    FullDialog(
        title = "Выписка · черновик",
        subtitle = buildString {
            append(event.source.card.displayTitle)
            if (event.entry.section.isNotBlank()) {
                append(" · ")
                append(event.entry.section)
            }
        },
        onDismiss = onDismiss,
        actions = {
            TextButton(onClick = { showSourceDialog = true }) {
                Icon(
                    imageVector = Icons.Rounded.Description,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("Приказ")
            }
        }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (issue != null) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = issue,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }

                if (hints.isNotEmpty()) {
                    val labels = hints.map { type ->
                        if (type == "basis") "сверить область основания" else "сверить продолжение пункта"
                    }.joinToString("; ")
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f)
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = "Памятка по приказам этого вида: $labels.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TextButton(onClick = { showSourceDialog = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Сверить место в приказе")
                    }
                    TextButton(onClick = onOpenManual) {
                        Icon(
                            imageVector = Icons.Rounded.SelectAll,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Выбрать абзацы вручную")
                    }
                }

                OutlinedTextField(
                    value = body,
                    onValueChange = { value ->
                        if (value.length <= STRUCTURED_BODY_LIMIT) {
                            updateFields(value, basis)
                        }
                    },
                    label = { Text("Текст выписки") },
                    supportingText = { Text("${body.length} / $STRUCTURED_BODY_LIMIT") },
                    enabled = !saving,
                    minLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = basis,
                    onValueChange = { value ->
                        if (value.length <= STRUCTURED_BASIS_LIMIT) {
                            updateFields(body, value)
                        }
                    },
                    label = { Text("Основание") },
                    enabled = !saving,
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = { showCompareDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CompareArrows,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Сравнить")
                    }

                    OutlinedButton(
                        onClick = { showHistoryDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("История (${revisions?.size ?: 0})")
                    }

                    FilledTonalButton(
                        onClick = { saveRevision(body, basis) },
                        enabled = !saving && baseId >= 0L,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Save,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Сохранить версию")
                    }
                }

                if (changedFromSource) {
                    TextButton(
                        onClick = { updateFields(originalBody, originalBasis) },
                        enabled = !saving
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Restore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Вернуть текст источника в редактор")
                    }
                }

                statusMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (statusIsError) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                    )
                }

                HorizontalDivider()

                Text(
                    text = "Подтверждение перед выпуском",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )

                CheckLine(
                    text = "Подтверждаю лицо и реквизиты в выписке",
                    checked = identityChecked,
                    onCheckedChange = { checked ->
                        identityChecked = checked
                        onToggleConfirmed(checked && occurrenceChecked)
                    }
                )

                CheckLine(
                    text = "Подтверждаю событие, даты и основание",
                    checked = occurrenceChecked,
                    onCheckedChange = { checked ->
                        occurrenceChecked = checked
                        onToggleConfirmed(identityChecked && checked)
                    }
                )

                CheckLine(
                    text = "Добавить в пакет выписок (ZIP)",
                    checked = inBatch,
                    enabled = inBatch || structuredReady,
                    onCheckedChange = onToggleBatch
                )

                HorizontalDivider()

                Text(
                    text = "Памятки для приказов этого вида",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )

                CheckLine(
                    text = "Напоминать: сверить область основания",
                    checked = "basis" in hints,
                    onCheckedChange = { enabled -> toggleHint("basis", enabled) }
                )

                CheckLine(
                    text = "Напоминать: сверить продолжение пункта",
                    checked = "continuation" in hints,
                    onCheckedChange = { enabled -> toggleHint("continuation", enabled) }
                )

                Spacer(Modifier.height(8.dp))
            }

            Surface(
                tonalElevation = 3.dp,
                shadowElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (fullyConfirmed) {
                                    "Подтверждено к выпуску"
                                } else {
                                    "Требуется подтверждение"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = if (fullyConfirmed) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            Text(
                                text = if (changedFromSource) "Текст изменён" else "По исходному пункту",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Button(
                            onClick = {
                                val draft = Core.draftForEvent(
                                    event.source.order,
                                    event.entry,
                                    body,
                                    basis,
                                    runtime.verifierProfile()
                                )
                                val baseName = Core.suggestFileName(
                                    event.source.card,
                                    draft.body,
                                    "docx"
                                ).removeSuffix(".docx").removeSuffix(".DOCX").ifBlank { "Выписка" }
                                val canExport = body.isNotBlank() && fullyConfirmed && revisions != null
                                onPreview(draft, baseName, canExport)
                            },
                            enabled = body.isNotBlank() && !saving
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Visibility,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Предпросмотр А4")
                        }
                    }
                }
            }
        }
    }

    if (showSourceDialog) {
        val anchorFragment = remember(event) {
            Fragment(
                position = event.entry.anchor,
                event = event.entry.anchor,
                text = event.entry.preview()
            )
        }
        FullDialog(
            title = "Исходный приказ",
            subtitle = event.source.card.displayTitle,
            onDismiss = { showSourceDialog = false }
        ) {
            SourcePanel(
                source = event.source,
                fragments = listOf(anchorFragment),
                initialMatchIndex = 0,
                modifier = Modifier.fillMaxSize()
            )
        }
    }

    if (showCompareDialog) {
        VersionCompareDialog(
            originalBody = originalBody,
            originalBasis = originalBasis,
            currentBody = body,
            currentBasis = basis,
            revisions = revisions.orEmpty(),
            onDismiss = { showCompareDialog = false }
        )
    }

    if (showHistoryDialog) {
        RevisionHistoryDialog(
            revisions = revisions.orEmpty(),
            originalBody = originalBody,
            originalBasis = originalBasis,
            saving = saving,
            onRestore = { restoredBody, restoredBasis ->
                updateFields(restoredBody, restoredBasis)
                saveRevision(restoredBody, restoredBasis)
                showHistoryDialog = false
            },
            onDismiss = { showHistoryDialog = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VersionCompareDialog(
    originalBody: String,
    originalBasis: String,
    currentBody: String,
    currentBasis: String,
    revisions: List<Revision>,
    onDismiss: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    var baselineMode by rememberSaveable { mutableIntStateOf(0) }

    val previousRevision = remember(revisions, currentBody, currentBasis) {
        val first = revisions.firstOrNull()
        val index = if (first != null && first.body == currentBody && first.basis == currentBasis) {
            1
        } else {
            0
        }
        revisions.getOrNull(index)
    }

    val baselineBody = if (baselineMode == 1 && previousRevision != null) {
        previousRevision.body
    } else {
        originalBody
    }
    val baselineBasis = if (baselineMode == 1 && previousRevision != null) {
        previousRevision.basis
    } else {
        originalBasis
    }

    val bodyDiff = remember(baselineBody, currentBody, isDark) {
        buildDiffAnnotatedString(baselineBody, currentBody, isDark)
    }
    val basisDiff = remember(baselineBasis, currentBasis, isDark) {
        buildDiffAnnotatedString(baselineBasis, currentBasis, isDark)
    }
    val hasChanges = baselineBody != currentBody || baselineBasis != currentBasis

    FullDialog(
        title = "Сравнение версий",
        subtitle = if (baselineMode == 1 && previousRevision != null) {
            "С версией #${previousRevision.id}"
        } else {
            "С автогенерацией"
        },
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = baselineMode == 0,
                    onClick = { baselineMode = 0 },
                    label = { Text("Автогенерация") }
                )
                FilterChip(
                    selected = baselineMode == 1,
                    onClick = { baselineMode = 1 },
                    enabled = previousRevision != null,
                    label = { Text("Предыдущая") }
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (isDark) Color(0x44EF5350) else Color(0x33D32F2F)
                ) {
                    Text(
                        text = "− удалено",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isDark) Color(0xFFFF8A80) else Color(0xFFB71C1C),
                        textDecoration = TextDecoration.LineThrough,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (isDark) Color(0x4426A69A) else Color(0x3300897B)
                ) {
                    Text(
                        text = "+ добавлено",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDark) Color(0xFF80CBC4) else Color(0xFF00695C),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            if (!hasChanges) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "Изменений относительно выбранной базовой версии нет.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            Text(
                text = "Текст выписки",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            OutlinedCard(
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = bodyDiff,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(12.dp)
                )
            }

            Text(
                text = "Основание",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            OutlinedCard(
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (baselineBasis.isBlank() && currentBasis.isBlank()) {
                        AnnotatedString("—")
                    } else {
                        basisDiff
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RevisionHistoryDialog(
    revisions: List<Revision>,
    originalBody: String,
    originalBasis: String,
    saving: Boolean,
    onRestore: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    FullDialog(
        title = "История выписки",
        subtitle = "Сохранённых версий: ${revisions.size}",
        onDismiss = onDismiss
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(revisions, key = { it.id }) { rev ->
                OutlinedCard(
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val formattedTime = formatTimestamp(rev.time)
                        Text(
                            text = buildString {
                                append("Версия ")
                                append(rev.id)
                                if (formattedTime.isNotBlank()) {
                                    append(" · ")
                                    append(formattedTime)
                                }
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = rev.body,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 6,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (rev.basis.isNotBlank()) {
                            Text(
                                text = rev.basis,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(
                            onClick = { onRestore(rev.body, rev.basis) },
                            enabled = !saving,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Restore,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Восстановить новой версией")
                        }
                    }
                }
            }

            item(key = "autogenerated") {
                OutlinedCard(
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Автогенерация из приказа",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = originalBody,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 6,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (originalBasis.isNotBlank()) {
                            Text(
                                text = originalBasis,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(
                            onClick = { onRestore(originalBody, originalBasis) },
                            enabled = !saving,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Restore,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Восстановить автогенерацию новой версией")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExtractPreviewDialog(
    draft: Core.Draft,
    suggestedBaseName: String,
    canExport: Boolean,
    editable: Boolean,
    runtime: ArchiveRuntime,
    onSaveFile: (ExportInfo) -> Unit,
    onShareFile: (ExportInfo) -> Unit,
    onPrintPdf: (File, String) -> Unit,
    onEdit: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val cleanBaseName = remember(suggestedBaseName) {
        suggestedBaseName
            .removeSuffix(".docx")
            .removeSuffix(".DOCX")
            .removeSuffix(".pdf")
            .removeSuffix(".PDF")
            .ifBlank { "Выписка" }
    }

    val planResult by produceState<Result<Pair<List<Core.LayoutBlock>, PagePlan>>?>(
        initialValue = null,
        key1 = draft
    ) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                val blocks = Core.draftLayout(draft)
                val plan = PagePlan.measure(blocks)
                blocks to plan
            }
        }
    }

    var exporting by remember { mutableStateOf(false) }
    var exportError by remember { mutableStateOf<String?>(null) }
    var shareMenuExpanded by remember { mutableStateOf(false) }
    var currentZoom by remember { mutableFloatStateOf(1f) }
    var resetZoomSignal by remember { mutableIntStateOf(0) }

    fun runExport(
        fileName: String,
        mime: String,
        writer: (java.io.OutputStream) -> Unit,
        onReady: (ExportInfo) -> Unit
    ) {
        if (exporting) return
        exporting = true
        exportError = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    runtime.exports.prepare(fileName, mime, writer)
                }
            }
            exporting = false
            result.onSuccess { info ->
                onReady(info)
            }.onFailure { err ->
                exportError = err.message ?: "Не удалось подготовить файл"
            }
        }
    }

    fun runPrint(plan: PagePlan) {
        if (exporting) return
        exporting = true
        exportError = null
        val pdfName = "$cleanBaseName.pdf"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val info = runtime.exports.prepare(pdfName, PDF_MIME) { output ->
                        plan.writePdf(output)
                    }
                    runtime.exports.shareFile(info) ?: run {
                        val fallback = File(context.cacheDir, "print_${System.currentTimeMillis()}.pdf")
                        FileOutputStream(fallback).use { fos ->
                            plan.writePdf(fos)
                            fos.flush()
                        }
                        fallback
                    }
                }
            }
            exporting = false
            result.onSuccess { file ->
                onPrintPdf(file, pdfName)
            }.onFailure { err ->
                exportError = err.message ?: "Не удалось подготовить файл для печати"
            }
        }
    }

    FullDialog(
        title = "Предпросмотр А4",
        subtitle = cleanBaseName,
        onDismiss = onDismiss,
        actions = {
            if (editable && onEdit != null) {
                TextButton(
                    onClick = onEdit,
                    enabled = !exporting
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Править")
                }
            }
        }
    ) {
        val loaded = planResult
        if (loaded == null) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = "Формируем листы А4…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            return@FullDialog
        }

        val pair = loaded.getOrNull()
        if (pair == null) {
            val errMsg = loaded.exceptionOrNull()?.message ?: "Не удалось построить предпросмотр"
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Ошибка предпросмотра",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = errMsg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }
            return@FullDialog
        }

        val (blocks, plan) = pair
        val pageCount = plan.pageCount.coerceAtLeast(1)
        val pagerState = rememberPagerState(initialPage = 0) { pageCount }

        LaunchedEffect(pagerState.currentPage) {
            currentZoom = 1f
        }

        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Лист ${pagerState.currentPage + 1} из $pageCount · текст ${plan.bodyPt.toInt()} пт",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = "${pagerState.currentPage + 1} / $pageCount",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Text(
                    text = "DOCX — Times New Roman · PDF — системный шрифт с засечками",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!canExport) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "Выпуск доступен после подтверждения текста, лица и события.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }

                exportError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = currentZoom <= 1.05f,
                    modifier = Modifier.fillMaxSize()
                ) { pageIndex ->
                    ZoomablePreviewPage(
                        plan = plan,
                        pageIndex = pageIndex,
                        isCurrentPage = pagerState.currentPage == pageIndex,
                        resetSignal = resetZoomSignal,
                        onZoomChange = { zoom ->
                            if (pagerState.currentPage == pageIndex) {
                                currentZoom = zoom
                            }
                        }
                    )
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = currentZoom > 1.05f,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            currentZoom = 1f
                            resetZoomSignal++
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ZoomOutMap,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("${(currentZoom * 100).toInt()}% · Сбросить")
                    }
                }
            }

            if (pageCount > 1) {
                Surface(
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = {
                                scope.launch {
                                    pagerState.animateScrollToPage(
                                        (pagerState.currentPage - 1).coerceAtLeast(0)
                                    )
                                }
                            },
                            enabled = pagerState.currentPage > 0
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ChevronLeft,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text("Назад")
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (pageCount <= 8) {
                                for (idx in 0 until pageCount) {
                                    val active = idx == pagerState.currentPage
                                    Surface(
                                        shape = CircleShape,
                                        color = if (active) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        },
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable {
                                                scope.launch { pagerState.animateScrollToPage(idx) }
                                            }
                                    ) {
                                        Text(
                                            text = "${idx + 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                            color = if (active) {
                                                MaterialTheme.colorScheme.onPrimary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            } else {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        text = "${pagerState.currentPage + 1} / $pageCount",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        TextButton(
                            onClick = {
                                scope.launch {
                                    pagerState.animateScrollToPage(
                                        (pagerState.currentPage + 1).coerceAtMost(pageCount - 1)
                                    )
                                }
                            },
                            enabled = pagerState.currentPage < pageCount - 1
                        ) {
                            Text("Далее")
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Surface(
                tonalElevation = 3.dp,
                shadowElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider()
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                runExport(
                                    fileName = "$cleanBaseName.docx",
                                    mime = DOCX_MIME,
                                    writer = { output ->
                                        Core.writeDocx(
                                            blocks,
                                            plan.bodyPt.toFloat(),
                                            plan.compact,
                                            plan.breaks,
                                            output
                                        )
                                    },
                                    onReady = onSaveFile
                                )
                            },
                            enabled = canExport && !exporting,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Description,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Сохранить DOCX")
                        }

                        OutlinedButton(
                            onClick = {
                                runExport(
                                    fileName = "$cleanBaseName.pdf",
                                    mime = PDF_MIME,
                                    writer = { output -> plan.writePdf(output) },
                                    onReady = onSaveFile
                                )
                            },
                            enabled = canExport && !exporting,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PictureAsPdf,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Сохранить PDF")
                        }

                        Box {
                            FilledTonalButton(
                                onClick = { shareMenuExpanded = true },
                                enabled = canExport && !exporting,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Поделиться")
                            }

                            DropdownMenu(
                                expanded = shareMenuExpanded,
                                onDismissRequest = { shareMenuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Поделиться DOCX") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Description,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        shareMenuExpanded = false
                                        runExport(
                                            fileName = "$cleanBaseName.docx",
                                            mime = DOCX_MIME,
                                            writer = { output ->
                                                Core.writeDocx(
                                                    blocks,
                                                    plan.bodyPt.toFloat(),
                                                    plan.compact,
                                                    plan.breaks,
                                                    output
                                                )
                                            },
                                            onReady = onShareFile
                                        )
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Поделиться PDF") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.PictureAsPdf,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        shareMenuExpanded = false
                                        runExport(
                                            fileName = "$cleanBaseName.pdf",
                                            mime = PDF_MIME,
                                            writer = { output -> plan.writePdf(output) },
                                            onReady = onShareFile
                                        )
                                    }
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = { runPrint(plan) },
                            enabled = canExport && !exporting,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Print,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Печать")
                        }

                        if (editable && onEdit != null) {
                            TextButton(
                                onClick = onEdit,
                                enabled = !exporting
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Редактировать")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoomablePreviewPage(
    plan: PagePlan,
    pageIndex: Int,
    isCurrentPage: Boolean,
    resetSignal: Int,
    onZoomChange: (Float) -> Unit
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = plan, key2 = pageIndex) {
        value = withContext(Dispatchers.Default) {
            runCatching { plan.preview(pageIndex) }.getOrNull()
        }
    }

    var scale by remember(pageIndex) { mutableFloatStateOf(1f) }
    var offset by remember(pageIndex) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(resetSignal, isCurrentPage) {
        if (!isCurrentPage || resetSignal > 0) {
            scale = 1f
            offset = Offset.Zero
            if (isCurrentPage) onZoomChange(1f)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .padding(12.dp)
            .pointerInput(pageIndex) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.05f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.2f
                            offset = Offset.Zero
                        }
                        onZoomChange(scale)
                    }
                )
            }
            .pointerInput(pageIndex) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()
                        if (pressedCount >= 2 || scale > 1.05f) {
                            val newScale = (scale * zoomChange).coerceIn(1f, 3.5f)
                            val maxX = (size.width * (newScale - 1f)) / 2f
                            val maxY = (size.height * (newScale - 1f)) / 2f
                            scale = newScale
                            offset = if (newScale <= 1.02f) {
                                Offset.Zero
                            } else {
                                Offset(
                                    x = (offset.x + panChange.x).coerceIn(-maxX, maxX),
                                    y = (offset.y + panChange.y).coerceIn(-maxY, maxY)
                                )
                            }
                            onZoomChange(scale)
                            event.changes.forEach { change ->
                                if (change.positionChanged()) change.consume()
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val currentBitmap = bitmap
        if (currentBitmap == null) {
            CircularProgressIndicator()
        } else {
            Image(
                bitmap = currentBitmap.asImageBitmap(),
                contentDescription = "Лист А4 ${pageIndex + 1}",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .widthIn(max = 595.dp)
                    .fillMaxWidth()
                    .aspectRatio(A4_ASPECT_RATIO)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
                    .background(Color.White)
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BatchExportDialog(
    items: List<BatchItem>,
    runtime: ArchiveRuntime,
    onInspect: (ConfirmedEvent) -> Unit,
    onRemove: (EventKey) -> Unit,
    onExportZip: (BatchFormat, List<BatchItem>) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedFormat by rememberSaveable { mutableStateOf(BatchFormat.BOTH) }
    val verifier = remember { runtime.verifierProfile() }
    val readyCount = remember(items) {
        items.count { it.confirmed && structuredIssue(it.event) == null }
    }
    val reviewCount = (items.size - readyCount).coerceAtLeast(0)

    FullDialog(
        title = "Пакет выписок",
        subtitle = "Всего ${items.size} · готово $readyCount",
        onDismiss = onDismiss
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Готово $readyCount · проверить $reviewCount",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (verifier.isConfigured) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        }
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (verifier.isConfigured) {
                                Icons.Rounded.CheckCircle
                            } else {
                                Icons.Rounded.Person
                            },
                            contentDescription = null,
                            tint = if (verifier.isConfigured) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(18.dp)
                        )
                        val verifierSummary = if (verifier.isConfigured) {
                            val parts = listOf(
                                verifier.position,
                                verifier.rank,
                                verifier.name
                            ).filter { it.isNotBlank() }
                            "ВЕРНО: ${parts.joinToString(" · ")}"
                        } else {
                            "Заверяющий по умолчанию (ВЕРНО) не задан — останутся заглушки."
                        }
                        Text(
                            text = verifierSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (verifier.isConfigured) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (format in BatchFormat.entries) {
                        FilterChip(
                            selected = selectedFormat == format,
                            onClick = { selectedFormat = format },
                            label = { Text(format.label) }
                        )
                    }
                }

                if (selectedFormat != BatchFormat.DOCX_ONLY) {
                    Text(
                        text = "PDF использует системный шрифт с засечками вместо Times New Roman.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider()

            if (items.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Пакет выписок пуст. Отметьте нужные пункты в редакторе выписки.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(items, key = { it.event.key.toString() }) { item ->
                        val itemIssue = remember(item.event.key) { structuredIssue(item.event) }
                        val isReady = item.confirmed && itemIssue == null
                        val statusText = when {
                            itemIssue != null -> itemIssue
                            !item.confirmed -> "Нужно подтвердить лицо и событие"
                            else -> "Готово к выпуску"
                        }

                        OutlinedCard(
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isReady) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = buildString {
                                        append(item.event.source.card.displayTitle)
                                        if (item.event.entry.section.isNotBlank()) {
                                            append(" · ")
                                            append(item.event.entry.section)
                                        }
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = item.event.entry.preview(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = when {
                                        itemIssue != null -> MaterialTheme.colorScheme.error
                                        isReady -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.secondary
                                    }
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    TextButton(
                                        onClick = { onInspect(item.event) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text("Проверить")
                                    }
                                    TextButton(
                                        onClick = { onRemove(item.event.key) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text("Убрать")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Surface(
                tonalElevation = 3.dp,
                shadowElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Формат: ${selectedFormat.label}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Готово к экспорту: $readyCount",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = { onExportZip(selectedFormat, items) },
                            enabled = readyCount > 0
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderZip,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Сохранить ZIP")
                        }
                    }
                }
            }
        }
    }
}
