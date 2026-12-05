package org.orderarchive.pilot

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private data class PreviewRequest(
    val draft: Core.Draft,
    val suggestedBaseName: String,
    val canExport: Boolean,
    val editable: Boolean,
    val onEdit: (() -> Unit)?
)

private data class OpenedOrderState(
    val sourceId: String,
    val fragments: List<Fragment> = emptyList(),
    val initialMatchIndex: Int = -1
)

private fun JSONObject.readStringList(key: String): List<String>? {
    val array = optJSONArray(key) ?: return null
    return buildList {
        for (i in 0 until array.length()) {
            val s = array.optString(i, "")
            if (s.isNotEmpty()) add(s)
        }
    }
}

private fun JSONObject.readEventKeys(key: String): List<String> {
    val raw = readStringList(key) ?: return emptyList()
    return raw.filter { EventKey.readOrNull(it) != null }.distinct()
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ArchiveApp(
    runtime: ArchiveRuntime,
    onShareFile: (File, String, String) -> Boolean,
    onPrintPdf: (File, String) -> Boolean
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val initialState = remember { runtime.state() }

    val initialized by runtime.importer.initialized.collectAsState()
    val importProgress by runtime.importer.progress.collectAsState()
    val published by runtime.importer.published.collectAsState()
    val pendingExport by runtime.exports.pending.collectAsState()
    val exportWorking by runtime.exports.working.collectAsState()

    var tabName by rememberSaveable { mutableStateOf(initialState.optString("tab", ArchiveTab.ARCHIVE.name)) }
    val tab = remember(tabName) {
        runCatching { ArchiveTab.valueOf(tabName) }.getOrDefault(ArchiveTab.ARCHIVE)
    }

    var browserFolderJson by rememberSaveable {
        mutableStateOf(initialState.optString("browserPath").takeIf { it.isNotBlank() })
    }
    val browserFolder = remember(browserFolderJson) {
        browserFolderJson?.let(FolderPath::fromJson)
    }

    var searchFolderJson by rememberSaveable {
        mutableStateOf(initialState.optString("searchPath").takeIf { it.isNotBlank() })
    }
    val searchFolder = remember(searchFolderJson) {
        searchFolderJson?.let(FolderPath::fromJson)
    }

    var query by rememberSaveable { mutableStateOf(initialState.optString("query", "")) }
    var modeName by rememberSaveable { mutableStateOf(initialState.optString("mode", SearchMode.PEOPLE.name)) }
    val mode = remember(modeName) {
        runCatching { SearchMode.valueOf(modeName) }.getOrDefault(SearchMode.PEOPLE)
    }
    var sortName by rememberSaveable { mutableStateOf(initialState.optString("sort", SearchSort.NEWEST.name)) }
    val sort = remember(sortName) {
        runCatching { SearchSort.valueOf(sortName) }.getOrDefault(SearchSort.NEWEST)
    }

    var selectedFolders by remember {
        mutableStateOf(initialState.readStringList("folders")?.toSet())
    }
    var expandedFolders by remember {
        mutableStateOf(initialState.readStringList("expanded")?.toSet() ?: emptySet())
    }
    var selectedYears by remember {
        mutableStateOf(initialState.readStringList("years")?.toSet() ?: emptySet())
    }
    var batchKeys by remember {
        mutableStateOf(initialState.readEventKeys("chosen"))
    }
    var confirmedKeys by remember {
        mutableStateOf(initialState.readEventKeys("checked").toSet())
    }

    var searchHistory by remember { mutableStateOf(runtime.searchHistory()) }
    var verifierProfile by remember { mutableStateOf(runtime.verifierProfile()) }

    var refreshTick by remember { mutableIntStateOf(0) }
    var searchLimit by rememberSaveable { mutableIntStateOf(40) }
    var searchHits by remember { mutableStateOf<List<Hit>>(emptyList()) }
    var totalHits by remember { mutableIntStateOf(0) }
    var searching by remember { mutableStateOf(false) }
    var queryError by remember { mutableStateOf<String?>(null) }

    var folders by remember { mutableStateOf<List<FolderPath>>(emptyList()) }
    var folderCounts by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var availableYears by remember { mutableStateOf<List<String>>(emptyList()) }
    var draftCount by remember { mutableIntStateOf(0) }

    // UI dialogs / menus
    var showImportMenu by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showScopeDialog by remember { mutableStateOf(false) }
    var showYearsDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var showImportReport by remember { mutableStateOf(false) }
    var showVerifierDialog by remember { mutableStateOf(false) }
    var showBatchDialog by remember { mutableStateOf(false) }
    var confirmDiscardExport by remember { mutableStateOf(false) }

    var rebuildingIndex by remember { mutableStateOf(false) }
    var rebuildProgressText by remember { mutableStateOf("") }

    // Pending SAF pickers state
    var pendingImportDestinationJson by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingSaveExportId by rememberSaveable { mutableStateOf<String?>(null) }
    var exportBusy by remember { mutableStateOf(false) }

    // Order viewer & extract flow state
    var openedOrder by remember { mutableStateOf<OpenedOrderState?>(null) }
    var openedSource by remember { mutableStateOf<Source?>(null) }
    var loadingSource by remember { mutableStateOf(false) }

    var itemPickerState by remember { mutableStateOf<Pair<Source, List<Int>>?>(null) }
    var automaticEdit by remember { mutableStateOf<AutomaticEdit?>(null) }
    var manualEdit by remember { mutableStateOf<ManualEdit?>(null) }
    var structuredEvent by remember { mutableStateOf<ConfirmedEvent?>(null) }
    var previewRequest by remember { mutableStateOf<PreviewRequest?>(null) }
    var batchItems by remember { mutableStateOf<List<BatchItem>>(emptyList()) }

    fun showMessage(text: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(text)
        }
    }

    fun recordRecentQuery(rawQuery: String, searchMode: SearchMode) {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return
        if (runCatching { Search.parse(trimmed, searchMode) }.isFailure) return
        val folded = Core.fold(trimmed)
        val updated = (listOf(RecentSearch(searchMode, trimmed)) +
            searchHistory.filterNot { it.mode == searchMode && Core.fold(it.query) == folded }
            ).take(12)
        searchHistory = updated
        runtime.saveSearchHistory(updated)
    }

    // Persist workspace state
    LaunchedEffect(
        tabName,
        browserFolderJson,
        searchFolderJson,
        query,
        modeName,
        sortName,
        selectedFolders,
        expandedFolders,
        selectedYears,
        batchKeys,
        confirmedKeys
    ) {
        val obj = JSONObject()
            .put("tab", tabName)
            .put("browserPath", browserFolderJson ?: "")
            .put("searchPath", searchFolderJson ?: "")
            .put("query", query)
            .put("mode", modeName)
            .put("sort", sortName)
            .put("expanded", JSONArray(expandedFolders.toList()))
            .put("years", JSONArray(selectedYears.toList()))
            .put("chosen", JSONArray(batchKeys))
            .put("checked", JSONArray(confirmedKeys.toList()))
        if (selectedFolders != null) {
            obj.put("folders", JSONArray(selectedFolders!!.toList()))
        }
        runtime.saveState(obj)
    }

    // Activity result launchers
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showMessage("Уведомления импорта включены")
        }
    }

    val importTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri: Uri? = if (result.resultCode == Activity.RESULT_OK) result.data?.data else null
        if (uri != null) {
            runCatching {
                runtime.appContext.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            runtime.importer.add(tree = uri, files = emptyList())
            runtime.keepImportRunning()
        }
    }

    val importFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val dest = pendingImportDestinationJson?.let(FolderPath::fromJson) ?: FolderPath.loose
        pendingImportDestinationJson = null
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            val uris = buildList<Uri> {
                val clip = data.clipData
                if (clip != null) {
                    for (i in 0 until clip.itemCount) {
                        clip.getItemAt(i)?.uri?.let(::add)
                    }
                } else {
                    data.data?.let(::add)
                }
            }
            if (uris.isNotEmpty()) {
                uris.forEach { uri ->
                    runCatching {
                        runtime.appContext.contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                }
                runtime.importer.add(tree = null, files = uris, destination = dest)
                runtime.keepImportRunning()
                showScopeDialog = false
            }
        }
    }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val exportId = pendingSaveExportId
        pendingSaveExportId = null
        val uri = if (result.resultCode == Activity.RESULT_OK) result.data?.data else null
        if (uri != null && exportId != null) {
            exportBusy = true
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runtime.exports.save(exportId, uri)
                }
                exportBusy = false
                if (ok) {
                    showMessage("Файл сохранён")
                } else {
                    showMessage("Ошибка записи. Подготовленный файл можно сохранить снова.")
                }
            }
        }
    }

    fun launchImportTree() {
        if (importProgress.active) return
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
            importTreeLauncher.launch(intent)
        } catch (_: Exception) {
            showMessage("Системный выбор файлов недоступен")
        }
    }

    fun launchImportFiles(destination: FolderPath? = null) {
        if (importProgress.active) return
        try {
            pendingImportDestinationJson = destination?.json()
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            importFilesLauncher.launch(intent)
        } catch (_: Exception) {
            pendingImportDestinationJson = null
            showMessage("Системный выбор файлов недоступен")
        }
    }

    fun launchSaveExport(info: ExportInfo) {
        try {
            pendingSaveExportId = info.id
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(info.mime)
                .putExtra(Intent.EXTRA_TITLE, info.name)
                .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
            createDocumentLauncher.launch(intent)
        } catch (_: Exception) {
            pendingSaveExportId = null
            showMessage("Диалог сохранения недоступен. Подготовленный файл сохранён в приложении.")
        }
    }

    fun handleShareExport(info: ExportInfo) {
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                runtime.exports.shareFile(info)
            }
            if (file == null) {
                showMessage("Не удалось подготовить файл для отправки")
                return@launch
            }
            if (!onShareFile(file, info.mime, info.name)) {
                showMessage("Нет приложения для отправки файла")
            }
        }
    }

    fun configureNotifications() {
        val ctx = runtime.appContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            runCatching {
                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(intent)
            }
        }
    }

    // Load folders, counts, years, draft count whenever archive changes
    LaunchedEffect(initialized, published, refreshTick) {
        if (!initialized) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            val f = runCatching { runtime.store.folders() }.getOrElse { emptyList() }
            val c = runCatching { runtime.store.folderOrderCounts() }.getOrElse { emptyMap() }
            val y = runCatching { runtime.store.years() }.getOrElse { emptyList() }
            val d = runCatching { runtime.store.draftList().totalCount }.getOrDefault(0)
            Quad(f, c, y, d)
        }
        folders = loaded.first
        folderCounts = loaded.second
        availableYears = loaded.third
        draftCount = loaded.fourth
    }

    // Compute effective folder filter set for search
    val effectiveSearchFolders: Set<String>? = remember(searchFolder, selectedFolders, folders) {
        when {
            searchFolder != null -> {
                val matching = folders.filter { it.isIn(searchFolder) }.mapTo(linkedSetOf()) { it.key }
                matching.add(searchFolder.key)
                matching
            }
            selectedFolders != null -> selectedFolders
            else -> null
        }
    }

    // Parse query & run search with gentle debounce
    val parsedQueryResult = remember(query, mode) {
        runCatching { Search.parse(query, mode) }
    }

    LaunchedEffect(
        initialized,
        published,
        refreshTick,
        query,
        mode,
        sort,
        effectiveSearchFolders,
        selectedYears,
        searchLimit
    ) {
        if (!initialized) return@LaunchedEffect
        val parsed = parsedQueryResult.getOrNull()
        if (parsed == null) {
            queryError = parsedQueryResult.exceptionOrNull()?.message ?: "Некорректный запрос"
            searchHits = emptyList()
            totalHits = 0
            searching = false
            return@LaunchedEffect
        }
        queryError = null
        if (effectiveSearchFolders != null && effectiveSearchFolders.isEmpty()) {
            searchHits = emptyList()
            totalHits = 0
            searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(120)
        val page = runCatching {
            withContext(Dispatchers.IO) {
                runtime.store.searchPage(
                    query = query,
                    mode = mode,
                    sort = sort,
                    folders = effectiveSearchFolders,
                    years = selectedYears.takeIf { it.isNotEmpty() },
                    limit = searchLimit,
                    offset = 0
                )
            }
        }
        page.onSuccess { res ->
            searchHits = res.hits
            totalHits = res.total
        }.onFailure { err ->
            queryError = err.message ?: "Ошибка поиска"
            searchHits = emptyList()
            totalHits = 0
        }
        searching = false
    }

    // Load currently opened Source
    LaunchedEffect(openedOrder?.sourceId, refreshTick) {
        val target = openedOrder
        if (target == null) {
            openedSource = null
            loadingSource = false
            return@LaunchedEffect
        }
        loadingSource = true
        val loaded = withContext(Dispatchers.IO) {
            runCatching { runtime.store.source(target.sourceId) }.getOrNull()
        }
        openedSource = loaded
        loadingSource = false
        if (loaded == null) {
            openedOrder = null
            showMessage("Приказ отсутствует в архиве")
        }
    }

    // Load BatchItems when BatchExportDialog opens
    LaunchedEffect(showBatchDialog, batchKeys, confirmedKeys, refreshTick) {
        if (!showBatchDialog) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            val sourceCache = hashMapOf<String, Source?>()
            batchKeys.mapNotNull { rawKey ->
                val key = EventKey.readOrNull(rawKey) ?: return@mapNotNull null
                val src = sourceCache.getOrPut(key.source) {
                    runCatching { runtime.store.source(key.source) }.getOrNull()
                } ?: return@mapNotNull null
                val entry = src.order.entries.firstOrNull { it.anchor == key.position }
                    ?: return@mapNotNull null
                BatchItem(
                    event = ConfirmedEvent(key = key, source = src, entry = entry),
                    confirmed = rawKey in confirmedKeys
                )
            }
        }
        batchItems = loaded
    }

    // Extract workflow launchers
    fun startManualForSource(source: Source, anchor: Int?, initialSelection: List<Int>? = null) {
        scope.launch {
            val keyPos = anchor ?: initialSelection?.firstOrNull() ?: 0
            val key = EventKey(source.card.id, keyPos)
            val savedSelection = initialSelection ?: withContext(Dispatchers.IO) {
                runCatching { runtime.store.manualDraft(key) }.getOrNull()
            }.orEmpty()
            val seed = when {
                savedSelection.isNotEmpty() -> savedSelection
                anchor != null && anchor in source.order.paragraphs.indices -> listOf(anchor)
                else -> emptyList()
            }
            manualEdit = ManualEdit(key = key, source = source, selection = seed)
        }
    }

    fun startAutomaticForSource(
        source: Source,
        anchor: Int? = null,
        selection: List<Int>? = null,
        fromSelection: Boolean = false
    ) {
        scope.launch {
            val draft = runCatching {
                withContext(Dispatchers.IO) {
                    prepareAutomaticDraft(
                        source = source,
                        store = runtime.store,
                        verifier = verifierProfile,
                        anchor = anchor,
                        selection = selection
                    )
                }
            }
            draft.onSuccess { autoDraft ->
                if (!fromSelection && anchor == null && selection == null && autoDraft.options.size > 1) {
                    itemPickerState = source to autoDraft.options
                } else {
                    automaticEdit = AutomaticEdit(
                        request = "${source.card.id}:${anchor ?: -1}:${System.currentTimeMillis()}",
                        fromSelection = fromSelection,
                        source = source,
                        draft = autoDraft
                    )
                }
            }.onFailure { err ->
                showMessage(err.message ?: "Не удалось подготовить черновик")
            }
        }
    }

    fun startAutomaticByCard(card: OrderCard, anchor: Int? = null) {
        scope.launch {
            val source = withContext(Dispatchers.IO) {
                runCatching { runtime.store.source(card.id) }.getOrNull()
            }
            if (source == null) {
                showMessage("Приказ отсутствует в архиве")
                return@launch
            }
            startAutomaticForSource(source = source, anchor = anchor)
        }
    }

    fun openStructured(source: Source, entry: Core.Entry) {
        val key = EventKey(source.card.id, entry.anchor)
        structuredEvent = ConfirmedEvent(key = key, source = source, entry = entry)
    }

    fun openSavedDraft(key: EventKey, kind: DraftKind) {
        scope.launch {
            val source = withContext(Dispatchers.IO) {
                runCatching { runtime.store.source(key.source) }.getOrNull()
            }
            if (source == null) {
                showMessage("Приказ отсутствует в архиве")
                return@launch
            }
            when (kind) {
                DraftKind.EDITED -> startAutomaticForSource(source = source, anchor = key.position)
                DraftKind.MANUAL -> startManualForSource(source = source, anchor = key.position)
                DraftKind.STRUCTURED -> {
                    val entry = source.order.entries.firstOrNull { it.anchor == key.position }
                    if (entry != null) {
                        openStructured(source, entry)
                    } else {
                        startManualForSource(source = source, anchor = key.position)
                    }
                }
            }
        }
    }

    fun exportBatchZip(format: BatchFormat, items: List<BatchItem>) {
        if (exportBusy || exportWorking || items.isEmpty()) return
        exportBusy = true
        scope.launch {
            val dateStamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val zipName = "выписки_$dateStamp.zip"
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    var batchResult: BatchResult? = null
                    val info = runtime.exports.prepare(zipName, "application/zip") { out ->
                        batchResult = BatchExport.write(
                            items = items,
                            store = runtime.store,
                            verifier = verifierProfile,
                            format = format,
                            output = out
                        )
                    }
                    info to batchResult
                }
            }
            exportBusy = false
            result.onSuccess { (info, batchRes) ->
                showBatchDialog = false
                if (batchRes != null && batchRes.written == 0) {
                    showMessage("Нет готовых выписок для экспорта")
                } else {
                    launchSaveExport(info)
                }
            }.onFailure { err ->
                showMessage(err.message ?: "Не удалось подготовить файл. Проверьте свободное место.")
            }
        }
    }

    // System back button navigation
    BackHandler(
        enabled = (tab == ArchiveTab.FOLDERS && browserFolder != null) ||
            tab != ArchiveTab.ARCHIVE ||
            searchFolder != null
    ) {
        when {
            tab == ArchiveTab.FOLDERS && browserFolder != null -> {
                browserFolderJson = browserFolder.parent?.json()
            }
            tab != ArchiveTab.ARCHIVE -> {
                tabName = ArchiveTab.ARCHIVE.name
            }
            searchFolder != null -> {
                searchFolderJson = null
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                title = {
                    Text(
                        text = when (tab) {
                            ArchiveTab.ARCHIVE -> "Выписки"
                            ArchiveTab.FOLDERS -> "Папки"
                            ArchiveTab.DRAFTS -> "Мои выписки"
                        },
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    if (batchKeys.isNotEmpty()) {
                        IconButton(onClick = { showBatchDialog = true }) {
                            BadgedBox(
                                badge = {
                                    Badge { Text(batchKeys.size.toString()) }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Inventory2,
                                    contentDescription = "Пакет выписок"
                                )
                            }
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { showImportMenu = true },
                            enabled = !importProgress.active
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Добавить приказы"
                            )
                        }
                        DropdownMenu(
                            expanded = showImportMenu,
                            onDismissRequest = { showImportMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Добавить папку") },
                                leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null) },
                                onClick = {
                                    showImportMenu = false
                                    launchImportTree()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Добавить файлы") },
                                leadingIcon = { Icon(Icons.Rounded.UploadFile, contentDescription = null) },
                                onClick = {
                                    showImportMenu = false
                                    launchImportFiles(if (tab == ArchiveTab.FOLDERS) browserFolder else null)
                                }
                            )
                        }
                    }

                    Box {
                        IconButton(onClick = { showOverflowMenu = true }) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Ещё"
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Заверяющий по умолчанию") },
                                leadingIcon = { Icon(Icons.Rounded.Badge, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    showVerifierDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("История поиска") },
                                leadingIcon = { Icon(Icons.Rounded.History, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    showHistoryDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Уведомления импорта") },
                                leadingIcon = { Icon(Icons.Rounded.Notifications, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    configureNotifications()
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Перестроить индекс") },
                                leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                                enabled = !rebuildingIndex && !importProgress.active,
                                onClick = {
                                    showOverflowMenu = false
                                    rebuildingIndex = true
                                    rebuildProgressText = "Подготовка..."
                                    scope.launch {
                                        val res = runCatching {
                                            withContext(Dispatchers.IO) {
                                                runtime.store.rebuildIndex { done, total ->
                                                    rebuildProgressText = if (total > 0) "$done из $total" else "$done"
                                                }
                                            }
                                        }
                                        rebuildingIndex = false
                                        res.onSuccess {
                                            refreshTick++
                                            showMessage("Индекс перестроен")
                                        }.onFailure {
                                            showMessage("Ошибка перестроения индекса")
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            ArchiveNavigation(
                tab = tab,
                draftCount = draftCount,
                onSelect = { next -> tabName = next.name }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Rebuilding index banner
            AnimatedVisibility(visible = rebuildingIndex) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Перестроение индекса · $rebuildProgressText",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            // Dismissible Import Status Banner
            if (importProgress.status != "idle") {
                ImportStatusBanner(
                    progress = importProgress,
                    onCancel = { runtime.importer.cancel() },
                    onRetry = {
                        runtime.importer.retry()
                        runtime.keepImportRunning()
                    },
                    onShowReport = { showImportReport = true },
                    onDismiss = { runtime.importer.dismissFinished() }
                )
            }

            // Pending export banner (if user backed out of SAF save dialog)
            val pending = pendingExport
            if (pending != null) {
                PendingExportBanner(
                    info = pending,
                    busy = exportBusy || exportWorking,
                    onSave = { launchSaveExport(pending) },
                    onShare = { handleShareExport(pending) },
                    onDiscard = { confirmDiscardExport = true }
                )
            }

            // Main tab body
            Box(modifier = Modifier.weight(1f)) {
                when (tab) {
                    ArchiveTab.ARCHIVE -> {
                        ArchiveSearchScreen(
                            query = query,
                            onQueryChange = {
                                query = it
                                searchLimit = 40
                            },
                            onSearchSubmit = { recordRecentQuery(query, mode) },
                            queryError = queryError,
                            mode = mode,
                            onModeChange = {
                                modeName = it.name
                                searchLimit = 40
                            },
                            sort = sort,
                            showSortMenu = showSortMenu,
                            onToggleSortMenu = { showSortMenu = it },
                            onSortChange = {
                                sortName = it.name
                                searchLimit = 40
                            },
                            searchFolder = searchFolder,
                            selectedFolders = selectedFolders,
                            selectedYears = selectedYears,
                            batchCount = batchKeys.size,
                            searchHistory = searchHistory,
                            onOpenScope = { showScopeDialog = true },
                            onOpenYears = { showYearsDialog = true },
                            onOpenHistory = { showHistoryDialog = true },
                            onOpenBatch = { showBatchDialog = true },
                            onClearScope = {
                                searchFolderJson = null
                                selectedFolders = null
                            },
                            onRemoveYear = { year -> selectedYears = selectedYears - year },
                            onResetSort = { sortName = SearchSort.NEWEST.name },
                            onResetAllFilters = {
                                searchFolderJson = null
                                selectedFolders = null
                                selectedYears = emptySet()
                                sortName = SearchSort.NEWEST.name
                            },
                            onApplyRecent = { recent ->
                                modeName = recent.mode.name
                                query = recent.query
                                searchLimit = 40
                            },
                            initialized = initialized,
                            searching = searching,
                            hasAnyOrders = folders.isNotEmpty(),
                            hits = searchHits,
                            totalHits = totalHits,
                            onLoadMore = { searchLimit += 40 },
                            onOpenHit = { hit, fragment ->
                                recordRecentQuery(query, mode)
                                val idx = if (fragment != null) {
                                    hit.fragments.indexOfFirst { it.position == fragment.position }.coerceAtLeast(0)
                                } else if (hit.fragments.isNotEmpty()) {
                                    0
                                } else {
                                    -1
                                }
                                openedOrder = OpenedOrderState(
                                    sourceId = hit.card.id,
                                    fragments = hit.fragments,
                                    initialMatchIndex = idx
                                )
                            },
                            onExtractHit = { hit, fragment ->
                                recordRecentQuery(query, mode)
                                startAutomaticByCard(hit.card, anchor = fragment?.position)
                            },
                            onImportTree = ::launchImportTree,
                            onImportFiles = { launchImportFiles(null) }
                        )
                    }

                    ArchiveTab.FOLDERS -> {
                        FolderBrowser(
                            store = runtime.store,
                            paths = folders,
                            counts = folderCounts,
                            folder = browserFolder,
                            refresh = refreshTick + published.toInt(),
                            importing = importProgress.active,
                            onOpenFolder = { next -> browserFolderJson = next?.json() },
                            onImportFiles = { target -> launchImportFiles(target) },
                            onImportTree = ::launchImportTree,
                            onSearchInFolder = { target ->
                                searchFolderJson = target.json()
                                selectedFolders = null
                                tabName = ArchiveTab.ARCHIVE.name
                            },
                            onOpenOrder = { card ->
                                openedOrder = OpenedOrderState(sourceId = card.id)
                            },
                            onChanged = {
                                refreshTick++
                                runtime.importer.notifyPublished()
                            },
                            onMessage = ::showMessage
                        )
                    }

                    ArchiveTab.DRAFTS -> {
                        DraftBrowser(
                            store = runtime.store,
                            refresh = refreshTick + published.toInt(),
                            batchCount = batchKeys.size,
                            onShowBatch = { showBatchDialog = true },
                            onOpenDraft = ::openSavedDraft,
                            onChanged = { refreshTick++ },
                            onMessage = ::showMessage
                        )
                    }
                }
            }
        }
    }

    // Scope Dialog
    if (showScopeDialog) {
        val tree = remember(folders) { runtime.store.scopeTree(folders) }
        val allKeys = remember(tree) { tree.allFolderKeys() }
        FullDialog(
            title = "Область поиска",
            subtitle = if (selectedFolders == null) "Весь архив" else "Выбрано папок: ${selectedFolders!!.size}",
            onDismiss = { showScopeDialog = false }
        ) {
            ScopePanel(
                tree = tree,
                selected = selectedFolders,
                expanded = expandedFolders,
                counts = folderCounts,
                onToggleExpand = { key ->
                    val toggleKey = if (key == "root") "closed-root" else key
                    expandedFolders = if (toggleKey in expandedFolders) {
                        expandedFolders - toggleKey
                    } else {
                        expandedFolders + toggleKey
                    }
                },
                onSelectAll = {
                    searchFolderJson = null
                    selectedFolders = null
                },
                onClearAll = {
                    searchFolderJson = null
                    selectedFolders = emptySet()
                },
                onToggleNode = { node ->
                    searchFolderJson = null
                    val nodeKeys = node.allFolderKeys()
                    val current = selectedFolders ?: allKeys
                    val allNodeSelected = nodeKeys.isNotEmpty() && nodeKeys.all { it in current }
                    val next = if (allNodeSelected) current - nodeKeys else current + nodeKeys
                    selectedFolders = if (next.containsAll(allKeys)) null else next
                },
                onAddFilesToFolder = { path -> launchImportFiles(path) }
            )
        }
    }

    // Years Dialog
    if (showYearsDialog) {
        YearsFilterDialog(
            availableYears = availableYears,
            selectedYears = selectedYears,
            onToggleYear = { year ->
                selectedYears = if (year in selectedYears) selectedYears - year else selectedYears + year
            },
            onClearAll = { selectedYears = emptySet() },
            onDismiss = { showYearsDialog = false }
        )
    }

    // Search History Dialog
    if (showHistoryDialog) {
        SearchHistoryDialog(
            history = searchHistory,
            onDismiss = { showHistoryDialog = false },
            onClearAll = {
                searchHistory = emptyList()
                runtime.saveSearchHistory(emptyList())
                showHistoryDialog = false
            },
            onDeleteItem = { target ->
                val updated = searchHistory.filterNot {
                    it.mode == target.mode && it.query == target.query
                }
                searchHistory = updated
                runtime.saveSearchHistory(updated)
            },
            onSelect = { item ->
                modeName = item.mode.name
                query = item.query
                searchLimit = 40
                showHistoryDialog = false
                tabName = ArchiveTab.ARCHIVE.name
            }
        )
    }

    // Import Report Dialog with FilterChips
    if (showImportReport) {
        ImportReportDialog(
            progress = importProgress,
            importer = runtime.importer,
            onRetry = {
                showImportReport = false
                runtime.importer.retry()
                runtime.keepImportRunning()
            },
            onDismiss = { showImportReport = false }
        )
    }

    // Verifier Profile Dialog
    if (showVerifierDialog) {
        VerifierProfileDialog(
            initial = verifierProfile,
            onDismiss = { showVerifierDialog = false },
            onSave = { updated ->
                verifierProfile = updated
                runtime.saveVerifierProfile(updated)
                showVerifierDialog = false
                showMessage("Данные заверяющего сохранены")
            }
        )
    }

    // Discard pending export confirmation
    if (confirmDiscardExport && pendingExport != null) {
        val toDiscard = pendingExport!!
        AlertDialog(
            onDismissRequest = { confirmDiscardExport = false },
            title = { Text("Убрать подготовленный файл?") },
            text = {
                Text("Временная копия будет удалена. Приказ и сохранённые версии останутся в архиве.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDiscardExport = false
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                runtime.exports.discard(toDiscard.id)
                            }
                            if (!ok) {
                                showMessage("Не удалось убрать подготовленный файл")
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Убрать")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscardExport = false }) {
                    Text("Отмена")
                }
            }
        )
    }

    // Opened Order FullDialog (SourcePanel)
    val currentOpened = openedOrder
    val currentSource = openedSource
    if (currentOpened != null) {
        FullDialog(
            title = currentSource?.card?.displayTitle ?: "Приказ",
            subtitle = currentSource?.card?.date?.takeIf { it.isNotBlank() },
            onDismiss = { openedOrder = null }
        ) {
            if (loadingSource || currentSource == null) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else {
                SourcePanel(
                    source = currentSource,
                    fragments = currentOpened.fragments,
                    initialMatchIndex = currentOpened.initialMatchIndex,
                    highlightQuery = parsedQueryResult.getOrNull(),
                    highlightMode = mode,
                    onAutomatic = { anchor -> startAutomaticForSource(currentSource, anchor = anchor) },
                    onManual = { anchor -> startManualForSource(currentSource, anchor = anchor) },
                    onStructured = { entry -> openStructured(currentSource, entry) },
                    onRemove = {
                        val removeId = currentSource.card.id
                        scope.launch {
                            val ok = runCatching {
                                withContext(Dispatchers.IO) {
                                    runtime.store.remove(removeId)
                                }
                            }.isSuccess
                            if (ok) {
                                openedOrder = null
                                batchKeys = batchKeys.filterNot { EventKey.readOrNull(it)?.source == removeId }
                                confirmedKeys = confirmedKeys.filterNotTo(linkedSetOf()) {
                                    EventKey.readOrNull(it)?.source == removeId
                                }
                                refreshTick++
                                runtime.importer.notifyPublished()
                                showMessage("Локальная копия удалена")
                            } else {
                                showMessage("Не удалось удалить локальную копию")
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }

    // Agent D: AutomaticItemPicker
    val picker = itemPickerState
    if (picker != null) {
        AutomaticItemPicker(
            source = picker.first,
            options = picker.second,
            onSelect = { chosenPos ->
                itemPickerState = null
                startAutomaticForSource(source = picker.first, anchor = chosenPos)
            },
            onManual = {
                itemPickerState = null
                startManualForSource(source = picker.first, anchor = null)
            },
            onDismiss = { itemPickerState = null }
        )
    }

    // Agent D: AutomaticExtractDialog
    val currentAuto = automaticEdit
    if (currentAuto != null) {
        AutomaticExtractDialog(
            edit = currentAuto,
            runtime = runtime,
            onOpenManual = { selection ->
                automaticEdit = null
                startManualForSource(
                    source = currentAuto.source,
                    anchor = selection.firstOrNull() ?: currentAuto.draft.key.position,
                    initialSelection = selection
                )
            },
            onPreview = { coreDraft, baseName ->
                previewRequest = PreviewRequest(
                    draft = coreDraft,
                    suggestedBaseName = baseName,
                    canExport = true,
                    editable = true,
                    onEdit = { previewRequest = null }
                )
            },
            onSaved = { refreshTick++ },
            onDismiss = { automaticEdit = null }
        )
    }

    // Agent D: ManualExtractDialog
    val currentManual = manualEdit
    if (currentManual != null) {
        ManualExtractDialog(
            edit = currentManual,
            runtime = runtime,
            onOpenEditor = { selection ->
                manualEdit = null
                startAutomaticForSource(
                    source = currentManual.source,
                    anchor = selection.firstOrNull(),
                    selection = selection,
                    fromSelection = true
                )
            },
            onPreview = { coreDraft, baseName ->
                previewRequest = PreviewRequest(
                    draft = coreDraft,
                    suggestedBaseName = baseName,
                    canExport = true,
                    editable = true,
                    onEdit = { previewRequest = null }
                )
            },
            onSaved = { refreshTick++ },
            onDismiss = { manualEdit = null }
        )
    }

    // Agent D: ExtractEditorDialog
    val currentStructured = structuredEvent
    if (currentStructured != null) {
        val keyStr = currentStructured.key.toString()
        ExtractEditorDialog(
            event = currentStructured,
            runtime = runtime,
            confirmed = keyStr in confirmedKeys,
            inBatch = keyStr in batchKeys,
            onToggleConfirmed = { checked ->
                confirmedKeys = if (checked) confirmedKeys + keyStr else confirmedKeys - keyStr
            },
            onToggleBatch = { include ->
                if (include) {
                    if (keyStr !in batchKeys) batchKeys = batchKeys + keyStr
                } else {
                    batchKeys = batchKeys - keyStr
                    confirmedKeys = confirmedKeys - keyStr
                }
            },
            onOpenManual = {
                structuredEvent = null
                startManualForSource(
                    source = currentStructured.source,
                    anchor = currentStructured.entry.anchor
                )
            },
            onPreview = { coreDraft, baseName, canExport ->
                previewRequest = PreviewRequest(
                    draft = coreDraft,
                    suggestedBaseName = baseName,
                    canExport = canExport,
                    editable = true,
                    onEdit = { previewRequest = null }
                )
            },
            onSaved = { refreshTick++ },
            onDismiss = { structuredEvent = null }
        )
    }

    // Agent D: ExtractPreviewDialog
    val currentPreview = previewRequest
    if (currentPreview != null) {
        ExtractPreviewDialog(
            draft = currentPreview.draft,
            suggestedBaseName = currentPreview.suggestedBaseName,
            canExport = currentPreview.canExport,
            editable = currentPreview.editable,
            runtime = runtime,
            onSaveFile = { info -> launchSaveExport(info) },
            onShareFile = { info -> handleShareExport(info) },
            onPrintPdf = { file, jobName ->
                if (!onPrintPdf(file, jobName)) {
                    showMessage("Не удалось запустить печать")
                }
            },
            onEdit = currentPreview.onEdit,
            onDismiss = { previewRequest = null }
        )
    }

    // Agent D: BatchExportDialog
    if (showBatchDialog) {
        BatchExportDialog(
            items = batchItems,
            runtime = runtime,
            onInspect = { event ->
                showBatchDialog = false
                structuredEvent = event
            },
            onRemove = { key ->
                val ks = key.toString()
                batchKeys = batchKeys - ks
                confirmedKeys = confirmedKeys - ks
            },
            onExportZip = ::exportBatchZip,
            onDismiss = { showBatchDialog = false }
        )
    }
}

private data class Quad<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ArchiveSearchScreen(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    queryError: String?,
    mode: SearchMode,
    onModeChange: (SearchMode) -> Unit,
    sort: SearchSort,
    showSortMenu: Boolean,
    onToggleSortMenu: (Boolean) -> Unit,
    onSortChange: (SearchSort) -> Unit,
    searchFolder: FolderPath?,
    selectedFolders: Set<String>?,
    selectedYears: Set<String>,
    batchCount: Int,
    searchHistory: List<RecentSearch>,
    onOpenScope: () -> Unit,
    onOpenYears: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenBatch: () -> Unit,
    onClearScope: () -> Unit,
    onRemoveYear: (String) -> Unit,
    onResetSort: () -> Unit,
    onResetAllFilters: () -> Unit,
    onApplyRecent: (RecentSearch) -> Unit,
    initialized: Boolean,
    searching: Boolean,
    hasAnyOrders: Boolean,
    hits: List<Hit>,
    totalHits: Int,
    onLoadMore: () -> Unit,
    onOpenHit: (Hit, Fragment?) -> Unit,
    onExtractHit: (Hit, Fragment?) -> Unit,
    onImportTree: () -> Unit,
    onImportFiles: () -> Unit
) {
    val placeholder = when (mode) {
        SearchMode.PEOPLE -> "Фамилия, имя или инициалы..."
        SearchMode.ORDERS -> "Номер приказа, дата или имя файла..."
        SearchMode.TEXT -> "Поиск по тексту приказов..."
    }

    val hasScopeFilter = searchFolder != null || selectedFolders != null
    val hasYearFilter = selectedYears.isNotEmpty()
    val hasCustomSort = sort != SearchSort.NEWEST
    val activeFilterCount = (if (hasScopeFilter) 1 else 0) +
        selectedYears.size +
        (if (hasCustomSort) 1 else 0)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Search box
        SearchField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = placeholder,
            onSearch = onSearchSubmit
        )

        if (queryError != null) {
            Text(
                text = queryError,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        // Mode segmented selector
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SearchMode.entries.forEachIndexed { idx, entry ->
                SegmentedButton(
                    selected = mode == entry,
                    onClick = { onModeChange(entry) },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = idx,
                        count = SearchMode.entries.size
                    )
                ) {
                    Text(
                        text = entry.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        // Compact filter toolbar row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = hasScopeFilter,
                onClick = onOpenScope,
                label = {
                    val label = when {
                        searchFolder != null -> "Папка: ${searchFolder.name}"
                        selectedFolders != null -> "Папки (${selectedFolders.size})"
                        else -> "Папки"
                    }
                    Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            )

            FilterChip(
                selected = hasYearFilter,
                onClick = onOpenYears,
                label = {
                    val label = if (selectedYears.isEmpty()) "Годы" else "Годы (${selectedYears.size})"
                    Text(label)
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.CalendarMonth,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            )

            Box {
                FilterChip(
                    selected = hasCustomSort,
                    onClick = { onToggleSortMenu(true) },
                    label = { Text(sort.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Sort,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
                DropdownMenu(
                    expanded = showSortMenu,
                    onDismissRequest = { onToggleSortMenu(false) }
                ) {
                    SearchSort.entries.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = option.label,
                                    fontWeight = if (option == sort) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (option == sort) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            onClick = {
                                onToggleSortMenu(false)
                                onSortChange(option)
                            }
                        )
                    }
                }
            }

            if (searchHistory.isNotEmpty()) {
                IconButton(
                    onClick = onOpenHistory,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = "История поиска",
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Active removable filter chips
        if (activeFilterCount > 0 || batchCount > 0) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (searchFolder != null) {
                    InputChip(
                        selected = true,
                        onClick = onClearScope,
                        label = { Text("Папка: ${searchFolder.name}") },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Сбросить папку",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                } else if (selectedFolders != null) {
                    InputChip(
                        selected = true,
                        onClick = onClearScope,
                        label = { Text("Папки: ${selectedFolders.size}") },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Сбросить область",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }

                selectedYears.sortedDescending().forEach { year ->
                    InputChip(
                        selected = true,
                        onClick = { onRemoveYear(year) },
                        label = { Text(year.ifBlank { "Без даты" }) },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Убрать год",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }

                if (hasCustomSort) {
                    InputChip(
                        selected = true,
                        onClick = onResetSort,
                        label = { Text(sort.label) },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Сбросить сортировку",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }

                if (batchCount > 0) {
                    InputChip(
                        selected = false,
                        onClick = onOpenBatch,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Inventory2,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text("Пакет ($batchCount)") }
                    )
                }

                if (activeFilterCount >= 2) {
                    TextButton(
                        onClick = onResetAllFilters,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text("Сбросить фильтры", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        // Inline recent search suggestion chips when query is empty
        if (query.isBlank() && searchHistory.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                searchHistory.take(6).forEach { recent ->
                    SuggestionChip(
                        onClick = { onApplyRecent(recent) },
                        label = {
                            Text(
                                text = recent.query,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }
        }

        // Status / count row
        if (initialized && hasAnyOrders && queryError == null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Приказов найдено: $totalHits",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (searching) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                }
            }
        }

        // Results list or empty states
        if (!initialized) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else if (!hasAnyOrders) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.TopCenter
            ) {
                EmptyStateCard(
                    icon = Icons.Rounded.UploadFile,
                    title = "Архив пока пуст",
                    subtitle = "Импортируйте приказы в формате DOC или DOCX, чтобы искать людей, приказы и создавать выписки.",
                    action = {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onImportTree) {
                                Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Добавить папку")
                            }
                            OutlinedButton(onClick = onImportFiles) {
                                Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Файлы")
                            }
                        }
                    }
                )
            }
        } else if (selectedFolders != null && selectedFolders.isEmpty() && searchFolder == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.TopCenter
            ) {
                EmptyStateCard(
                    icon = Icons.Rounded.FilterList,
                    title = "Выберите папки для поиска",
                    subtitle = "Сейчас не выбрано ни одной папки в области поиска.",
                    action = {
                        FilledTonalButton(onClick = onClearScope) {
                            Text("Выбрать весь архив")
                        }
                    }
                )
            }
        } else if (!searching && hits.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.TopCenter
            ) {
                EmptyStateCard(
                    icon = Icons.Rounded.SearchOff,
                    title = if (query.isNotBlank()) "Совпадений не найдено" else "В выбранной области нет приказов",
                    subtitle = if (activeFilterCount > 0) {
                        "Попробуйте ослабить фильтры или изменить запрос."
                    } else {
                        "Проверьте запрос или переключите режим поиска (Люди / Приказы / Весь текст)."
                    },
                    action = if (activeFilterCount > 0) {
                        {
                            OutlinedButton(onClick = onResetAllFilters) {
                                Text("Сбросить фильтры")
                            }
                        }
                    } else null
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(
                    items = hits,
                    key = { it.card.id }
                ) { hit ->
                    ResultCard(
                        hit = hit,
                        onOpen = { fragment -> onOpenHit(hit, fragment) },
                        onExtract = { fragment -> onExtractHit(hit, fragment) }
                    )
                }

                if (hits.size < totalHits) {
                    item(key = "load_more_hits") {
                        val remaining = (totalHits - hits.size).coerceAtLeast(0)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            OutlinedButton(onClick = onLoadMore) {
                                Text("Показать ещё ($remaining)")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResultCard(
    hit: Hit,
    onOpen: (Fragment?) -> Unit,
    onExtract: (Fragment?) -> Unit
) {
    val isDark = isSystemInDarkTheme()
    var expandedFragments by rememberSaveable(hit.card.id) { mutableStateOf(false) }
    val visibleFragments = if (expandedFragments) hit.fragments else hit.fragments.take(2)
    val hiddenCount = (hit.fragments.size - visibleFragments.size).coerceAtLeast(0)

    ElevatedCard(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Title
            Text(
                text = hit.card.displayTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { onOpen(hit.fragments.firstOrNull()) }
            )

            // Metadata badges
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                MetadataPill(
                    text = hit.card.date.ifBlank { "Без даты" },
                    emphasized = hit.card.date.isNotBlank()
                )
                if (hit.card.name.isNotBlank() && hit.card.name != hit.card.displayTitle) {
                    MetadataPill(text = hit.card.name, emphasized = false)
                }
                if (hit.card.versionCount > 1) {
                    MetadataPill(text = "Версий: ${hit.card.versionCount}", emphasized = false)
                }
                if (hit.card.searchOnly) {
                    MetadataPill(text = "Только поиск", emphasized = false)
                }
            }

            // Tappable snippet cards with left accent bar
            if (visibleFragments.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    visibleFragments.forEach { fragment ->
                        val snippet = remember(fragment) { Search.snippet(fragment, 210) }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onOpen(fragment) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                                Text(
                                    text = markedText(snippet.text, snippet.marks, isDark),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    if (hit.fragments.size > 2) {
                        TextButton(
                            onClick = { expandedFragments = !expandedFragments },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                        ) {
                            Icon(
                                imageVector = if (expandedFragments) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (expandedFragments) {
                                    "Свернуть совпадения"
                                } else {
                                    "Ещё совпадения ($hiddenCount)"
                                },
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }

            // Compact icon + label action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = { onExtract(hit.fragments.firstOrNull()) },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Выписка", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = { onOpen(hit.fragments.firstOrNull()) },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Открыть", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun MetadataPill(text: String, emphasized: Boolean) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (emphasized) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        }
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (emphasized) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

private fun importStatusTitle(progress: ImportProgress): String = when (progress.status) {
    "inventory" -> "Ищем файлы · найдено ${progress.discovered}"
    "running" -> "Добавляем и индексируем · ${progress.done} из ${progress.total}"
    "done" -> if (progress.errors > 0) "Импорт завершён с ошибками" else "Импорт завершён"
    "cancelled" -> "Импорт остановлен"
    "error" -> "Ошибка импорта"
    else -> "Импорт"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImportStatusBanner(
    progress: ImportProgress,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onShowReport: () -> Unit,
    onDismiss: () -> Unit
) {
    val containerColor = when {
        progress.status == "error" || (progress.status == "done" && progress.errors > 0) ->
            MaterialTheme.colorScheme.errorContainer
        progress.active -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = when {
        progress.status == "error" || (progress.status == "done" && progress.errors > 0) ->
            MaterialTheme.colorScheme.onErrorContainer
        progress.active -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    val leadingIcon = when {
        progress.status == "error" -> Icons.Rounded.ErrorOutline
        progress.status == "done" && progress.errors > 0 -> Icons.Rounded.WarningAmber
        progress.status == "done" -> Icons.Rounded.CheckCircle
        progress.status == "cancelled" -> Icons.Rounded.Cancel
        else -> Icons.Rounded.UploadFile
    }

    Surface(
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = importStatusTitle(progress),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val details = buildList {
                        add("Добавлено ${progress.added}")
                        if (progress.skipped > 0) add("пропущено ${progress.skipped}")
                        if (progress.errors > 0) add("ошибок ${progress.errors}")
                        if (!progress.active) {
                            progress.finishedTime()?.let { add("в $it") }
                        }
                    }.joinToString(" · ")
                    Text(
                        text = details,
                        style = MaterialTheme.typography.labelSmall,
                        color = contentColor.copy(alpha = 0.85f)
                    )
                }
                if (!progress.active) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Скрыть",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (progress.active) {
                if (progress.total > 0) {
                    LinearProgressIndicator(
                        progress = { (progress.percent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                val subline = progress.eta() ?: progress.currentFile.takeIf { it.isNotBlank() }
                if (!subline.isNullOrBlank()) {
                    Text(
                        text = subline,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = contentColor.copy(alpha = 0.85f)
                    )
                }
            } else if (progress.message.isNotBlank()) {
                Text(
                    text = progress.message,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (progress.active) {
                    TextButton(
                        onClick = onCancel,
                        colors = ButtonDefaults.textButtonColors(contentColor = contentColor),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Icon(Icons.Rounded.Cancel, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Остановить")
                    }
                } else {
                    if (progress.jobId > 0L) {
                        TextButton(
                            onClick = onShowReport,
                            colors = ButtonDefaults.textButtonColors(contentColor = contentColor),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Icon(Icons.Rounded.Summarize, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Отчёт")
                        }
                    }
                    if (progress.errors > 0 || progress.status == "cancelled" || progress.status == "error") {
                        TextButton(
                            onClick = onRetry,
                            colors = ButtonDefaults.textButtonColors(contentColor = contentColor),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Повторить")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PendingExportBanner(
    info: ExportInfo,
    busy: Boolean,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onDiscard: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Description,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Подготовленный файл",
                    style = MaterialTheme.typography.labelSmall
                )
                Text(
                    text = info.name,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onSave, enabled = !busy, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.Save, contentDescription = "Сохранить")
            }
            IconButton(onClick = onShare, enabled = !busy, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.Share, contentDescription = "Поделиться")
            }
            IconButton(onClick = onDiscard, enabled = !busy, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Убрать")
            }
        }
    }
}

@Composable
private fun ImportReportDialog(
    progress: ImportProgress,
    importer: ImportQueue,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    var filter by rememberSaveable { mutableStateOf(ImportStatusFilter.ALL) }
    var rows by remember { mutableStateOf<List<ImportResult>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(progress.jobId, filter) {
        loading = true
        rows = withContext(Dispatchers.IO) {
            runCatching { importer.results(progress.jobId, filter, 500) }.getOrElse { emptyList() }
        }
        loading = false
    }

    FullDialog(
        title = "Отчёт импорта",
        subtitle = "Добавлено ${progress.added} · пропущено ${progress.skipped} · ошибок ${progress.errors}",
        onDismiss = onDismiss,
        actions = {
            if (progress.errors > 0 || progress.status == "cancelled") {
                TextButton(onClick = onRetry) {
                    Text("Повторить")
                }
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ImportStatusFilter.entries.forEach { option ->
                    val count = when (option) {
                        ImportStatusFilter.ALL -> progress.done
                        ImportStatusFilter.ERROR -> progress.errors
                        ImportStatusFilter.SKIPPED -> progress.skipped
                        ImportStatusFilter.ADDED -> progress.added
                    }
                    FilterChip(
                        selected = filter == option,
                        onClick = { filter = option },
                        label = { Text("${option.label} ($count)") }
                    )
                }
            }

            if (loading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else if (rows.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.TopCenter
                ) {
                    EmptyStateCard(
                        icon = Icons.Rounded.Summarize,
                        title = "Записей нет",
                        subtitle = "В выбранной категории нет файлов."
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(rows, key = { it.id }) { item ->
                        val statusLabel = when (item.status) {
                            "added" -> "Добавлен"
                            "skipped" -> "Пропущен"
                            "error" -> "Ошибка"
                            else -> item.status
                        }
                        val statusContainer = when (item.status) {
                            "added" -> MaterialTheme.colorScheme.primaryContainer
                            "error" -> MaterialTheme.colorScheme.errorContainer
                            else -> MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                        val statusContent = when (item.status) {
                            "added" -> MaterialTheme.colorScheme.onPrimaryContainer
                            "error" -> MaterialTheme.colorScheme.onErrorContainer
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        OutlinedCard(
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = item.title.ifBlank { item.uri },
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = statusContainer
                                    ) {
                                        Text(
                                            text = statusLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = statusContent,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                if (item.folder.isNotBlank()) {
                                    Text(
                                        text = item.folder,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (item.message.isNotBlank()) {
                                    Text(
                                        text = item.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (item.status == "error") {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YearsFilterDialog(
    availableYears: List<String>,
    selectedYears: Set<String>,
    onToggleYear: (String) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.CalendarMonth, contentDescription = null) },
        title = { Text("Дата приказа") },
        text = {
            if (availableYears.isEmpty()) {
                Text(
                    text = "В архиве пока нет приказов с датами.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp)
                ) {
                    items(availableYears, key = { it }) { year ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onToggleYear(year) }
                                .padding(vertical = 4.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = year in selectedYears,
                                onCheckedChange = { onToggleYear(year) }
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = year.ifBlank { "Без даты" },
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Готово")
            }
        },
        dismissButton = {
            if (selectedYears.isNotEmpty()) {
                TextButton(onClick = onClearAll) {
                    Text("Любой год")
                }
            }
        }
    )
}

@Composable
private fun VerifierProfileDialog(
    initial: VerifierProfile,
    onDismiss: () -> Unit,
    onSave: (VerifierProfile) -> Unit
) {
    var position by remember { mutableStateOf(initial.position) }
    var rank by remember { mutableStateOf(initial.rank) }
    var name by remember { mutableStateOf(initial.name) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Badge, contentDescription = null) },
        title = { Text("Заверяющий по умолчанию") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Эти данные автоматически подставляются в блок заверения новых выписок (ВЕРНО).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = position,
                    onValueChange = { position = it },
                    label = { Text("Должность") },
                    placeholder = { Text("Например: Начальник отделения кадров") },
                    singleLine = false,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = rank,
                    onValueChange = { rank = it },
                    label = { Text("Звание") },
                    placeholder = { Text("Например: майор") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Инициалы и фамилия") },
                    placeholder = { Text("Например: И. Иванов") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        VerifierProfile(
                            position = position.trim(),
                            rank = rank.trim(),
                            name = name.trim()
                        )
                    )
                }
            ) {
                Text("Сохранить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        }
    )
}
