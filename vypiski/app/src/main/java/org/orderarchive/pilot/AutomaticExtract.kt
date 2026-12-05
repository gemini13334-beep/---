package org.orderarchive.pilot

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_BODY_LENGTH = 60_000
private const val MAX_BASIS_LENGTH = 15_000
private const val MAX_HEADER_LENGTH = 8_000
private const val MAX_SIGNERS_LENGTH = 12_000
private const val MAX_SECTION_LENGTH = 300
private const val MAX_VERIFIER_POSITION_LENGTH = 180
private const val MAX_VERIFIER_RANK_LENGTH = 80
private const val MAX_VERIFIER_NAME_LENGTH = 120

private val DraftFormSaver: Saver<DraftForm, String> = Saver(
    save = { it.json() },
    restore = { DraftForm.fromJson(it) }
)

private fun suggestExtractBaseName(card: OrderCard, body: String): String {
    return Core.suggestFileName(card, body, "docx")
        .removeSuffix(".docx")
        .removeSuffix(".DOCX")
        .ifBlank { "Выписка" }
}

fun prepareAutomaticDraft(
    source: Source,
    store: ArchiveStore,
    verifier: VerifierProfile,
    anchor: Int? = null,
    selection: List<Int>? = null
): AutomaticDraft {
    val order = source.order
    val titleFallback = source.card.displayTitle

    fun exceedsLimits(form: DraftForm): Boolean {
        return form.body.length > MAX_BODY_LENGTH ||
            form.basis.length > MAX_BASIS_LENGTH ||
            form.header.length > MAX_HEADER_LENGTH ||
            form.signers.length > MAX_SIGNERS_LENGTH ||
            form.section.length > MAX_SECTION_LENGTH
    }

    fun truncatedFallback(key: EventKey, section: String): AutomaticDraft {
        val fallbackForm = DraftForm(
            header = titleFallback.take(MAX_HEADER_LENGTH),
            section = section.take(MAX_SECTION_LENGTH),
            body = "",
            basis = "",
            signers = ""
        ).withDefaultVerifier(verifier)
        return AutomaticDraft(
            key = key,
            form = fallbackForm,
            saved = false,
            options = emptyList(),
            notice = "Фрагмент слишком длинный для редактора. Уточните выбор абзацев."
        )
    }

    fun buildNotice(form: DraftForm): String? {
        return when {
            form.body.isBlank() -> "Выберите абзацы в приказе или введите текст выписки."
            form.basis.isBlank() -> "Проверьте основание в приказе и при необходимости добавьте его."
            else -> null
        }
    }

    if (selection != null) {
        val cleanSelection = selection
            .filter { it in order.paragraphs.indices }
            .distinct()
            .sorted()
        val keyPosition = anchor ?: cleanSelection.firstOrNull() ?: -1
        val key = EventKey(source.card.id, keyPosition)
        val coreDraft = Core.draftFromSelection(order, cleanSelection, false, verifier)
        val form = DraftForm.fromCoreDraft(coreDraft).withDefaultVerifier(verifier)
        if (exceedsLimits(form)) {
            return truncatedFallback(key, form.section)
        }
        return AutomaticDraft(
            key = key,
            form = form,
            saved = false,
            options = emptyList(),
            notice = buildNotice(form)
        )
    }

    val initialPos = anchor ?: -1
    val initialKey = EventKey(source.card.id, initialPos)
    store.editedDraft(initialKey)?.let { existing ->
        return AutomaticDraft(
            key = initialKey,
            form = existing.withDefaultVerifier(verifier),
            saved = true,
            options = emptyList(),
            notice = null
        )
    }

    val candidates = if (initialPos >= 0) emptyList() else Core.draftCandidates(order)
    val singleCandidate = candidates.singleOrNull()
    val targetAnchor = singleCandidate ?: initialPos
    val chosenParagraphs = if (targetAnchor >= 0) {
        Core.manualItemParagraphs(order, targetAnchor).ifEmpty { listOf(targetAnchor) }
    } else {
        emptyList()
    }
    val resolvedPosition = chosenParagraphs.firstOrNull() ?: targetAnchor
    val resolvedKey = EventKey(source.card.id, resolvedPosition)

    if (resolvedKey != initialKey) {
        store.editedDraft(resolvedKey)?.let { existing ->
            return AutomaticDraft(
                key = resolvedKey,
                form = existing.withDefaultVerifier(verifier),
                saved = true,
                options = emptyList(),
                notice = null
            )
        }
    }

    val coreDraft = Core.draftFromSelection(order, chosenParagraphs, true, verifier)
    val form = DraftForm.fromCoreDraft(coreDraft).withDefaultVerifier(verifier)
    if (exceedsLimits(form)) {
        return truncatedFallback(resolvedKey, form.section)
    }
    if (candidates.size > 1) {
        return AutomaticDraft(
            key = resolvedKey,
            form = form,
            saved = false,
            options = candidates,
            notice = null
        )
    }
    return AutomaticDraft(
        key = resolvedKey,
        form = form,
        saved = false,
        options = emptyList(),
        notice = buildNotice(form)
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutomaticItemPicker(
    source: Source,
    options: List<Int>,
    onSelect: (Int) -> Unit,
    onManual: () -> Unit,
    onDismiss: () -> Unit
) {
    FullDialog(
        title = "По какому пункту сделать выписку?",
        subtitle = source.card.displayTitle,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Найдено пунктов: ${options.size}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onManual,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SelectAll,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Выбрать абзацы вручную")
                }
            }

            HorizontalDivider()

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 20.dp)
            ) {
                items(options, key = { it }) { paragraphIndex ->
                    val rawText = source.order.paragraphs
                        .getOrNull(paragraphIndex)
                        ?.trim()
                        .orEmpty()
                    OutlinedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(paragraphIndex) },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = "#${paragraphIndex + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            Text(
                                text = rawText.take(240),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AutomaticExtractDialog(
    edit: AutomaticEdit,
    runtime: ArchiveRuntime,
    onOpenManual: (List<Int>) -> Unit,
    onPreview: (Core.Draft, String) -> Unit,
    onSaved: () -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val stateKey = "${edit.request}|${edit.draft.key}"
    val initialForm = remember(stateKey) {
        edit.draft.form.withDefaultVerifier(runtime.verifierProfile())
    }

    var form by rememberSaveable(stateKey, stateSaver = DraftFormSaver) {
        mutableStateOf(initialForm)
    }
    var showExtraFields by rememberSaveable(stateKey) { mutableStateOf(false) }
    var showSourceDialog by rememberSaveable(stateKey) { mutableStateOf(false) }
    var savedForm by remember(stateKey) {
        mutableStateOf(if (edit.draft.saved) initialForm else null)
    }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf(false) }
    var confirmDiscardDialog by remember { mutableStateOf(false) }
    var verifierSavedMessage by remember { mutableStateOf(false) }
    var savingVerifier by remember { mutableStateOf(false) }

    val hasUnsavedChanges = form.body.isNotBlank() && form != savedForm

    fun saveAndThen(afterSave: () -> Unit, onFailure: (() -> Unit)? = null) {
        if (saving) return
        val snapshot = form
        if (snapshot.body.isBlank() || snapshot == savedForm) {
            afterSave()
            return
        }
        saving = true
        saveError = false
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    runtime.store.saveEditedDraft(edit.draft.key, snapshot)
                }
            }
            saving = false
            if (result.isSuccess) {
                savedForm = snapshot
                onSaved()
                afterSave()
            } else {
                saveError = true
                onFailure?.invoke()
            }
        }
    }

    fun requestClose() {
        if (saving) return
        if (!hasUnsavedChanges) {
            onDismiss()
        } else {
            saveAndThen(
                afterSave = onDismiss,
                onFailure = { confirmDiscardDialog = true }
            )
        }
    }

    FullDialog(
        title = "Редактор выписки",
        subtitle = edit.source.card.displayTitle,
        onDismiss = ::requestClose,
        actions = {
            TextButton(
                onClick = { showSourceDialog = true },
                enabled = !saving
            ) {
                Icon(
                    imageVector = Icons.Rounded.Description,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("Сверить")
            }
        }
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                edit.draft.notice?.let { notice ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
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
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = notice,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TextButton(
                        onClick = { showSourceDialog = true },
                        enabled = !saving
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Сверить с приказом")
                    }
                    TextButton(
                        onClick = {
                            saveAndThen(afterSave = {
                                val pos = edit.draft.key.position
                                val manualSelection = if (pos >= 0) {
                                    Core.manualItemParagraphs(edit.source.order, pos)
                                        .ifEmpty { listOf(pos) }
                                } else {
                                    emptyList()
                                }
                                onOpenManual(manualSelection)
                            })
                        },
                        enabled = !saving
                    ) {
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
                    value = form.body,
                    onValueChange = { value ->
                        if (value.length <= MAX_BODY_LENGTH) {
                            form = form.copy(body = value)
                            saveError = false
                        }
                    },
                    label = { Text("Текст выписки") },
                    supportingText = {
                        Text("${form.body.length} / $MAX_BODY_LENGTH")
                    },
                    enabled = !saving,
                    minLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = form.basis,
                    onValueChange = { value ->
                        if (value.length <= MAX_BASIS_LENGTH) {
                            form = form.copy(basis = value)
                            saveError = false
                        }
                    },
                    label = { Text("Основание") },
                    enabled = !saving,
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showExtraFields = !showExtraFields }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (showExtraFields) {
                                    "Свернуть шапку, параграф и подписи"
                                } else {
                                    "Править шапку, параграф и подписи"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Icon(
                                imageVector = if (showExtraFields) {
                                    Icons.Rounded.ExpandLess
                                } else {
                                    Icons.Rounded.ExpandMore
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }

                        AnimatedVisibility(visible = showExtraFields) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedTextField(
                                    value = form.header,
                                    onValueChange = { value ->
                                        if (value.length <= MAX_HEADER_LENGTH) {
                                            form = form.copy(header = value)
                                            saveError = false
                                        }
                                    },
                                    label = { Text("Шапка приказа") },
                                    enabled = !saving,
                                    minLines = 2,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = form.section,
                                    onValueChange = { value ->
                                        if (value.length <= MAX_SECTION_LENGTH) {
                                            form = form.copy(section = value)
                                            saveError = false
                                        }
                                    },
                                    label = { Text("Параграф") },
                                    enabled = !saving,
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = form.signers,
                                    onValueChange = { value ->
                                        if (value.length <= MAX_SIGNERS_LENGTH) {
                                            form = form.copy(signers = value)
                                            saveError = false
                                        }
                                    },
                                    label = { Text("Подписанты приказа") },
                                    supportingText = {
                                        Text("Отделите одного подписанта от другого пустой строкой")
                                    },
                                    enabled = !saving,
                                    minLines = 2,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                HorizontalDivider()

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "ВЕРНО:",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                OutlinedTextField(
                    value = form.verifierPosition,
                    onValueChange = { value ->
                        if (value.length <= MAX_VERIFIER_POSITION_LENGTH) {
                            form = form.copy(verifierPosition = value)
                            verifierSavedMessage = false
                            saveError = false
                        }
                    },
                    label = { Text("Должность заверяющего") },
                    enabled = !saving,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = form.verifierRank,
                    onValueChange = { value ->
                        if (value.length <= MAX_VERIFIER_RANK_LENGTH) {
                            form = form.copy(verifierRank = value)
                            verifierSavedMessage = false
                            saveError = false
                        }
                    },
                    label = { Text("Звание заверяющего") },
                    enabled = !saving,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = form.verifierName,
                    onValueChange = { value ->
                        if (value.length <= MAX_VERIFIER_NAME_LENGTH) {
                            form = form.copy(verifierName = value)
                            verifierSavedMessage = false
                            saveError = false
                        }
                    },
                    label = { Text("Инициалы и фамилия заверяющего") },
                    enabled = !saving,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            if (savingVerifier) return@FilledTonalButton
                            val profile = VerifierProfile(
                                position = form.verifierPosition.trim(),
                                rank = form.verifierRank.trim(),
                                name = form.verifierName.trim()
                            )
                            savingVerifier = true
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    runtime.saveVerifierProfile(profile)
                                }
                                savingVerifier = false
                                verifierSavedMessage = true
                            }
                        },
                        enabled = !saving && !savingVerifier &&
                            (form.verifierPosition.isNotBlank() ||
                                form.verifierRank.isNotBlank() ||
                                form.verifierName.isNotBlank())
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Сохранить как заверяющего по умолчанию")
                    }
                }

                AnimatedVisibility(visible = verifierSavedMessage) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Заверяющий по умолчанию сохранён для новых выписок",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                if (saveError) {
                    Text(
                        text = "Не удалось сохранить черновик. Повторите попытку.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else if (savedForm != null && form == savedForm && form.body.isNotBlank()) {
                    Text(
                        text = "Сохранено в «Моих выписках»",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(8.dp))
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { saveAndThen(afterSave = {}) },
                            enabled = !saving && hasUnsavedChanges,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (saving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Save,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Text("Сохранить")
                        }

                        Button(
                            onClick = {
                                saveAndThen(afterSave = {
                                    val draft = form.toCoreDraft()
                                    val baseName = suggestExtractBaseName(edit.source.card, draft.body)
                                    onPreview(draft, baseName)
                                })
                            },
                            enabled = !saving && form.body.isNotBlank(),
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

    if (showSourceDialog) {
        FullDialog(
            title = "Исходный приказ",
            subtitle = edit.source.card.displayTitle,
            onDismiss = { showSourceDialog = false }
        ) {
            SourcePanel(
                source = edit.source,
                initialMatchIndex = edit.draft.key.position.takeIf { it >= 0 } ?: -1,
                modifier = Modifier.fillMaxSize()
            )
        }
    }

    if (confirmDiscardDialog) {
        AlertDialog(
            onDismissRequest = { confirmDiscardDialog = false },
            title = { Text("Закрыть без сохранения?") },
            text = { Text("Не удалось сохранить последние изменения черновика. Закрыть редактор без сохранения?") },
            dismissButton = {
                TextButton(onClick = { confirmDiscardDialog = false }) {
                    Text("Остаться")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDiscardDialog = false
                        onDismiss()
                    }
                ) {
                    Text("Закрыть")
                }
            }
        )
    }
}
