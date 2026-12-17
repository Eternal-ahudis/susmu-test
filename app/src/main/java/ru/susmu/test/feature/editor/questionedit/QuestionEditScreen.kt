package ru.susmu.test.feature.editor.questionedit

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf
import ru.susmu.test.R
import ru.susmu.test.core.model.QuestionPool
import ru.susmu.test.core.model.QuestionType
import ru.susmu.test.core.ui.components.SusmuCard
import ru.susmu.test.core.ui.components.SusmuPrimaryButton
import ru.susmu.test.core.ui.components.SusmuSecondaryButton
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuestionEditScreen(
    testId: String,
    questionId: String?,
    onBack: () -> Unit,
    viewModel: QuestionEditViewModel = koinViewModel(parameters = { parametersOf(testId, questionId) })
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            viewModel.attachPhoto(uri)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (uiState.isNew) R.string.question_edit_new_title else R.string.question_edit_title
                        )
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Выбор типа вопроса чипами
            SusmuCard {
                Text(
                    text = stringResource(R.string.question_edit_type_label),
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val types = listOf(
                        QuestionType.SINGLE_CHOICE to R.string.question_type_single,
                        QuestionType.MULTIPLE_CHOICE to R.string.question_type_multiple,
                        QuestionType.TEXT_INPUT to R.string.question_type_text,
                        QuestionType.NUMBER_INPUT to R.string.question_type_number,
                        QuestionType.ORDERING to R.string.question_type_ordering,
                        QuestionType.MATCHING to R.string.question_type_matching
                    )
                    types.forEach { (type, labelRes) ->
                        FilterChip(
                            selected = uiState.type == type,
                            onClick = { viewModel.onTypeSelected(type) },
                            label = {
                                Text(
                                    text = stringResource(labelRes),
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                        )
                    }
                }
            }

            // Формулировка + прикрепление фото (1280px WebP)
            SusmuCard {
                OutlinedTextField(
                    value = uiState.text,
                    onValueChange = viewModel::onTextChanged,
                    label = { Text(stringResource(R.string.question_edit_prompt_label)) },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))

                uiState.mediaFile?.let { file ->
                    MediaPreviewBlock(
                        file = file,
                        onRemove = viewModel::removePhoto
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }

                SusmuSecondaryButton(
                    text = stringResource(R.string.question_edit_attach_photo),
                    onClick = { imagePickerLauncher.launch("image/*") }
                )
            }

            // Назначение (3 сегмента) + баллы
            SusmuCard {
                Text(
                    text = stringResource(R.string.question_edit_pool_label),
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(10.dp))
                val pools = listOf(
                    QuestionPool.BOTH to R.string.pool_both,
                    QuestionPool.EXAM_ONLY to R.string.pool_exam,
                    QuestionPool.PRACTICE_ONLY to R.string.pool_practice
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    pools.forEachIndexed { idx, (pool, labelRes) ->
                        SegmentedButton(
                            selected = uiState.pool == pool,
                            onClick = { viewModel.onPoolSelected(pool) },
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = pools.size)
                        ) {
                            Text(
                                text = stringResource(labelRes),
                                maxLines = 1
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = uiState.pointsText,
                    onValueChange = viewModel::onPointsChanged,
                    label = { Text(stringResource(R.string.question_edit_points_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Блок ответов в зависимости от выбранного типа вопроса
            when (uiState.type) {
                QuestionType.SINGLE_CHOICE,
                QuestionType.MULTIPLE_CHOICE -> ChoiceAnswersEditor(
                    isSingle = uiState.type == QuestionType.SINGLE_CHOICE,
                    options = uiState.options,
                    onTextChanged = viewModel::onOptionTextChanged,
                    onCorrectToggled = viewModel::onOptionCorrectToggled,
                    onPinBottomToggled = viewModel::onOptionPinBottomToggled,
                    onRemove = viewModel::removeOption,
                    onAdd = viewModel::addOption
                )

                QuestionType.TEXT_INPUT -> TextAnswerEditor(
                    answersText = uiState.correctTextAnswersInput,
                    synonymsText = uiState.autoSynonymsInput,
                    synonymsExpanded = uiState.autoSynonymsExpanded,
                    onAnswersChange = viewModel::onCorrectTextAnswersChanged,
                    onSynonymsChange = viewModel::onAutoSynonymsChanged,
                    onToggleSynonyms = viewModel::toggleAutoSynonymsExpanded
                )

                QuestionType.NUMBER_INPUT -> NumberAnswerEditor(
                    minText = uiState.numberMinText,
                    maxText = uiState.numberMaxText,
                    onMinChange = viewModel::onNumberMinChanged,
                    onMaxChange = viewModel::onNumberMaxChanged
                )

                QuestionType.ORDERING -> OrderingEditor(
                    options = uiState.options,
                    onTextChanged = viewModel::onOptionTextChanged,
                    onMove = viewModel::moveOption,
                    onRemove = viewModel::removeOption,
                    onAdd = viewModel::addOption
                )

                QuestionType.MATCHING -> MatchingEditor(
                    pairs = uiState.matchingPairs,
                    onLeftChange = viewModel::onMatchingLeftChanged,
                    onRightChange = viewModel::onMatchingRightChanged,
                    onRemove = viewModel::removeMatchingPair,
                    onAdd = viewModel::addMatchingPair
                )
            }

            // Пояснение для свободного режима
            SusmuCard {
                OutlinedTextField(
                    value = uiState.explanation,
                    onValueChange = viewModel::onExplanationChanged,
                    label = { Text(stringResource(R.string.question_edit_explanation_label)) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            SusmuPrimaryButton(
                text = stringResource(R.string.action_save),
                onClick = { viewModel.saveQuestion(onBack) }
            )

            if (!uiState.isNew) {
                SusmuSecondaryButton(
                    text = stringResource(R.string.action_delete),
                    onClick = viewModel::requestDelete
                )
            }
        }
    }

    if (uiState.showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = viewModel::dismissDelete,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(
                    text = stringResource(R.string.question_edit_delete_title),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.question_edit_delete_message),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SusmuPrimaryButton(
                        text = stringResource(R.string.action_delete),
                        onClick = { viewModel.confirmDelete(onBack) }
                    )
                    SusmuSecondaryButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = viewModel::dismissDelete
                    )
                }
            }
        )
    }
}

@Composable
private fun MediaPreviewBlock(
    file: File,
    onRemove: () -> Unit
) {
    val bitmap = remember(file.absolutePath, file.lastModified()) {
        runCatching { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }.getOrNull()
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = stringResource(R.string.question_edit_photo_attached),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.question_edit_photo_attached),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onRemove) {
                Text(
                    text = stringResource(R.string.question_edit_remove_photo),
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun ChoiceAnswersEditor(
    isSingle: Boolean,
    options: List<ChoiceOptionDraft>,
    onTextChanged: (String, String) -> Unit,
    onCorrectToggled: (String) -> Unit,
    onPinBottomToggled: (String) -> Unit,
    onRemove: (String) -> Unit,
    onAdd: () -> Unit
) {
    SusmuCard {
        Text(
            text = stringResource(R.string.question_edit_options_label),
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(modifier = Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            options.forEach { option ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (isSingle) {
                        RadioButton(
                            selected = option.isCorrect,
                            onClick = { onCorrectToggled(option.id) }
                        )
                    } else {
                        Checkbox(
                            checked = option.isCorrect,
                            onCheckedChange = { onCorrectToggled(option.id) }
                        )
                    }

                    OutlinedTextField(
                        value = option.text,
                        onValueChange = { onTextChanged(option.id, it) },
                        placeholder = { Text(stringResource(R.string.question_edit_option_hint)) },
                        modifier = Modifier.weight(1f)
                    )

                    IconButton(
                        onClick = { onPinBottomToggled(option.id) },
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PushPin,
                            contentDescription = stringResource(R.string.question_edit_pin_bottom),
                            tint = if (option.pinToBottom) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                            }
                        )
                    }

                    IconButton(
                        onClick = { onRemove(option.id) },
                        enabled = options.size > 1,
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = stringResource(R.string.action_delete)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        SusmuSecondaryButton(
            text = stringResource(R.string.action_add),
            onClick = onAdd
        )
    }
}

@Composable
private fun TextAnswerEditor(
    answersText: String,
    synonymsText: String,
    synonymsExpanded: Boolean,
    onAnswersChange: (String) -> Unit,
    onSynonymsChange: (String) -> Unit,
    onToggleSynonyms: () -> Unit
) {
    SusmuCard {
        OutlinedTextField(
            value = answersText,
            onValueChange = onAnswersChange,
            label = { Text(stringResource(R.string.question_edit_text_answers_label)) },
            supportingText = { Text(stringResource(R.string.question_edit_text_helper)) },
            minLines = 2,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.question_edit_auto_synonyms_title),
                style = MaterialTheme.typography.titleMedium
            )
            IconButton(
                onClick = onToggleSynonyms,
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            ) {
                Icon(
                    imageVector = if (synonymsExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = stringResource(R.string.question_edit_auto_synonyms_title)
                )
            }
        }

        AnimatedVisibility(visible = synonymsExpanded) {
            OutlinedTextField(
                value = synonymsText,
                onValueChange = onSynonymsChange,
                label = { Text(stringResource(R.string.question_edit_auto_synonyms_hint)) },
                minLines = 2,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            )
        }
    }
}

@Composable
private fun NumberAnswerEditor(
    minText: String,
    maxText: String,
    onMinChange: (String) -> Unit,
    onMaxChange: (String) -> Unit
) {
    SusmuCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = minText,
                onValueChange = onMinChange,
                label = { Text(stringResource(R.string.question_edit_number_min)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = maxText,
                onValueChange = onMaxChange,
                label = { Text(stringResource(R.string.question_edit_number_max)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun OrderingEditor(
    options: List<ChoiceOptionDraft>,
    onTextChanged: (String, String) -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemove: (String) -> Unit,
    onAdd: () -> Unit
) {
    SusmuCard {
        Text(
            text = stringResource(R.string.question_edit_ordering_label),
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(modifier = Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEachIndexed { idx, option ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${idx + 1}.",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    OutlinedTextField(
                        value = option.text,
                        onValueChange = { onTextChanged(option.id, it) },
                        placeholder = { Text(stringResource(R.string.question_edit_ordering_hint)) },
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { onMove(idx, -1) },
                        enabled = idx > 0,
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Icon(Icons.Default.ArrowUpward, contentDescription = null)
                    }
                    IconButton(
                        onClick = { onMove(idx, 1) },
                        enabled = idx < options.lastIndex,
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Icon(Icons.Default.ArrowDownward, contentDescription = null)
                    }
                    IconButton(
                        onClick = { onRemove(option.id) },
                        enabled = options.size > 1,
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = stringResource(R.string.action_delete))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        SusmuSecondaryButton(
            text = stringResource(R.string.action_add),
            onClick = onAdd
        )
    }
}

@Composable
private fun MatchingEditor(
    pairs: List<MatchingPairDraft>,
    onLeftChange: (String, String) -> Unit,
    onRightChange: (String, String) -> Unit,
    onRemove: (String) -> Unit,
    onAdd: () -> Unit
) {
    SusmuCard {
        Text(
            text = stringResource(R.string.question_edit_matching_label),
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(modifier = Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            pairs.forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = pair.left,
                        onValueChange = { onLeftChange(pair.id, it) },
                        label = { Text(stringResource(R.string.question_edit_matching_left)) },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = pair.right,
                        onValueChange = { onRightChange(pair.id, it) },
                        label = { Text(stringResource(R.string.question_edit_matching_right)) },
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { onRemove(pair.id) },
                        enabled = pairs.size > 1,
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = stringResource(R.string.action_delete))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        SusmuSecondaryButton(
            text = stringResource(R.string.action_add),
            onClick = onAdd
        )
    }
}
