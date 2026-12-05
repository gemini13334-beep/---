package org.orderarchive.pilot

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private val IntListSaver: Saver<List<Int>, String> = Saver(
    save = { list -> list.joinToString(",") },
    restore = { raw ->
        if (raw.isBlank()) {
            emptyList()
        } else {
            raw.split(',').mapNotNull { it.toIntOrNull() }
        }
    }
)

private fun normalizeForIndexMatch(text: String): String {
    val sb = StringBuilder(text.length)
    for (ch in text) {
        val lower = ch.lowercaseChar()
        sb.append(if (lower == 'ё') 'е' else lower)
    }
    return sb.toString()
}

private fun findParagraphMatchRanges(text: String, query: String): List<IntRange> {
    val cleanQuery = normalizeForIndexMatch(query.trim())
    if (cleanQuery.isEmpty()) return emptyList()
    val normText = normalizeForIndexMatch(text)
    val ranges = ArrayList<IntRange>()
    var start = 0
    while (start <= normText.length - cleanQuery.length) {
        val found = normText.indexOf(cleanQuery, startIndex = start)
        if (found < 0) break
        ranges.add(found until (found + cleanQuery.length))
        start = found + cleanQuery.length
    }
    return ranges
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ManualExtractDialog(
    edit: ManualEdit,
    runtime: ArchiveRuntime,
    onOpenEditor: (List<Int>) -> Unit,
    onPreview: (Core.Draft, String) -> Unit,
    onSaved: () -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val saveMutex = remember(edit.key) { Mutex() }
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val paragraphs = edit.source.order.paragraphs
    val stateKey = edit.key.toString()

    val nonBlankIndices = remember(edit.source) {
        paragraphs.indices.filter { paragraphs[it].isNotBlank() }
    }

    val initialSelection = remember(edit.key, edit.selection, nonBlankIndices) {
        val valid = edit.selection
            .filter { it in paragraphs.indices && paragraphs[it].isNotBlank() }
            .distinct()
            .sorted()
        when {
            valid.isNotEmpty() -> valid
            edit.key.position in paragraphs.indices && paragraphs[edit.key.position].isNotBlank() ->
                listOf(edit.key.position)
            else -> emptyList()
        }
    }

    val initialFocus = remember(initialSelection, edit.key, nonBlankIndices) {
        initialSelection.firstOrNull()
            ?: edit.key.position.takeIf { it in paragraphs.indices }
            ?: nonBlankIndices.firstOrNull()
            ?: 0
    }

    var selected by rememberSaveable(stateKey, stateSaver = IntListSaver) {
        mutableStateOf(initialSelection)
    }
    var focusIndex by rememberSaveable(stateKey) {
        mutableIntStateOf(initialFocus)
    }
    var searchQuery by rememberSaveable(stateKey) { mutableStateOf("") }
    var onlyMatches by rememberSaveable(stateKey) { mutableStateOf(false) }
    var activeMatchCursor by rememberSaveable(stateKey) { mutableIntStateOf(0) }

    var savedSelection by remember(stateKey) { mutableStateOf(initialSelection) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf(false) }
    var confirmCloseDialog by remember { mutableStateOf(false) }
    var previewError by remember { mutableStateOf<String?>(null) }

    val selectedSet = remember(selected) { selected.toSet() }
    val suggestedItem = remember(edit.source, focusIndex) {
        if (focusIndex in paragraphs.indices) {
            Core.manualItemParagraphs(edit.source.order, focusIndex)
        } else {
            emptyList()
        }
    }

    val foldedQuery = remember(searchQuery) { Core.fold(searchQuery) }
    val matchedParagraphs = remember(nonBlankIndices, paragraphs, foldedQuery) {
        if (foldedQuery.isEmpty()) {
            emptyList()
        } else {
            nonBlankIndices.filter { idx -> Core.fold(paragraphs[idx]).contains(foldedQuery) }
        }
    }

    val displayedIndices = remember(nonBlankIndices, matchedParagraphs, foldedQuery, onlyMatches) {
        if (foldedQuery.isNotEmpty() && onlyMatches) matchedParagraphs else nonBlankIndices
    }

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = nonBlankIndices.indexOf(initialFocus).coerceAtLeast(0)
    )

    fun updateSelection(newItems: Collection<Int>) {
        selected = newItems.distinct().sorted()
        saveError = false
    }

    suspend fun flushSave(target: List<Int>): Boolean = saveMutex.withLock {
        if (target == savedSelection && !saveError) return@withLock true
        saving = true
        saveError = false
        val result = withContext(Dispatchers.IO) {
            runCatching {
                runtime.store.saveManualDraft(edit.key, target)
            }
        }
        saving = false
        if (result.isSuccess) {
            savedSelection = target
            onSaved()
            true
        } else {
            saveError = true
            false
        }
    }

    LaunchedEffect(selected) {
        if (selected == savedSelection) return@LaunchedEffect
        delay(400L)
        flushSave(selected)
    }

    LaunchedEffect(matchedParagraphs, onlyMatches) {
        if (matchedParagraphs.isEmpty()) {
            activeMatchCursor = 0
        } else {
            activeMatchCursor = activeMatchCursor.coerceIn(0, matchedParagraphs.lastIndex)
            val targetParagraph = matchedParagraphs[activeMatchCursor]
            val listIndex = displayedIndices.indexOf(targetParagraph)
            if (listIndex >= 0) {
                listState.animateScrollToItem(listIndex)
            }
        }
    }

    fun jumpToMatch(delta: Int) {
        if (matchedParagraphs.isEmpty()) return
        val next = (activeMatchCursor + delta).mod(matchedParagraphs.size)
        activeMatchCursor = next
        val targetParagraph = matchedParagraphs[next]
        focusIndex = targetParagraph
        val listIndex = displayedIndices.indexOf(targetParagraph)
        if (listIndex >= 0) {
            scope.launch {
                listState.animateScrollToItem(listIndex)
            }
        }
    }

    fun requestClose() {
        val current = selected
        if (current == savedSelection && !saveError) {
            onDismiss()
            return
        }
        scope.launch {
            val ok = flushSave(current)
            if (ok) {
                onDismiss()
            } else {
                confirmCloseDialog = true
            }
        }
    }

    val activeMatchedParagraph = matchedParagraphs.getOrNull(activeMatchCursor)

    FullDialog(
        title = "Выписка вручную",
        subtitle = edit.source.card.displayTitle,
        onDismiss = ::requestClose
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Отметьте нужные абзацы в приказе. Выбор сохраняется автоматически.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                SearchField(
                    value = searchQuery,
                    onValueChange = {
                        searchQuery = it
                        activeMatchCursor = 0
                    },
                    placeholder = "Найти в приказе...",
                    onSearch = {
                        if (matchedParagraphs.isNotEmpty()) {
                            jumpToMatch(0)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (foldedQuery.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (matchedParagraphs.isEmpty()) {
                                "Совпадений нет"
                            } else {
                                "Совпадение ${activeMatchCursor + 1} из ${matchedParagraphs.size}"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        if (matchedParagraphs.size > 1) {
                            IconButton(
                                onClick = { jumpToMatch(-1) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowUp,
                                    contentDescription = "Предыдущее совпадение"
                                )
                            }
                            IconButton(
                                onClick = { jumpToMatch(1) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Следующее совпадение"
                                )
                            }
                        }
                        FilterChip(
                            selected = onlyMatches,
                            onClick = { onlyMatches = !onlyMatches },
                            label = { Text("Только совпадения") }
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val canSelectWholeItem = !saving && suggestedItem.any { it !in selectedSet }
                    OutlinedButton(
                        onClick = { updateSelection(selected + suggestedItem) },
                        enabled = canSelectWholeItem,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SelectAll,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Выбрать пункт целиком")
                    }

                    TextButton(
                        onClick = { updateSelection(emptyList()) },
                        enabled = selected.isNotEmpty() && !saving,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Clear,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Очистить выбор")
                    }
                }

                if (saveError) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Не удалось сохранить черновик",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                scope.launch { flushSave(selected) }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Повторить")
                        }
                    }
                }
            }

            HorizontalDivider()

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(displayedIndices, key = { it }) { paragraphIndex ->
                    val isChecked = paragraphIndex in selectedSet
                    val isActiveMatch = activeMatchedParagraph == paragraphIndex
                    val text = paragraphs[paragraphIndex]
                    val matchRanges = remember(text, searchQuery) {
                        findParagraphMatchRanges(text, searchQuery)
                    }
                    val annotatedText = remember(text, matchRanges, isDark) {
                        if (matchRanges.isEmpty()) null else markedText(text, matchRanges, isDark)
                    }

                    val containerColor = when {
                        isChecked -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                        isActiveMatch -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)
                        else -> MaterialTheme.colorScheme.surface
                    }
                    val borderStroke = when {
                        isActiveMatch -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                        isChecked -> BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f))
                        else -> BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = containerColor,
                        border = borderStroke,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .toggleable(
                                value = isChecked,
                                enabled = !saving,
                                role = Role.Checkbox,
                                onValueChange = { checked ->
                                    focusIndex = paragraphIndex
                                    val updated = if (checked) {
                                        selected + paragraphIndex
                                    } else {
                                        selected - paragraphIndex
                                    }
                                    updateSelection(updated)
                                }
                            )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = null,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (isChecked) {
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        }
                                    ) {
                                        Text(
                                            text = "#${paragraphIndex + 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isChecked) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    if (paragraphIndex == focusIndex) {
                                        Text(
                                            text = "фокус",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                if (annotatedText != null) {
                                    Text(
                                        text = annotatedText,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                } else {
                                    Text(
                                        text = text,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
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
                Column(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    HorizontalDivider()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Выбрано ${selected.size}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            val statusText = when {
                                saveError -> "Ошибка сохранения"
                                saving -> "Сохраняем…"
                                selected != savedSelection -> "Ожидает сохранения…"
                                selected.isNotEmpty() -> "Сохранено в «Моих выписках»"
                                else -> "Отметьте абзацы"
                            }
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (saveError) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val snapshot = selected
                                    scope.launch {
                                        flushSave(snapshot)
                                        onOpenEditor(snapshot)
                                    }
                                },
                                enabled = selected.isNotEmpty() && !saving,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("В редактор")
                            }

                            Button(
                                onClick = {
                                    val snapshot = selected
                                    scope.launch {
                                        flushSave(snapshot)
                                        val draftResult = runCatching {
                                            val draft = Core.draftFromSelection(
                                                edit.source.order,
                                                snapshot,
                                                false,
                                                runtime.verifierProfile()
                                            )
                                            Core.draftLayout(draft)
                                            draft
                                        }
                                        draftResult.onSuccess { draft ->
                                            val baseName = Core.suggestFileName(
                                                edit.source.card,
                                                draft.body,
                                                "docx"
                                            ).removeSuffix(".docx").removeSuffix(".DOCX").ifBlank { "Выписка" }
                                            onPreview(draft, baseName)
                                        }.onFailure { err ->
                                            previewError = err.message ?: "Не удалось подготовить выписку"
                                        }
                                    }
                                },
                                enabled = selected.isNotEmpty() && !saving,
                                modifier = Modifier.weight(1.25f)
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
    }

    if (confirmCloseDialog) {
        AlertDialog(
            onDismissRequest = { confirmCloseDialog = false },
            title = { Text("Закрыть без сохранения?") },
            text = { Text("Последние изменения выбора абзацев будут потеряны.") },
            dismissButton = {
                TextButton(onClick = { confirmCloseDialog = false }) {
                    Text("Продолжить редактуру")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmCloseDialog = false
                        onDismiss()
                    }
                ) {
                    Text("Закрыть")
                }
            }
        )
    }

    previewError?.let { errorText ->
        AlertDialog(
            onDismissRequest = { previewError = null },
            title = { Text("Проверьте выбор") },
            text = { Text(errorText) },
            confirmButton = {
                TextButton(onClick = { previewError = null }) {
                    Text("Закрыть")
                }
            }
        )
    }
}
