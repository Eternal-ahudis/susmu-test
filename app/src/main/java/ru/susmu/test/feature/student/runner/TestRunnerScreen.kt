package ru.susmu.test.feature.student.runner

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import ru.susmu.test.R
import ru.susmu.test.core.model.QuestionType
import ru.susmu.test.core.model.TestMode
import ru.susmu.test.core.model.api.StudentQuestionDto
import ru.susmu.test.core.model.api.SubmittedAnswerDto
import ru.susmu.test.core.ui.components.StatusBadge
import ru.susmu.test.core.ui.components.SusmuCard
import ru.susmu.test.core.ui.components.SusmuPrimaryButton
import ru.susmu.test.core.ui.components.SusmuSecondaryButton
import ru.susmu.test.core.ui.components.SusmuStatus
import ru.susmu.test.core.ui.theme.SusmuThemeTokens
import ru.susmu.test.feature.student.security.ExamSecurityManager

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TestRunnerScreen(
    onFinished: () -> Unit,
    viewModel: TestRunnerViewModel = koinViewModel(),
    examSecurityManager: ExamSecurityManager = koinInject()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    var zoomedBitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(Unit) {
        viewModel.finishedEvent.collect {
            onFinished()
        }
    }

    if (uiState.mode == TestMode.EXAM && activity != null) {
        DisposableEffect(activity) {
            examSecurityManager.activateExamMode(activity) { violation ->
                viewModel.onSecurityViolation(violation)
            }
            onDispose {
                examSecurityManager.deactivateExamMode(activity)
            }
        }
    }

    BackHandler(enabled = uiState.mode == TestMode.EXAM) {
        viewModel.requestExitConfirm()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = uiState.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                actions = {
                    uiState.remainingSeconds?.let { sec ->
                        val min = sec / 60
                        val rem = sec % 60
                        val label = String.format("%02d:%02d", min, rem)
                        StatusBadge(
                            status = if (sec <= 60) SusmuStatus.ERROR else SusmuStatus.READY,
                            labelOverride = label,
                            modifier = Modifier.padding(end = 16.dp)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        val question = uiState.currentQuestion
        if (uiState.isSubmitting) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = stringResource(R.string.runner_submitting),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
            return@Scaffold
        }

        if (question == null) return@Scaffold

        val progress = if (uiState.questions.isNotEmpty()) {
            (uiState.currentIndex + 1).toFloat() / uiState.questions.size.toFloat()
        } else {
            0f
        }
        val currentAnswer = uiState.answers[question.id] ?: SubmittedAnswerDto(questionId = question.id)

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isTablet = maxWidth >= 600.dp
            val isCompactPhone = maxWidth < 380.dp
            val horizontalPad = if (isTablet) 32.dp else 16.dp
            val verticalPad = if (isTablet) 20.dp else 12.dp
            val blockSpacing = if (isTablet) 18.dp else 12.dp
            val imageHeight = if (isTablet) 280.dp else 200.dp

            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxSize()
                    .then(if (isTablet) Modifier.widthIn(max = 820.dp) else Modifier)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = horizontalPad, vertical = verticalPad),
                verticalArrangement = Arrangement.spacedBy(blockSpacing)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(
                            R.string.runner_progress,
                            uiState.currentIndex + 1,
                            uiState.questions.size
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Формулировка и картинка с зумом
                SusmuCard {
                    Text(
                        text = question.text,
                        style = if (isCompactPhone) {
                            MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        } else {
                            MaterialTheme.typography.titleLarge
                        }
                    )
                    uiState.currentImage?.let { bmp ->
                        Spacer(modifier = Modifier.height(14.dp))
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(imageHeight)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { zoomedBitmap = bmp }
                        )
                    }
                }

                // Виджет ответа для каждого из 6 типов
                QuestionAnswerInput(
                    question = question,
                    answer = currentAnswer,
                    onSelectSingle = { viewModel.selectSingleOption(question.id, it) },
                    onToggleMultiple = { viewModel.toggleMultipleOption(question.id, it) },
                    onTextChanged = { viewModel.updateTextAnswer(question.id, it) },
                    onMoveOrdering = { idx, delta -> viewModel.moveOrderingItem(question.id, idx, delta) },
                    onSelectMatching = { lId, rId -> viewModel.setMatchingPair(question.id, lId, rId) }
                )

                // Мгновенная проверка в свободном режиме
                if (uiState.mode == TestMode.FREE) {
                    val semantic = SusmuThemeTokens.semanticColors

                    uiState.freeCheckWarning?.let { warning ->
                        val isEgg = warning == FreeCheckWarning.EASTER_EGG
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = if (isEgg) semantic.errorContainer else semantic.warningContainer,
                            contentColor = if (isEgg) semantic.onErrorContainer else semantic.onWarningContainer
                        ) {
                            Text(
                                text = stringResource(
                                    if (isEgg) R.string.runner_easter_egg_warning else R.string.runner_answer_required
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }

                    uiState.feedbackByQuestion[question.id]?.let { feedback ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = if (feedback.isCorrect) semantic.successContainer else semantic.errorContainer,
                            contentColor = if (feedback.isCorrect) semantic.onSuccessContainer else semantic.onErrorContainer
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = stringResource(
                                        if (feedback.isCorrect) R.string.runner_check_correct else R.string.runner_check_incorrect
                                    ),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                if (!feedback.isCorrect && feedback.referenceAnswer.isNotBlank()) {
                                    Text(
                                        text = stringResource(R.string.runner_reference_answer, feedback.referenceAnswer),
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                }
                                if (!feedback.explanation.isNullOrBlank()) {
                                    Text(
                                        text = feedback.explanation,
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f, fill = true))

                val isLast = uiState.currentIndex >= uiState.questions.lastIndex
                if (isTablet) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (uiState.currentIndex > 0) {
                            SusmuSecondaryButton(
                                text = stringResource(R.string.runner_previous),
                                onClick = viewModel::goToPrevious,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (uiState.mode == TestMode.FREE) {
                            SusmuSecondaryButton(
                                text = stringResource(R.string.runner_check),
                                onClick = viewModel::checkCurrentInFreeMode,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        SusmuPrimaryButton(
                            text = stringResource(
                                if (isLast) R.string.runner_submit else R.string.runner_next
                            ),
                            onClick = {
                                if (isLast) viewModel.submitAttempt() else viewModel.goToNext()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    if (uiState.mode == TestMode.FREE) {
                        SusmuSecondaryButton(
                            text = stringResource(R.string.runner_check),
                            onClick = viewModel::checkCurrentInFreeMode
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (uiState.currentIndex > 0) {
                            SusmuSecondaryButton(
                                text = stringResource(R.string.runner_previous),
                                onClick = viewModel::goToPrevious,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        SusmuPrimaryButton(
                            text = stringResource(
                                if (isLast) R.string.runner_submit else R.string.runner_next
                            ),
                            onClick = {
                                if (isLast) viewModel.submitAttempt() else viewModel.goToNext()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (uiState.showEasterEggDialog) {
                AlertDialog(
                    onDismissRequest = viewModel::dismissEasterEggDialog,
                    modifier = Modifier.widthIn(max = if (isTablet) 460.dp else 340.dp),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = RoundedCornerShape(16.dp),
                    title = {
                        Text(
                            text = stringResource(R.string.runner_warning_title),
                            style = MaterialTheme.typography.titleLarge
                        )
                    },
                    text = {
                        Text(
                            text = stringResource(R.string.runner_easter_egg_warning),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    },
                    confirmButton = {
                        SusmuPrimaryButton(
                            text = stringResource(R.string.action_ok),
                            onClick = viewModel::dismissEasterEggDialog
                        )
                    }
                )
            }
        }
    }

    zoomedBitmap?.let { bmp ->
        ZoomableImageDialog(
            bitmap = bmp,
            onDismiss = { zoomedBitmap = null }
        )
    }

    if (uiState.showExitConfirm) {
        AlertDialog(
            onDismissRequest = viewModel::dismissExitConfirm,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(
                    text = stringResource(R.string.runner_exit_confirm_title),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.runner_exit_confirm_message),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SusmuPrimaryButton(
                        text = stringResource(R.string.runner_submit),
                        onClick = viewModel::submitAttempt
                    )
                    SusmuSecondaryButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = viewModel::dismissExitConfirm
                    )
                }
            }
        )
    }
}

@Composable
private fun QuestionAnswerInput(
    question: StudentQuestionDto,
    answer: SubmittedAnswerDto,
    onSelectSingle: (String) -> Unit,
    onToggleMultiple: (String) -> Unit,
    onTextChanged: (String) -> Unit,
    onMoveOrdering: (Int, Int) -> Unit,
    onSelectMatching: (String, String) -> Unit
) {
    when (question.type) {
        QuestionType.SINGLE_CHOICE -> {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                question.options.forEach { opt ->
                    val selected = opt.id in answer.selectedOptionIds
                    SusmuCard(onClick = { onSelectSingle(opt.id) }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = { onSelectSingle(opt.id) }
                            )
                            Text(
                                text = opt.text,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        QuestionType.MULTIPLE_CHOICE -> {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                question.options.forEach { opt ->
                    val selected = opt.id in answer.selectedOptionIds
                    SusmuCard(onClick = { onToggleMultiple(opt.id) }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Checkbox(
                                checked = selected,
                                onCheckedChange = { onToggleMultiple(opt.id) }
                            )
                            Text(
                                text = opt.text,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        QuestionType.TEXT_INPUT -> {
            SusmuCard {
                OutlinedTextField(
                    value = answer.textAnswer.orEmpty(),
                    onValueChange = onTextChanged,
                    label = { Text(stringResource(R.string.runner_text_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        QuestionType.NUMBER_INPUT -> {
            SusmuCard {
                OutlinedTextField(
                    value = answer.textAnswer.orEmpty(),
                    onValueChange = onTextChanged,
                    label = { Text(stringResource(R.string.runner_number_hint)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        QuestionType.ORDERING -> {
            val orderedIds = answer.orderedOptionIds.ifEmpty { question.options.map { it.id } }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                orderedIds.forEachIndexed { idx, optId ->
                    val optText = question.options.firstOrNull { it.id == optId }?.text.orEmpty()
                    SusmuCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${idx + 1}. $optText",
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { onMoveOrdering(idx, -1) },
                                enabled = idx > 0,
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            ) {
                                Icon(Icons.Default.ArrowUpward, contentDescription = null)
                            }
                            IconButton(
                                onClick = { onMoveOrdering(idx, 1) },
                                enabled = idx < orderedIds.lastIndex,
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            ) {
                                Icon(Icons.Default.ArrowDownward, contentDescription = null)
                            }
                        }
                    }
                }
            }
        }

        QuestionType.MATCHING -> {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                question.matchingLeft.forEach { leftItem ->
                    var menuOpen by remember(leftItem.id) { mutableStateOf(false) }
                    val selectedRightId = answer.matchedPairs[leftItem.id]
                    val selectedRightText = question.matchingRight
                        .firstOrNull { it.id == selectedRightId }
                        ?.text
                        ?: stringResource(R.string.runner_matching_hint)

                    SusmuCard(onClick = { menuOpen = true }) {
                        Text(
                            text = leftItem.text,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Box {
                            Text(
                                text = selectedRightText,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            DropdownMenu(
                                expanded = menuOpen,
                                onDismissRequest = { menuOpen = false }
                            ) {
                                question.matchingRight.forEach { rightItem ->
                                    DropdownMenuItem(
                                        text = { Text(rightItem.text) },
                                        onClick = {
                                            menuOpen = false
                                            onSelectMatching(leftItem.id, rightItem.id)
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
private fun ZoomableImageDialog(
    bitmap: Bitmap,
    onDismiss: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.92f))
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextScale = (scale * zoom).coerceIn(1f, 4f)
                        scale = nextScale
                        offset = if (nextScale > 1f) offset + pan else Offset.Zero
                    }
                }
        ) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                SusmuPrimaryButton(
                    text = stringResource(R.string.runner_zoom_close),
                    onClick = onDismiss
                )
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
