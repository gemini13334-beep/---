package org.orderarchive.pilot

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.RemoveDone
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal fun ScopeNode.allFolderKeys(): Set<String> {
    val result = linkedSetOf<String>()
    if (path != null) result.add(path.key)
    for (child in children.values) {
        result.addAll(child.allFolderKeys())
    }
    return result
}

private fun ScopeNode.totalOrderCount(counts: Map<String, Int>): Int {
    // ArchiveStore.folderOrderCounts() already aggregates distinct descendant orders per folder key.
    val key = path?.key
    return if (key != null) {
        counts[key] ?: 0
    } else {
        children.values.sumOf { child -> child.path?.let { counts[it.key] ?: 0 } ?: 0 }
    }
}

private fun normalizeCharForSearch(ch: Char): Char {
    val lower = ch.lowercaseChar()
    return if (lower == 'ё') 'е' else lower
}

private fun findInlineRanges(text: String, query: String): List<IntRange> {
    val needle = query.trim()
    if (needle.isEmpty() || text.length < needle.length) return emptyList()
    val normNeedle = CharArray(needle.length) { normalizeCharForSearch(needle[it]) }
    val ranges = mutableListOf<IntRange>()
    var i = 0
    val limit = text.length - normNeedle.size
    while (i <= limit) {
        var matched = true
        for (j in normNeedle.indices) {
            if (normalizeCharForSearch(text[i + j]) != normNeedle[j]) {
                matched = false
                break
            }
        }
        if (matched) {
            ranges.add(i until (i + normNeedle.size))
            i += normNeedle.size
        } else {
            i++
        }
    }
    return ranges
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourcePanel(
    source: Source,
    fragments: List<Fragment> = emptyList(),
    initialMatchIndex: Int = -1,
    highlightQuery: SearchQuery? = null,
    highlightMode: SearchMode = SearchMode.TEXT,
    onAutomatic: ((Int?) -> Unit)? = null,
    onManual: ((Int?) -> Unit)? = null,
    onStructured: ((Core.Entry) -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val paragraphs = source.order.paragraphs
    val listState = rememberLazyListState()

    var matchIndex by rememberSaveable(source.card.id, fragments.size, initialMatchIndex) {
        val initial = when {
            fragments.isNotEmpty() && initialMatchIndex in fragments.indices -> initialMatchIndex
            fragments.isNotEmpty() -> 0
            else -> -1
        }
        mutableIntStateOf(initial)
    }

    var focusedParagraph by rememberSaveable(source.card.id, initialMatchIndex) {
        val initialPos = when {
            fragments.isNotEmpty() && matchIndex in fragments.indices -> fragments[matchIndex].position
            initialMatchIndex in paragraphs.indices -> initialMatchIndex
            else -> -1
        }
        mutableIntStateOf(initialPos)
    }

    var inlineSearchOpen by rememberSaveable(source.card.id) { mutableStateOf(false) }
    var inlineQuery by rememberSaveable(source.card.id) { mutableStateOf("") }
    var inlineMatchCursor by rememberSaveable(source.card.id) { mutableIntStateOf(0) }
    var confirmRemove by remember { mutableStateOf(false) }

    val inlineMatchedParagraphs = remember(paragraphs, inlineQuery) {
        val q = inlineQuery.trim()
        if (q.isEmpty()) {
            emptyList()
        } else {
            paragraphs.indices.filter { idx -> findInlineRanges(paragraphs[idx], q).isNotEmpty() }
        }
    }

    LaunchedEffect(inlineMatchedParagraphs) {
        if (inlineMatchedParagraphs.isEmpty()) {
            inlineMatchCursor = 0
        } else {
            inlineMatchCursor = inlineMatchCursor.coerceIn(0, inlineMatchedParagraphs.lastIndex)
            val targetPos = inlineMatchedParagraphs[inlineMatchCursor]
            focusedParagraph = targetPos
            listState.animateScrollToItem(targetPos.coerceIn(0, (paragraphs.size - 1).coerceAtLeast(0)))
        }
    }

    LaunchedEffect(source.card.id, matchIndex, fragments) {
        if (inlineQuery.isBlank() && fragments.isNotEmpty() && matchIndex in fragments.indices) {
            val pos = fragments[matchIndex].position
            focusedParagraph = pos
            if (pos in paragraphs.indices) {
                listState.scrollToItem(pos)
            }
        } else if (inlineQuery.isBlank() && fragments.isEmpty() && initialMatchIndex in paragraphs.indices) {
            focusedParagraph = initialMatchIndex
            listState.scrollToItem(initialMatchIndex)
        }
    }

    val entryByParagraph = remember(source.order.entries) {
        buildMap<Int, Core.Entry> {
            for (entry in source.order.entries) {
                put(entry.anchor, entry)
                for (linePos in entry.lineAnchors) {
                    putIfAbsent(linePos, entry)
                }
                entry.basisAnchor?.takeIf { it >= 0 }?.let { pos ->
                    putIfAbsent(pos, entry)
                }
            }
        }
    }

    val anchorEntryMap = remember(source.order.entries) {
        source.order.entries.associateBy { it.anchor }
    }

    val fragmentByPosition = remember(fragments) {
        fragments.associateBy { it.position }
    }

    val activeEntry: Core.Entry? = remember(focusedParagraph, entryByParagraph) {
        if (focusedParagraph >= 0) entryByParagraph[focusedParagraph] else null
    }

    Column(modifier = modifier) {
        // Header block with order title, metadata & inline search toggle
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 1.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = source.card.displayTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        val meta = buildList {
                            if (source.card.date.isNotBlank()) add(source.card.date)
                            if (source.card.name.isNotBlank() && source.card.name != source.card.displayTitle) {
                                add(source.card.name)
                            }
                            if (source.card.searchOnly) add("Только поиск")
                        }.joinToString(" · ")
                        if (meta.isNotBlank()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            inlineSearchOpen = !inlineSearchOpen
                            if (!inlineSearchOpen) {
                                inlineQuery = ""
                            }
                        }
                    ) {
                        Icon(
                            imageVector = if (inlineSearchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = if (inlineSearchOpen) "Закрыть поиск по приказу" else "Поиск в приказе",
                            tint = if (inlineSearchOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Inline search-within-order bar
                AnimatedVisibility(visible = inlineSearchOpen) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SearchField(
                            value = inlineQuery,
                            onValueChange = {
                                inlineQuery = it
                                inlineMatchCursor = 0
                            },
                            placeholder = "Найти в тексте приказа..."
                        )
                        if (inlineQuery.isNotBlank()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (inlineMatchedParagraphs.isEmpty()) {
                                        "Совпадений не найдено"
                                    } else {
                                        "Совпадение ${inlineMatchCursor + 1} из ${inlineMatchedParagraphs.size}"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (inlineMatchedParagraphs.isNotEmpty()) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                inlineMatchCursor = if (inlineMatchCursor > 0) {
                                                    inlineMatchCursor - 1
                                                } else {
                                                    inlineMatchedParagraphs.lastIndex
                                                }
                                                focusedParagraph = inlineMatchedParagraphs[inlineMatchCursor]
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.KeyboardArrowUp,
                                                contentDescription = "Предыдущее совпадение"
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                inlineMatchCursor = (inlineMatchCursor + 1) % inlineMatchedParagraphs.size
                                                focusedParagraph = inlineMatchedParagraphs[inlineMatchCursor]
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                                contentDescription = "Следующее совпадение"
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // External search match navigator (when inline search isn't active)
                if (inlineQuery.isBlank() && fragments.isNotEmpty() && matchIndex in fragments.indices) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Совпадение ${matchIndex + 1} из ${fragments.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            TextButton(
                                onClick = { if (matchIndex > 0) matchIndex -= 1 },
                                enabled = matchIndex > 0,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowUp,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(2.dp))
                                Text("Назад")
                            }
                            TextButton(
                                onClick = { if (matchIndex < fragments.lastIndex) matchIndex += 1 },
                                enabled = matchIndex < fragments.lastIndex,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text("Далее")
                                Spacer(Modifier.width(2.dp))
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // Action buttons row
                if (onAutomatic != null || onManual != null || (onStructured != null && activeEntry != null && !source.card.searchOnly)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (onAutomatic != null) {
                            val anchorArg = focusedParagraph.takeIf { it >= 0 }
                            FilledTonalButton(
                                onClick = { onAutomatic(anchorArg) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Создать выписку")
                            }
                        }
                        if (onManual != null) {
                            val anchorArg = focusedParagraph.takeIf { it >= 0 }
                            OutlinedButton(
                                onClick = { onManual(anchorArg) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Checklist,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Вручную")
                            }
                        }
                        if (onStructured != null && activeEntry != null && !source.card.searchOnly) {
                            OutlinedButton(
                                onClick = { onStructured(activeEntry) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FactCheck,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Сверить пункт")
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

        // Order paragraphs body
        SelectionContainer(modifier = Modifier.weight(1f)) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(
                    items = paragraphs,
                    key = { idx, _ -> idx }
                ) { idx, paragraph ->
                    val isFocused = idx == focusedParagraph
                    val inlineRanges = remember(paragraph, inlineQuery) {
                        if (inlineQuery.isNotBlank()) findInlineRanges(paragraph, inlineQuery) else emptyList()
                    }
                    val queryRanges = remember(paragraph, highlightQuery, highlightMode, fragmentByPosition) {
                        val fromQuery = if (highlightQuery != null && highlightQuery !is SearchQuery.All) {
                            Search.highlightQuery(paragraph, highlightQuery, highlightMode)
                        } else {
                            emptyList()
                        }
                        if (fromQuery.isNotEmpty()) {
                            fromQuery
                        } else {
                            fragmentByPosition[idx]?.marks ?: emptyList()
                        }
                    }
                    val allRanges = remember(inlineRanges, queryRanges) {
                        if (inlineRanges.isEmpty()) queryRanges
                        else if (queryRanges.isEmpty()) inlineRanges
                        else queryRanges + inlineRanges
                    }
                    val isMatched = isFocused || inlineRanges.isNotEmpty() || fragmentByPosition.containsKey(idx)
                    val entryAnchor = anchorEntryMap[idx]

                    val containerColor = when {
                        isFocused -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
                        isMatched -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.28f)
                        else -> MaterialTheme.colorScheme.surface
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(containerColor)
                            .clickable { focusedParagraph = idx }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min)
                        ) {
                            if (isFocused) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(
                                text = markedText(paragraph, allRanges, isDark),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (onStructured != null && entryAnchor != null && !source.card.searchOnly) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(
                                    onClick = {
                                        focusedParagraph = idx
                                        onStructured(entryAnchor)
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FactCheck,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "Выписка по этому пункту",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    }
                }

                if (onRemove != null) {
                    item(key = "remove_local_copy") {
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Spacer(Modifier.height(6.dp))
                        TextButton(
                            onClick = { confirmRemove = true },
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Удалить локальную копию")
                        }
                    }
                }
            }
        }
    }

    if (confirmRemove && onRemove != null) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Удалить из локального архива?") },
            text = {
                Text("Копия, индекс и черновики для этого приказа будут удалены. Исходный файл в выбранной папке сохранится.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmRemove = false
                        onRemove()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Удалить")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = false }) {
                    Text("Отмена")
                }
            }
        )
    }
}

@Composable
fun ScopePanel(
    tree: ScopeNode,
    selected: Set<String>?,
    expanded: Set<String>,
    counts: Map<String, Int>,
    onToggleExpand: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearAll: () -> Unit,
    onToggleNode: (ScopeNode) -> Unit,
    onAddFilesToFolder: (FolderPath) -> Unit
) {
    val allKeys = remember(tree) { tree.allFolderKeys() }
    val effectiveSelected = selected ?: allKeys

    val visibleRows = remember(tree, expanded) {
        buildList<Pair<ScopeNode, Int>> {
            fun visit(node: ScopeNode, depth: Int) {
                add(node to depth)
                val isExpanded = if (node.key == "root") {
                    "closed-root" !in expanded
                } else {
                    node.key in expanded
                }
                if (!isExpanded) return
                val sortedChildren = node.children.values.sortedWith(
                    compareBy<ScopeNode> { it.path?.key == FolderPath.loose.key }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.label }
                )
                for (child in sortedChildren) {
                    visit(child, depth + 1)
                }
            }
            visit(tree, 0)
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = onSelectAll,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DoneAll,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Весь архив")
            }
            OutlinedButton(
                onClick = onClearAll,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.RemoveDone,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Снять выбор")
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 8.dp, horizontal = 8.dp)
        ) {
            itemsIndexed(
                items = visibleRows,
                key = { _, pair -> pair.first.key }
            ) { _, (node, depth) ->
                val nodeKeys = remember(node) { node.allFolderKeys() }
                val selectedCount = nodeKeys.count { it in effectiveSelected }
                val toggleState = when {
                    nodeKeys.isEmpty() || selectedCount == 0 -> ToggleableState.Off
                    selectedCount == nodeKeys.size -> ToggleableState.On
                    else -> ToggleableState.Indeterminate
                }
                val isExpanded = if (node.key == "root") {
                    "closed-root" !in expanded
                } else {
                    node.key in expanded
                }
                val orderCount = remember(node, counts) { node.totalOrderCount(counts) }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = (depth.coerceAtMost(5) * 12).dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(
                            enabled = nodeKeys.isNotEmpty(),
                            role = Role.Checkbox
                        ) { onToggleNode(node) }
                        .defaultMinSize(minHeight = 46.dp)
                        .padding(end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (node.children.isNotEmpty()) {
                        IconButton(
                            onClick = { onToggleExpand(node.key) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = if (isExpanded) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight,
                                contentDescription = (if (isExpanded) "Свернуть " else "Раскрыть ") + node.label,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Spacer(Modifier.width(36.dp))
                    }

                    TriStateCheckbox(
                        state = toggleState,
                        onClick = if (nodeKeys.isNotEmpty()) {
                            { onToggleNode(node) }
                        } else {
                            null
                        },
                        enabled = nodeKeys.isNotEmpty()
                    )

                    Icon(
                        imageVector = if (isExpanded && node.children.isNotEmpty()) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )

                    Spacer(Modifier.width(8.dp))

                    Text(
                        text = node.label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (depth == 0) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (orderCount > 0) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = orderCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }

                    val folderPath = node.path
                    if (folderPath != null && folderPath.key != FolderPath.loose.key) {
                        IconButton(
                            onClick = { onAddFilesToFolder(folderPath) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Добавить приказы в папку «${node.label}»",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}
