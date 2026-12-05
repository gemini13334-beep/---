package org.orderarchive.pilot

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Deselect
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.DriveFolderUpload
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ArchiveNavigation(
    tab: ArchiveTab,
    draftCount: Int = 0,
    onSelect: (ArchiveTab) -> Unit
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        ArchiveTab.entries.forEach { item ->
            val icon: ImageVector = when (item) {
                ArchiveTab.ARCHIVE -> Icons.Rounded.Search
                ArchiveTab.FOLDERS -> Icons.Rounded.Folder
                ArchiveTab.DRAFTS -> Icons.Rounded.Description
            }
            NavigationBarItem(
                selected = tab == item,
                onClick = { onSelect(item) },
                icon = {
                    if (item == ArchiveTab.DRAFTS && draftCount > 0) {
                        BadgedBox(
                            badge = {
                                Badge {
                                    Text(if (draftCount > 99) "99+" else draftCount.toString())
                                }
                            }
                        ) {
                            Icon(imageVector = icon, contentDescription = item.label)
                        }
                    } else {
                        Icon(imageVector = icon, contentDescription = item.label)
                    }
                },
                label = {
                    Text(
                        text = item.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
        }
    }
}

private fun allFolderLocations(paths: List<FolderPath>): List<FolderPath> {
    val byKey = LinkedHashMap<String, FolderPath>()
    for (path in paths) {
        for (i in 1..path.parts.size) {
            val sub = FolderPath(path.parts.take(i))
            byKey.putIfAbsent(sub.key, sub)
        }
    }
    return byKey.values.sortedWith(
        compareBy<FolderPath> { it.key == FolderPath.loose.key }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
    )
}

private fun recursiveFolderCount(
    folder: FolderPath,
    allPaths: List<FolderPath>,
    counts: Map<String, Int>
): Int {
    if (folder.key == FolderPath.loose.key) {
        return counts[folder.key] ?: 0
    }
    var sum = 0
    val seen = hashSetOf<String>()
    for (p in allPaths) {
        if (p.isIn(folder) && seen.add(p.key)) {
            sum += counts[p.key] ?: 0
        }
    }
    if (seen.add(folder.key)) {
        sum += counts[folder.key] ?: 0
    }
    return sum
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FolderBrowser(
    store: ArchiveStore,
    paths: List<FolderPath>,
    counts: Map<String, Int>,
    folder: FolderPath?,
    refresh: Int,
    importing: Boolean,
    onOpenFolder: (FolderPath?) -> Unit,
    onImportFiles: (FolderPath?) -> Unit,
    onImportTree: () -> Unit,
    onSearchInFolder: (FolderPath) -> Unit,
    onOpenOrder: (OrderCard) -> Unit,
    onChanged: () -> Unit,
    onMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val locations = remember(paths) { allFolderLocations(paths) }
    val children = remember(locations, folder) {
        locations.filter { it.parent?.key == folder?.key }
    }

    var filterQuery by rememberSaveable(folder?.key) { mutableStateOf("") }
    var choosing by rememberSaveable(folder?.key) { mutableStateOf(false) }
    var selectedIds by remember(folder?.key) { mutableStateOf<Set<String>>(emptySet()) }
    var limit by rememberSaveable(folder?.key) { mutableIntStateOf(60) }

    var orders by remember(folder?.key) { mutableStateOf<List<OrderCard>>(emptyList()) }
    var ordersTotal by remember(folder?.key) { mutableIntStateOf(0) }
    var loadingOrders by remember(folder?.key) { mutableStateOf(false) }
    var loadError by remember(folder?.key) { mutableStateOf<String?>(null) }

    var showCreateDialog by remember { mutableStateOf(false) }
    var renamingFolder by remember { mutableStateOf<FolderPath?>(null) }
    var deletingFolder by remember { mutableStateOf<FolderPath?>(null) }
    var showMoveDialog by remember { mutableStateOf(false) }
    var moveBusy by remember { mutableStateOf(false) }
    var moveError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(folder?.key, refresh, limit) {
        if (folder == null) {
            orders = emptyList()
            ordersTotal = 0
            loadingOrders = false
            loadError = null
            choosing = false
            selectedIds = emptySet()
            return@LaunchedEffect
        }
        loadingOrders = true
        loadError = null
        val loaded = runCatching {
            withContext(Dispatchers.IO) {
                store.ordersInFolder(folder, limit, 0)
            }
        }
        loaded.onSuccess { page ->
            val list = page.hits.map { it.card }
            orders = list
            ordersTotal = page.total
            val existing = list.mapTo(hashSetOf()) { it.id }
            selectedIds = selectedIds.filterTo(linkedSetOf()) { it in existing }
            if (list.isEmpty()) choosing = false
        }.onFailure {
            loadError = "Не удалось открыть папку"
        }
        loadingOrders = false
    }

    val foldedFilter = remember(filterQuery) { Core.fold(filterQuery) }
    val visibleChildren = remember(children, foldedFilter) {
        if (foldedFilter.isEmpty()) children
        else children.filter { Core.fold(it.name).contains(foldedFilter) }
    }
    val visibleOrders = remember(orders, foldedFilter) {
        if (foldedFilter.isEmpty()) orders
        else orders.filter {
            Core.fold(it.displayTitle).contains(foldedFilter) ||
                Core.fold(it.name).contains(foldedFilter) ||
                Core.fold(it.date).contains(foldedFilter)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Breadcrumbs header
        if (folder != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { onOpenFolder(folder.parent) },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "На уровень выше"
                        )
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = { onOpenFolder(null) },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text("Все папки", style = MaterialTheme.typography.labelLarge)
                        }
                        folder.parts.forEachIndexed { idx, part ->
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val segmentPath = FolderPath(folder.parts.take(idx + 1))
                            val isCurrent = idx == folder.parts.lastIndex
                            TextButton(
                                onClick = { if (!isCurrent) onOpenFolder(segmentPath) },
                                enabled = !isCurrent,
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = part.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isCurrent) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Action buttons strip
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (!choosing) {
                if (folder == null || folder.key != FolderPath.loose.key) {
                    FilledTonalButton(
                        onClick = { showCreateDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CreateNewFolder,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Новая папка")
                    }
                }

                if (folder == null) {
                    OutlinedButton(
                        onClick = onImportTree,
                        enabled = !importing,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DriveFolderUpload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Импорт папки")
                    }
                    OutlinedButton(
                        onClick = { onImportFiles(null) },
                        enabled = !importing,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.UploadFile,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Добавить файлы")
                    }
                } else {
                    if (folder.key != FolderPath.loose.key) {
                        OutlinedButton(
                            onClick = { onImportFiles(folder) },
                            enabled = !importing,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.UploadFile,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Добавить приказы")
                        }
                    }
                    OutlinedButton(
                        onClick = { onSearchInFolder(folder) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Искать в папке")
                    }
                    if (orders.isNotEmpty()) {
                        OutlinedButton(
                            onClick = {
                                choosing = true
                                selectedIds = emptySet()
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Checklist,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Выбрать приказы")
                        }
                    }
                }
            } else {
                // Multi-select mode actions
                val allVisibleSelected = visibleOrders.isNotEmpty() &&
                    visibleOrders.all { it.id in selectedIds }

                FilledTonalButton(
                    onClick = {
                        selectedIds = if (allVisibleSelected) {
                            emptySet()
                        } else {
                            visibleOrders.mapTo(linkedSetOf()) { it.id }
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = if (allVisibleSelected) Icons.Rounded.Deselect else Icons.Rounded.SelectAll,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (allVisibleSelected) "Снять все" else "Выбрать все")
                }

                Button(
                    onClick = {
                        moveError = null
                        showMoveDialog = true
                    },
                    enabled = selectedIds.isNotEmpty(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DriveFileMove,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Переместить (${selectedIds.size})")
                }

                TextButton(
                    onClick = {
                        choosing = false
                        selectedIds = emptySet()
                    }
                ) {
                    Text("Отмена")
                }
            }
        }

        // Filter search box when there are items to filter
        if (children.size > 4 || orders.size > 4 || filterQuery.isNotEmpty()) {
            SearchField(
                value = filterQuery,
                onValueChange = { filterQuery = it },
                placeholder = if (folder == null) "Поиск папки" else "Поиск папки или приказа"
            )
        }

        // Main content list
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (visibleChildren.isNotEmpty()) {
                items(
                    items = visibleChildren,
                    key = { "folder:${it.key}" }
                ) { child ->
                    val folderCount = remember(child, paths, counts) {
                        recursiveFolderCount(child, paths, counts)
                    }
                    FolderItemCard(
                        folder = child,
                        orderCount = folderCount,
                        onOpen = { onOpenFolder(child) },
                        onSearch = { onSearchInFolder(child) },
                        onImportFiles = if (child.key != FolderPath.loose.key) {
                            { onImportFiles(child) }
                        } else null,
                        onRename = if (child.key != FolderPath.loose.key) {
                            { renamingFolder = child }
                        } else null,
                        onDelete = if (child.key != FolderPath.loose.key) {
                            { deletingFolder = child }
                        } else null
                    )
                }
            }

            if (folder == null && visibleChildren.isEmpty()) {
                item(key = "empty_folders") {
                    EmptyStateCard(
                        icon = Icons.Rounded.FolderOff,
                        title = if (filterQuery.isNotBlank()) "Папки не найдены" else "Папок пока нет",
                        subtitle = if (filterQuery.isNotBlank()) {
                            "Попробуйте изменить поисковый запрос."
                        } else {
                            "Создайте папку или импортируйте каталог с приказами DOC/DOCX."
                        }
                    )
                }
            }

            if (folder != null) {
                if (loadingOrders && orders.isEmpty()) {
                    item(key = "loading_orders") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        }
                    }
                } else if (loadError != null) {
                    item(key = "error_orders") {
                        EmptyStateCard(
                            icon = Icons.Rounded.FolderOff,
                            title = loadError ?: "Не удалось открыть папку",
                            subtitle = "Попробуйте обновить список."
                        )
                    }
                } else if (visibleOrders.isEmpty() && visibleChildren.isEmpty()) {
                    item(key = "empty_folder_orders") {
                        EmptyStateCard(
                            icon = Icons.Rounded.Description,
                            title = if (filterQuery.isNotBlank()) "Ничего не найдено" else "В этой папке пока нет приказов",
                            subtitle = if (filterQuery.isNotBlank()) {
                                "Попробуйте очистить фильтр."
                            } else {
                                "Добавьте приказы DOC или DOCX, чтобы они появились здесь."
                            }
                        )
                    }
                } else if (visibleOrders.isNotEmpty()) {
                    if (visibleChildren.isNotEmpty()) {
                        item(key = "orders_section_header") {
                            Text(
                                text = "Приказы (${visibleOrders.size})",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                            )
                        }
                    }
                    items(
                        items = visibleOrders,
                        key = { "order:${it.id}" }
                    ) { card ->
                        OrderRowCard(
                            card = card,
                            checked = if (choosing) card.id in selectedIds else null,
                            onClick = {
                                if (choosing) {
                                    selectedIds = if (card.id in selectedIds) {
                                        selectedIds - card.id
                                    } else {
                                        selectedIds + card.id
                                    }
                                } else {
                                    onOpenOrder(card)
                                }
                            }
                        )
                    }
                    if (orders.size < ordersTotal) {
                        item(key = "load_more_orders") {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                OutlinedButton(onClick = { limit += 60 }) {
                                    Text("Показать ещё (${(ordersTotal - orders.size).coerceAtLeast(0)})")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Create Folder Dialog
    if (showCreateDialog) {
        FolderNameDialog(
            title = "Новая папка",
            initialName = "",
            confirmLabel = "Создать",
            onDismiss = { showCreateDialog = false },
            onConfirm = { newName ->
                showCreateDialog = false
                scope.launch {
                    val res = runCatching {
                        withContext(Dispatchers.IO) {
                            store.createFolder(folder, newName)
                        }
                    }
                    res.onSuccess { created ->
                        onChanged()
                        onMessage("Создана папка «${created.name}»")
                    }.onFailure { err ->
                        onMessage(err.message?.takeIf { it.isNotBlank() } ?: "Не удалось создать папку")
                    }
                }
            }
        )
    }

    // Rename Folder Dialog
    val targetRename = renamingFolder
    if (targetRename != null) {
        FolderNameDialog(
            title = "Переименовать папку",
            initialName = targetRename.name,
            confirmLabel = "Сохранить",
            onDismiss = { renamingFolder = null },
            onConfirm = { newName ->
                renamingFolder = null
                scope.launch {
                    val res = runCatching {
                        withContext(Dispatchers.IO) {
                            store.renameFolder(targetRename, newName)
                        }
                    }
                    res.onSuccess {
                        onChanged()
                        onMessage("Папка переименована")
                    }.onFailure { err ->
                        onMessage(err.message?.takeIf { it.isNotBlank() } ?: "Не удалось переименовать папку")
                    }
                }
            }
        )
    }

    // Delete Folder Dialog
    val targetDelete = deletingFolder
    if (targetDelete != null) {
        AlertDialog(
            onDismissRequest = { deletingFolder = null },
            title = { Text("Удалить папку «${targetDelete.name}»?") },
            text = {
                Text("Можно удалить только пустую папку без приказов и вложенных папок.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        deletingFolder = null
                        scope.launch {
                            val res = runCatching {
                                withContext(Dispatchers.IO) {
                                    store.deleteEmptyFolder(targetDelete)
                                }
                            }
                            res.onSuccess { deleted ->
                                if (deleted == false) {
                                    onMessage("Папка не пуста — сначала переместите или удалите приказы")
                                } else {
                                    onChanged()
                                    onMessage("Папка удалена")
                                }
                            }.onFailure { err ->
                                onMessage(err.message?.takeIf { it.isNotBlank() } ?: "Папка не пуста или не может быть удалена")
                            }
                        }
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
                TextButton(onClick = { deletingFolder = null }) {
                    Text("Отмена")
                }
            }
        )
    }

    // Move Orders Dialog
    if (showMoveDialog && folder != null) {
        val options = remember(locations, folder) {
            locations.filter { it.key != folder.key }
        }
        MoveOrdersDialog(
            options = options,
            count = selectedIds.size,
            busy = moveBusy,
            error = moveError,
            onDismiss = {
                if (!moveBusy) showMoveDialog = false
            },
            onMove = { destination ->
                moveBusy = true
                moveError = null
                val idsToMove = selectedIds.toSet()
                scope.launch {
                    val res = runCatching {
                        withContext(Dispatchers.IO) {
                            store.moveOrders(idsToMove, folder, destination)
                        }
                    }
                    moveBusy = false
                    res.onSuccess { moved ->
                        showMoveDialog = false
                        choosing = false
                        selectedIds = emptySet()
                        onChanged()
                        onMessage("Перемещено приказов — $moved")
                    }.onFailure {
                        moveError = "Не удалось переместить приказы"
                    }
                }
            }
        )
    }
}

@Composable
private fun FolderItemCard(
    folder: FolderPath,
    orderCount: Int,
    onOpen: () -> Unit,
    onSearch: () -> Unit,
    onImportFiles: (() -> Unit)?,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val isLoose = folder.key == FolderPath.loose.key

    OutlinedCard(
        onClick = onOpen,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Icon(
                    imageVector = if (isLoose) Icons.Rounded.FolderSpecial else Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier
                        .padding(8.dp)
                        .size(22.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (isLoose) {
                    Text(
                        text = "Отдельно загруженные файлы",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Text(
                    text = orderCount.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }

            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Действия с папкой"
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Искать в папке") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onSearch()
                        }
                    )
                    if (onImportFiles != null) {
                        DropdownMenuItem(
                            text = { Text("Добавить приказы") },
                            leadingIcon = { Icon(Icons.Rounded.UploadFile, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onImportFiles()
                            }
                        )
                    }
                    if (onRename != null) {
                        DropdownMenuItem(
                            text = { Text("Переименовать") },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onRename()
                            }
                        )
                    }
                    if (onDelete != null) {
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Удалить папку",
                                    color = MaterialTheme.colorScheme.error
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OrderRowCard(
    card: OrderCard,
    checked: Boolean?,
    onClick: () -> Unit
) {
    ElevatedCard(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (checked != null) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = { onClick() }
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = card.displayTitle,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildList {
                    if (card.date.isNotBlank()) add(card.date) else add("Без даты")
                    if (card.name.isNotBlank() && card.name != card.displayTitle) add(card.name)
                    if (card.versionCount > 1) add("Версий: ${card.versionCount}")
                }.joinToString(" · ")
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun FolderNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    val trimmed = name.trim()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Название") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(trimmed) },
                enabled = trimmed.isNotEmpty()
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        }
    )
}

@Composable
private fun MoveOrdersDialog(
    options: List<FolderPath>,
    count: Int,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onMove: (FolderPath) -> Unit
) {
    var filter by remember { mutableStateOf("") }
    var selectedKey by remember { mutableStateOf<String?>(null) }

    val filtered = remember(options, filter) {
        val folded = Core.fold(filter)
        if (folded.isEmpty()) options
        else options.filter { Core.fold(it.title).contains(folded) }
    }
    val selectedFolder = remember(options, selectedKey) {
        options.firstOrNull { it.key == selectedKey }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Куда переместить ($count)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (options.size > 5) {
                    SearchField(
                        value = filter,
                        onValueChange = { filter = it },
                        placeholder = "Поиск папки"
                    )
                }
                if (error != null) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (filtered.isEmpty()) {
                    Text(
                        text = "Нет подходящих папок. Сначала создайте целевую папку.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp)
                    ) {
                        items(filtered, key = { it.key }) { option ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = !busy) { selectedKey = option.key }
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = selectedKey == option.key,
                                    onClick = { if (!busy) selectedKey = option.key }
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = option.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { selectedFolder?.let(onMove) },
                enabled = !busy && selectedFolder != null
            ) {
                Text(if (busy) "Перемещаем..." else "Переместить ($count)")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text("Отмена")
            }
        }
    )
}

private data class DraftRowModel(
    val order: OrderCard,
    val key: EventKey,
    val kind: DraftKind,
    val badge: String,
    val preview: String,
    val updatedAt: Long
)

@Composable
fun DraftBrowser(
    store: ArchiveStore,
    refresh: Int,
    batchCount: Int,
    onShowBatch: () -> Unit,
    onOpenDraft: (EventKey, DraftKind) -> Unit,
    onChanged: () -> Unit,
    onMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var draftList by remember { mutableStateOf<DraftList?>(null) }
    var filterKind by rememberSaveable { mutableStateOf<DraftKind?>(null) }
    var deletingDraft by remember { mutableStateOf<DraftRowModel?>(null) }

    LaunchedEffect(refresh) {
        draftList = withContext(Dispatchers.IO) {
            runCatching { store.draftList() }.getOrElse { DraftList() }
        }
    }

    val allItems = remember(draftList) {
        val list = draftList ?: return@remember emptyList()
        buildList {
            for (item in list.edited) {
                add(
                    DraftRowModel(
                        order = item.order,
                        key = item.key,
                        kind = DraftKind.EDITED,
                        badge = DraftKind.EDITED.label,
                        preview = item.preview.ifBlank { "Редактируемый черновик" },
                        updatedAt = item.updatedAt
                    )
                )
            }
            for (item in list.manual) {
                add(
                    DraftRowModel(
                        order = item.order,
                        key = item.key,
                        kind = DraftKind.MANUAL,
                        badge = "${DraftKind.MANUAL.label} · ${item.paragraphs.size} абз.",
                        preview = item.preview.ifBlank { "Выбрано абзацев: ${item.paragraphs.size}" },
                        updatedAt = item.updatedAt
                    )
                )
            }
            for (item in list.structured) {
                add(
                    DraftRowModel(
                        order = item.order,
                        key = item.key,
                        kind = DraftKind.STRUCTURED,
                        badge = DraftKind.STRUCTURED.label,
                        preview = item.preview.ifBlank { "По пункту · абзац ${item.key.position + 1}" },
                        updatedAt = item.updatedAt
                    )
                )
            }
        }.sortedByDescending { it.updatedAt }
    }

    val filteredItems = remember(allItems, filterKind) {
        if (filterKind == null) allItems else allItems.filter { it.kind == filterKind }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (batchCount > 0) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Inventory2,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "Пакет выписок ($batchCount)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    FilledTonalButton(onClick = onShowBatch) {
                        Text("Открыть")
                    }
                }
            }
        }

        // Draft kind filter chips
        val counts = draftList ?: DraftList()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = filterKind == null,
                onClick = { filterKind = null },
                label = { Text("Все (${counts.totalCount})") }
            )
            FilterChip(
                selected = filterKind == DraftKind.EDITED,
                onClick = { filterKind = if (filterKind == DraftKind.EDITED) null else DraftKind.EDITED },
                label = { Text("${DraftKind.EDITED.label} (${counts.edited.size})") }
            )
            FilterChip(
                selected = filterKind == DraftKind.MANUAL,
                onClick = { filterKind = if (filterKind == DraftKind.MANUAL) null else DraftKind.MANUAL },
                label = { Text("${DraftKind.MANUAL.label} (${counts.manual.size})") }
            )
            FilterChip(
                selected = filterKind == DraftKind.STRUCTURED,
                onClick = { filterKind = if (filterKind == DraftKind.STRUCTURED) null else DraftKind.STRUCTURED },
                label = { Text("${DraftKind.STRUCTURED.label} (${counts.structured.size})") }
            )
        }

        if (draftList == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp))
            }
        } else if (filteredItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.TopCenter
            ) {
                EmptyStateCard(
                    icon = Icons.Rounded.Description,
                    title = "Выписки не найдены",
                    subtitle = if (filterKind != null) {
                        "В этой категории черновиков нет. Выберите «Все» или создайте выписку из приказа."
                    } else {
                        "Создайте выписку из приказа, чтобы продолжить работу с ней здесь."
                    }
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(
                    items = filteredItems,
                    key = { "${it.kind.name}:${it.key}" }
                ) { item ->
                    DraftCard(
                        item = item,
                        onOpen = { onOpenDraft(item.key, item.kind) },
                        onDelete = { deletingDraft = item }
                    )
                }
            }
        }
    }

    val pendingDelete = deletingDraft
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { deletingDraft = null },
            title = { Text("Удалить черновик выписки?") },
            text = {
                Text("Черновик «${pendingDelete.order.displayTitle}» (${pendingDelete.kind.label}) будет удалён. Исходный приказ в архиве останется.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        deletingDraft = null
                        scope.launch {
                            val res = runCatching {
                                withContext(Dispatchers.IO) {
                                    when (pendingDelete.kind) {
                                        DraftKind.EDITED -> store.deleteEditedDraft(pendingDelete.key)
                                        DraftKind.MANUAL -> store.deleteManualDraft(pendingDelete.key)
                                        DraftKind.STRUCTURED -> store.deleteRevisions(pendingDelete.key)
                                    }
                                }
                            }
                            res.onSuccess {
                                onChanged()
                                onMessage("Черновик удалён")
                            }.onFailure {
                                onMessage("Не удалось удалить черновик")
                            }
                        }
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
                TextButton(onClick = { deletingDraft = null }) {
                    Text("Отмена")
                }
            }
        )
    }
}

@Composable
private fun DraftCard(
    item: DraftRowModel,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val badgeContainer = when (item.kind) {
        DraftKind.EDITED -> MaterialTheme.colorScheme.primaryContainer
        DraftKind.MANUAL -> MaterialTheme.colorScheme.tertiaryContainer
        DraftKind.STRUCTURED -> MaterialTheme.colorScheme.secondaryContainer
    }
    val badgeContent = when (item.kind) {
        DraftKind.EDITED -> MaterialTheme.colorScheme.onPrimaryContainer
        DraftKind.MANUAL -> MaterialTheme.colorScheme.onTertiaryContainer
        DraftKind.STRUCTURED -> MaterialTheme.colorScheme.onSecondaryContainer
    }

    ElevatedCard(
        onClick = onOpen,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = item.order.displayTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = item.preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = badgeContainer
                    ) {
                        Text(
                            text = item.badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeContent,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    val ts = formatTimestamp(item.updatedAt)
                    if (ts.isNotBlank()) {
                        Text(
                            text = ts,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Удалить черновик",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun SearchHistoryDialog(
    history: List<RecentSearch>,
    onDismiss: () -> Unit,
    onClearAll: () -> Unit,
    onDeleteItem: (RecentSearch) -> Unit,
    onSelect: (RecentSearch) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.History, contentDescription = null) },
        title = { Text("История поиска") },
        text = {
            if (history.isEmpty()) {
                Text(
                    text = "Здесь появятся запросы, подтверждённые кнопкой поиска или открытием результата.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(
                        items = history,
                        key = { "${it.mode.name}:${it.query}" }
                    ) { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelect(entry) }
                                .padding(start = 8.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.query,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = entry.mode.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { onDeleteItem(entry) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Удалить запрос",
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Закрыть")
            }
        },
        dismissButton = {
            if (history.isNotEmpty()) {
                TextButton(
                    onClick = onClearAll,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("Очистить историю")
                }
            }
        }
    )
}

@Composable
internal fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    action: (@Composable () -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (action != null) {
                Spacer(Modifier.height(4.dp))
                action()
            }
        }
    }
}
