package ru.susmu.test.feature.editor.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import ru.susmu.test.R
import ru.susmu.test.core.storage.mapper.TestSummary
import ru.susmu.test.core.ui.components.StatusBadge
import ru.susmu.test.core.ui.components.SusmuCard
import ru.susmu.test.core.ui.components.SusmuPrimaryButton
import ru.susmu.test.core.ui.components.SusmuSecondaryButton
import ru.susmu.test.core.ui.components.SusmuStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TestLibraryScreen(
    onBack: () -> Unit,
    onOpenTest: (String) -> Unit,
    onConductTest: (String) -> Unit,
    onOpenImportPreview: () -> Unit,
    viewModel: TestLibraryViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.onImportUriSelected(uri, onOpenImportPreview)
        }
    }

    val pendingExport = uiState.pendingExport
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(pendingExport?.format?.mimeType ?: "*/*")
    ) { uri ->
        if (uri != null) {
            viewModel.performExport(uri)
        } else {
            viewModel.clearPendingExport()
        }
    }

    LaunchedEffect(pendingExport) {
        if (pendingExport != null) {
            exportLauncher.launch(pendingExport.suggestedFileName)
        }
    }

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
                title = { Text(stringResource(R.string.library_screen_title)) },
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SusmuPrimaryButton(
                    text = stringResource(R.string.action_create),
                    onClick = viewModel::openCreateDialog,
                    modifier = Modifier.weight(1f)
                )
                SusmuSecondaryButton(
                    text = stringResource(R.string.action_import),
                    onClick = { importLauncher.launch(arrayOf("*/*")) },
                    modifier = Modifier.weight(1f)
                )
            }

            if (uiState.tests.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    SusmuCard {
                        Text(
                            text = stringResource(R.string.library_empty_title),
                            style = MaterialTheme.typography.titleLarge
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.library_empty_subtitle),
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
                    items(uiState.tests, key = { it.id }) { test ->
                        TestLibraryCard(
                            test = test,
                            onOpen = { onOpenTest(test.id) },
                            onConduct = { onConductTest(test.id) },
                            onMakePractice = { viewModel.createPracticeCopy(test.id) },
                            onExport = { viewModel.openExportDialog(test) },
                            onDelete = { viewModel.requestDelete(test) }
                        )
                    }
                }
            }
        }
    }

    if (uiState.showCreateDialog) {
        CreateTestDialog(
            title = uiState.createTitle,
            subject = uiState.createSubject,
            onTitleChange = viewModel::onCreateTitleChange,
            onSubjectChange = viewModel::onCreateSubjectChange,
            onConfirm = { viewModel.confirmCreateTest(onOpenTest) },
            onDismiss = viewModel::dismissCreateDialog
        )
    }

    uiState.exportFormatTarget?.let {
        ExportFormatDialog(
            onSelectFormat = viewModel::chooseExportFormat,
            onDismiss = viewModel::dismissExportDialog
        )
    }

    uiState.deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = viewModel::dismissDelete,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(
                    text = stringResource(R.string.library_delete_title),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.library_delete_message, target.title),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SusmuPrimaryButton(
                        text = stringResource(R.string.action_delete),
                        onClick = viewModel::confirmDelete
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
private fun TestLibraryCard(
    test: TestSummary,
    onOpen: () -> Unit,
    onConduct: () -> Unit,
    onMakePractice: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val totalQuestions = test.validQuestionCount + test.invalidQuestionCount

    SusmuCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = test.title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = test.subject,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.action_more)
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_practice_copy)) },
                        onClick = {
                            menuExpanded = false
                            onMakePractice()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_export)) },
                        onClick = {
                            menuExpanded = false
                            onExport()
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.action_delete),
                                color = MaterialTheme.colorScheme.error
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

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.library_question_count, totalQuestions),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (test.invalidQuestionCount > 0) {
                StatusBadge(
                    status = SusmuStatus.ERROR,
                    labelOverride = stringResource(R.string.library_errors_count, test.invalidQuestionCount)
                )
            } else if (test.validQuestionCount > 0) {
                StatusBadge(status = SusmuStatus.READY)
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SusmuSecondaryButton(
                text = stringResource(R.string.action_open),
                onClick = onOpen,
                modifier = Modifier.weight(1f)
            )
            SusmuPrimaryButton(
                text = stringResource(R.string.action_conduct),
                onClick = onConduct,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun CreateTestDialog(
    title: String,
    subject: String,
    onTitleChange: (String) -> Unit,
    onSubjectChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(16.dp),
        title = {
            Text(
                text = stringResource(R.string.library_create_dialog_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = onTitleChange,
                    label = { Text(stringResource(R.string.library_field_title)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = subject,
                    onValueChange = onSubjectChange,
                    label = { Text(stringResource(R.string.library_field_subject)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SusmuPrimaryButton(
                    text = stringResource(R.string.action_create),
                    onClick = onConfirm
                )
                SusmuSecondaryButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = onDismiss
                )
            }
        }
    )
}

@Composable
private fun ExportFormatDialog(
    onSelectFormat: (ExportFormat) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(16.dp),
        title = {
            Text(
                text = stringResource(R.string.library_export_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SusmuPrimaryButton(
                    text = stringResource(R.string.export_format_package),
                    onClick = { onSelectFormat(ExportFormat.MTEST) }
                )
                SusmuSecondaryButton(
                    text = stringResource(R.string.export_format_moodle),
                    onClick = { onSelectFormat(ExportFormat.MOODLE_XML) }
                )
                SusmuSecondaryButton(
                    text = stringResource(R.string.export_format_text),
                    onClick = { onSelectFormat(ExportFormat.TXT) }
                )
            }
        },
        confirmButton = {
            SusmuSecondaryButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss
            )
        }
    )
}
