package ru.susmu.test.feature.editor.testeditor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf
import ru.susmu.test.R
import ru.susmu.test.core.model.QuestionPool
import ru.susmu.test.core.model.QuestionType
import ru.susmu.test.core.storage.mapper.ValidatedQuestion
import ru.susmu.test.core.ui.components.StatusBadge
import ru.susmu.test.core.ui.components.SusmuCard
import ru.susmu.test.core.ui.components.SusmuPrimaryButton
import ru.susmu.test.core.ui.components.SusmuStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TestEditorScreen(
    testId: String,
    onBack: () -> Unit,
    onAddQuestion: () -> Unit,
    onEditQuestion: (String) -> Unit,
    onOpenPracticeCopy: (String) -> Unit,
    viewModel: TestEditorViewModel = koinViewModel(parameters = { parametersOf(testId) })
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(uiState.messageResId) {
        val msgId = uiState.messageResId
        if (msgId != null) {
            snackbarHostState.showSnackbar(context.getString(msgId))
            viewModel.consumeMessage()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = uiState.testTitle.ifBlank { stringResource(R.string.library_screen_title) },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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
                },
                actions = {
                    TextButton(onClick = { viewModel.makePracticeCopy(onOpenPracticeCopy) }) {
                        Text(
                            text = stringResource(R.string.test_editor_make_practice),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            PrimaryTabRow(
                selectedTabIndex = uiState.selectedTab.ordinal,
                containerColor = MaterialTheme.colorScheme.background
            ) {
                Tab(
                    selected = uiState.selectedTab == TestEditorTab.QUESTIONS,
                    onClick = { viewModel.selectTab(TestEditorTab.QUESTIONS) },
                    text = {
                        Text(
                            text = stringResource(R.string.test_editor_tab_questions),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                )
                Tab(
                    selected = uiState.selectedTab == TestEditorTab.SETTINGS,
                    onClick = { viewModel.selectTab(TestEditorTab.SETTINGS) },
                    text = {
                        Text(
                            text = stringResource(R.string.test_editor_tab_settings),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                )
            }

            when (uiState.selectedTab) {
                TestEditorTab.QUESTIONS -> QuestionsTabContent(
                    uiState = uiState,
                    onToggleErrorsOnly = viewModel::toggleFilterOnlyErrors,
                    onAddQuestion = onAddQuestion,
                    onEditQuestion = onEditQuestion
                )

                TestEditorTab.SETTINGS -> SettingsTabContent(
                    draft = uiState.settingsDraft,
                    onDraftChange = viewModel::updateSettingsDraft,
                    onSave = viewModel::saveSettings
                )
            }
        }
    }
}

@Composable
private fun QuestionsTabContent(
    uiState: TestEditorUiState,
    onToggleErrorsOnly: () -> Unit,
    onAddQuestion: () -> Unit,
    onEditQuestion: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SusmuPrimaryButton(
                text = stringResource(R.string.test_editor_add_question),
                onClick = onAddQuestion
            )

            if (uiState.invalidCount > 0) {
                FilterChip(
                    selected = uiState.filterOnlyErrors,
                    onClick = onToggleErrorsOnly,
                    label = {
                        Text(
                            text = stringResource(R.string.test_editor_filter_errors, uiState.invalidCount),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                )
            }
        }

        if (uiState.questions.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.Center
            ) {
                SusmuCard {
                    Text(
                        text = stringResource(
                            if (uiState.filterOnlyErrors) {
                                R.string.test_editor_no_invalid_questions
                            } else {
                                R.string.test_editor_no_questions
                            }
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(uiState.questions, key = { _, item -> item.question.id }) { index, item ->
                    QuestionSummaryCard(
                        displayIndex = index + 1,
                        item = item,
                        onClick = { onEditQuestion(item.question.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun QuestionSummaryCard(
    displayIndex: Int,
    item: ValidatedQuestion,
    onClick: () -> Unit
) {
    val q = item.question
    val typeLabel = stringResource(
        when (q.type) {
            QuestionType.SINGLE_CHOICE -> R.string.question_type_single
            QuestionType.MULTIPLE_CHOICE -> R.string.question_type_multiple
            QuestionType.TEXT_INPUT -> R.string.question_type_text
            QuestionType.NUMBER_INPUT -> R.string.question_type_number
            QuestionType.ORDERING -> R.string.question_type_ordering
            QuestionType.MATCHING -> R.string.question_type_matching
        }
    )
    val poolLabel = stringResource(
        when (q.pool) {
            QuestionPool.BOTH -> R.string.pool_both
            QuestionPool.EXAM_ONLY -> R.string.pool_exam
            QuestionPool.PRACTICE_ONLY -> R.string.pool_practice
        }
    )

    SusmuCard(onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${stringResource(R.string.test_editor_question_number, displayIndex)} • $typeLabel",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            StatusBadge(status = if (item.isValid) SusmuStatus.READY else SusmuStatus.ERROR)
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = q.text.ifBlank { stringResource(R.string.question_edit_prompt_label) },
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = poolLabel,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )

        if (!item.isValid && item.validationErrors.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            item.validationErrors.forEach { reason ->
                Text(
                    text = reason,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun SettingsTabContent(
    draft: TestSettingsDraft,
    onDraftChange: ((TestSettingsDraft) -> TestSettingsDraft) -> Unit,
    onSave: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SusmuCard {
            OutlinedTextField(
                value = draft.title,
                onValueChange = { value -> onDraftChange { it.copy(title = value) } },
                label = { Text(stringResource(R.string.library_field_title)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = draft.subject,
                onValueChange = { value -> onDraftChange { it.copy(subject = value) } },
                label = { Text(stringResource(R.string.library_field_subject)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = draft.timeLimitMinutesText,
                onValueChange = { value ->
                    val digits = value.filter { it.isDigit() }
                    onDraftChange { it.copy(timeLimitMinutesText = digits) }
                },
                label = { Text(stringResource(R.string.test_editor_time_minutes)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = draft.questionLimitText,
                onValueChange = { value ->
                    val digits = value.filter { it.isDigit() }
                    onDraftChange { it.copy(questionLimitText = digits) }
                },
                label = { Text(stringResource(R.string.test_editor_question_limit)) },
                placeholder = { Text(stringResource(R.string.test_editor_limit_hint)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        SusmuCard {
            SettingToggleRow(
                label = stringResource(R.string.test_editor_shuffle_questions),
                checked = draft.shuffleQuestions,
                onCheckedChange = { v -> onDraftChange { it.copy(shuffleQuestions = v) } }
            )
            SettingToggleRow(
                label = stringResource(R.string.test_editor_shuffle_answers),
                checked = draft.shuffleAnswers,
                onCheckedChange = { v -> onDraftChange { it.copy(shuffleAnswers = v) } }
            )
            SettingToggleRow(
                label = stringResource(R.string.test_editor_allow_typos),
                checked = draft.allowTypos,
                onCheckedChange = { v -> onDraftChange { it.copy(allowTypos = v) } }
            )
            SettingToggleRow(
                label = stringResource(R.string.test_editor_use_rephrased),
                checked = draft.useRephrasedQuestions,
                onCheckedChange = { v -> onDraftChange { it.copy(useRephrasedQuestions = v) } }
            )
        }

        SusmuCard {
            Text(
                text = stringResource(R.string.test_editor_grade_scale_title),
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = draft.grade5Text,
                    onValueChange = { v -> onDraftChange { it.copy(grade5Text = v.filter { ch -> ch.isDigit() }.take(3)) } },
                    label = { Text(stringResource(R.string.test_editor_grade_5)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = draft.grade4Text,
                    onValueChange = { v -> onDraftChange { it.copy(grade4Text = v.filter { ch -> ch.isDigit() }.take(3)) } },
                    label = { Text(stringResource(R.string.test_editor_grade_4)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = draft.grade3Text,
                    onValueChange = { v -> onDraftChange { it.copy(grade3Text = v.filter { ch -> ch.isDigit() }.take(3)) } },
                    label = { Text(stringResource(R.string.test_editor_grade_3)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        SusmuPrimaryButton(
            text = stringResource(R.string.action_save),
            onClick = onSave
        )
    }
}

@Composable
private fun SettingToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
