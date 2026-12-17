package ru.susmu.test.feature.admin

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import org.koin.core.parameter.parametersOf
import ru.susmu.test.R
import ru.susmu.test.core.model.TestMode
import ru.susmu.test.core.storage.mapper.TestSummary
import ru.susmu.test.core.ui.components.StatusBadge
import ru.susmu.test.core.ui.components.SusmuCard
import ru.susmu.test.core.ui.components.SusmuPrimaryButton
import ru.susmu.test.core.ui.components.SusmuSecondaryButton
import ru.susmu.test.core.ui.components.SusmuStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminHomeScreen(
    conductTestId: String? = null,
    onBack: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDashboard: () -> Unit,
    onFixTestErrors: (String) -> Unit,
    viewModel: AdminHomeViewModel = koinViewModel(parameters = { parametersOf(conductTestId) })
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var pendingStart by remember { mutableStateOf<Pair<String, TestMode>?>(null) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        val start = pendingStart
        pendingStart = null
        if (start != null) {
            viewModel.startSession(context, start.first, start.second, onOpenDashboard)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.admin_screen_title)) },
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
            if (uiState.hostState.isRunning) {
                item(key = "active_session") {
                    SusmuCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.admin_active_session_banner,
                                    uiState.hostState.testTitle
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            )
                            StatusBadge(status = SusmuStatus.READY)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(
                                R.string.dashboard_summary_connected,
                                uiState.hostState.connectedCount
                            ),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        SusmuPrimaryButton(
                            text = stringResource(R.string.action_open),
                            onClick = onOpenDashboard
                        )
                    }
                }
            }

            item(key = "quick_actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SusmuPrimaryButton(
                            text = stringResource(R.string.admin_library_button),
                            onClick = onOpenLibrary
                        )
                        Text(
                            text = stringResource(R.string.admin_library_caption),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SusmuSecondaryButton(
                            text = stringResource(R.string.admin_history_button),
                            onClick = onOpenHistory
                        )
                        Text(
                            text = stringResource(R.string.admin_history_caption),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item(key = "tests_header") {
                Text(
                    text = stringResource(R.string.admin_select_test_title),
                    style = MaterialTheme.typography.titleLarge
                )
            }

            if (uiState.tests.isEmpty()) {
                item(key = "no_tests") {
                    SusmuCard {
                        Text(
                            text = stringResource(R.string.admin_no_tests),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(uiState.tests, key = { it.id }) { test ->
                    AdminTestRowCard(
                        test = test,
                        onConduct = { viewModel.openSetup(test.id) }
                    )
                }
            }
        }
    }

    uiState.setupTarget?.let { target ->
        SessionSetupBottomSheet(
            test = target,
            onFixErrors = onFixTestErrors,
            onStartSession = { testId, mode ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pendingStart = testId to mode
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    viewModel.startSession(context, testId, mode, onOpenDashboard)
                }
            },
            onDismiss = viewModel::dismissSetup
        )
    }
}

@Composable
private fun AdminTestRowCard(
    test: TestSummary,
    onConduct: () -> Unit
) {
    val total = test.validQuestionCount + test.invalidQuestionCount
    SusmuCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = test.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = test.subject,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (test.invalidQuestionCount > 0) {
                StatusBadge(
                    status = SusmuStatus.ERROR,
                    labelOverride = stringResource(R.string.library_errors_count, test.invalidQuestionCount)
                )
            } else if (test.validQuestionCount > 0) {
                StatusBadge(status = SusmuStatus.READY)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.library_question_count, total),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(12.dp))
        SusmuPrimaryButton(
            text = stringResource(R.string.action_conduct),
            onClick = onConduct,
            enabled = test.validQuestionCount > 0
        )
    }
}
