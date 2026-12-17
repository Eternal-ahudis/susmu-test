package ru.susmu.test.feature.student

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import ru.susmu.test.R
import ru.susmu.test.core.storage.mapper.TestSummary
import ru.susmu.test.core.ui.components.SusmuCard
import ru.susmu.test.core.ui.components.SusmuPrimaryButton
import ru.susmu.test.core.ui.components.SusmuSecondaryButton

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentHomeScreen(
    onBack: () -> Unit,
    onConnectExam: () -> Unit,
    onStartPracticeRunner: () -> Unit,
    viewModel: StudentHomeViewModel = koinViewModel(),
    sessionHolder: ActiveStudentSessionHolder = koinInject()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val pendingExternalUri by sessionHolder.pendingExternalMtestUri.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(pendingExternalUri) {
        if (pendingExternalUri != null) {
            val uri = sessionHolder.consumeExternalMtestUri()
            if (uri != null) {
                viewModel.openMtestUri(uri, onStartPracticeRunner)
            }
        }
    }

    val openTestLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.openMtestUri(uri, onStartPracticeRunner)
        }
    }

    LaunchedEffect(uiState.errorMessageRes) {
        val res = uiState.errorMessageRes
        if (res != null) {
            snackbarHostState.showSnackbar(context.getString(res))
            viewModel.consumeError()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.student_screen_title)) },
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
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "actions") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SusmuPrimaryButton(
                        text = stringResource(R.string.student_connect_exam),
                        onClick = onConnectExam
                    )
                    SusmuSecondaryButton(
                        text = stringResource(R.string.student_open_test_file),
                        onClick = { openTestLauncher.launch(arrayOf("*/*")) },
                        enabled = !uiState.isImporting
                    )
                    if (uiState.isImporting) {
                        CircularProgressIndicator()
                    }
                }
            }

            item(key = "recent_header") {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.student_recent_tests_title),
                    style = MaterialTheme.typography.titleLarge
                )
            }

            if (uiState.recentTests.isEmpty()) {
                item(key = "recent_empty") {
                    SusmuCard {
                        Text(
                            text = stringResource(R.string.student_recent_tests_empty),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(uiState.recentTests, key = { it.id }) { test ->
                    RecentPracticeCard(
                        test = test,
                        onStart = { viewModel.startRecentTest(test.id, onStartPracticeRunner) }
                    )
                }
            }
        }
    }
}

@Composable
private fun RecentPracticeCard(
    test: TestSummary,
    onStart: () -> Unit
) {
    SusmuCard {
        Text(
            text = test.title,
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "${test.subject} · ${stringResource(R.string.library_question_count, test.validQuestionCount)}",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(12.dp))
        SusmuSecondaryButton(
            text = stringResource(R.string.action_start),
            onClick = onStart,
            enabled = test.validQuestionCount > 0
        )
    }
}
