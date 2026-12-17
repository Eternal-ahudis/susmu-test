package ru.susmu.test.feature.editor.importpreview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import ru.susmu.test.R
import ru.susmu.test.core.ui.components.StatusBadge
import ru.susmu.test.core.ui.components.SusmuCard
import ru.susmu.test.core.ui.components.SusmuPrimaryButton
import ru.susmu.test.core.ui.components.SusmuSecondaryButton
import ru.susmu.test.core.ui.components.SusmuStatus
import ru.susmu.test.core.ui.theme.SusmuThemeTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportPreviewScreen(
    onBack: () -> Unit,
    onSaved: (String) -> Unit,
    viewModel: ImportPreviewViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.import_preview_title)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(onClick = { viewModel.cancelImport(onBack) }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        when {
            uiState.isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = stringResource(R.string.import_loading),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }

            uiState.errorMessage != null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    SusmuCard {
                        Text(
                            text = stringResource(R.string.import_error_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = uiState.errorMessage.orEmpty().ifBlank {
                                stringResource(R.string.import_no_file)
                            },
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }

                    SusmuSecondaryButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = { viewModel.cancelImport(onBack) }
                    )
                }
            }

            uiState.report != null -> {
                val report = uiState.report!!
                val semantic = SusmuThemeTokens.semanticColors

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    SusmuCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = report.test.title,
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            )
                            StatusBadge(
                                status = if (report.invalidCount > 0) SusmuStatus.REVIEW else SusmuStatus.READY
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.import_found_count, report.totalParsed),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.import_review_count, report.invalidCount),
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (report.invalidCount > 0) {
                                semantic.warning
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }

                    if (report.warnings.isNotEmpty()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = semantic.warningContainer,
                            contentColor = semantic.onWarningContainer
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.import_warnings_title),
                                    style = MaterialTheme.typography.titleMedium
                                )
                                report.warnings.forEach { warning ->
                                    Text(
                                        text = "• $warning",
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                }
                            }
                        }
                    }

                    if (uiState.canUseAiFallback) {
                        SusmuSecondaryButton(
                            text = stringResource(R.string.import_ai_button),
                            onClick = viewModel::parseWithAi,
                            enabled = !uiState.isAiParsing
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f, fill = true))

                    SusmuPrimaryButton(
                        text = stringResource(R.string.import_save_test),
                        onClick = { viewModel.saveImportedTest(onSaved) }
                    )

                    SusmuSecondaryButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = { viewModel.cancelImport(onBack) }
                    )
                }
            }
        }
    }
}
