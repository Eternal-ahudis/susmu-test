package ru.susmu.test.feature.admin.dashboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import ru.susmu.test.R
import ru.susmu.test.core.model.ClientPlatform
import ru.susmu.test.core.server.ConnectedStudentState
import ru.susmu.test.core.ui.components.StatusBadge
import ru.susmu.test.core.ui.components.SusmuCard
import ru.susmu.test.core.ui.components.SusmuPrimaryButton
import ru.susmu.test.core.ui.components.SusmuSecondaryButton
import ru.susmu.test.core.ui.components.SusmuStatus
import ru.susmu.test.feature.admin.qr.QrCodeGenerator

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostDashboardScreen(
    onBack: () -> Unit,
    onFinished: () -> Unit,
    viewModel: HostDashboardViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val hostState = uiState.hostState

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = hostState.testTitle.ifBlank { stringResource(R.string.admin_screen_title) },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (hostState.isRunning) {
                            StatusBadge(status = SusmuStatus.READY)
                        }
                    }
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
                    TextButton(onClick = viewModel::toggleQr) {
                        Text(
                            text = stringResource(
                                if (uiState.isQrExpanded) R.string.dashboard_hide_qr else R.string.dashboard_show_qr
                            ),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    TextButton(onClick = viewModel::requestFinishSession) {
                        Text(
                            text = stringResource(R.string.dashboard_finish),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.error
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
            item(key = "qr_block") {
                AnimatedVisibility(visible = uiState.isQrExpanded) {
                    val baseUrl = hostState.baseUrl
                    val qrUrl = baseUrl?.let { "$it/?pin=${hostState.pinCode}" }
                    val qrBitmap = remember(qrUrl) {
                        qrUrl?.let { QrCodeGenerator.generateBitmap(it, sizePx = 560)?.asImageBitmap() }
                    }

                    SusmuCard {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (qrBitmap != null) {
                                Image(
                                    bitmap = qrBitmap,
                                    contentDescription = stringResource(R.string.dashboard_show_qr),
                                    modifier = Modifier.size(220.dp)
                                )
                            } else {
                                Text(
                                    text = stringResource(R.string.dashboard_qr_preparing),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Text(
                                text = stringResource(R.string.dashboard_pin_label),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = hostState.pinCode.ifBlank { "----" },
                                fontSize = 36.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 8.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            item(key = "summary_card") {
                SusmuCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.dashboard_summary_connected, hostState.connectedCount),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = stringResource(R.string.dashboard_summary_submitted, uiState.submittedCount),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = stringResource(R.string.dashboard_summary_violations, uiState.totalViolationsCount),
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (uiState.totalViolationsCount > 0) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    SusmuSecondaryButton(
                        text = stringResource(R.string.dashboard_report_button),
                        onClick = {
                            viewModel.exportReport(context) { intent ->
                                context.startActivity(intent)
                            }
                        }
                    )
                }
            }

            if (hostState.connectedStudents.isEmpty()) {
                item(key = "empty_students") {
                    SusmuCard {
                        Text(
                            text = stringResource(R.string.dashboard_students_empty),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(hostState.connectedStudents, key = { it.attemptId }) { student ->
                    StudentLiveCard(
                        student = student,
                        onClick = { viewModel.selectStudent(student.attemptId) }
                    )
                }
            }
        }
    }

    uiState.selectedStudent?.let { selected ->
        StudentAttemptDetailSheet(
            student = selected,
            attemptRecord = uiState.selectedAttemptRecord,
            onForceFinish = { viewModel.forceFinishStudent(selected.attemptId) },
            onOverrideQuestion = { questionId, accepted ->
                viewModel.overrideQuestionResult(selected.attemptId, questionId, accepted)
            },
            onDismiss = viewModel::dismissStudentDetail
        )
    }

    if (uiState.showFinishConfirm) {
        AlertDialog(
            onDismissRequest = viewModel::dismissFinishSession,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(
                    text = stringResource(R.string.dashboard_finish_confirm_title),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.dashboard_finish_confirm_message),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SusmuPrimaryButton(
                        text = stringResource(R.string.dashboard_finish),
                        onClick = { viewModel.confirmFinishSession(context, onFinished) }
                    )
                    SusmuSecondaryButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = viewModel::dismissFinishSession
                    )
                }
            }
        )
    }
}

@Composable
private fun StudentLiveCard(
    student: ConnectedStudentState,
    onClick: () -> Unit
) {
    val deviceLabel = stringResource(
        when (student.clientPlatform) {
            ClientPlatform.ANDROID_APK -> R.string.dashboard_device_app
            ClientPlatform.WEB_IOS -> R.string.dashboard_device_browser
        }
    )

    SusmuCard(onClick = onClick) {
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
                    text = student.studentName,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "${student.studentGroup} · $deviceLabel",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (student.isFinished && student.score != null && student.maxScore != null && student.grade != null) {
                Text(
                    text = stringResource(
                        R.string.dashboard_score_grade,
                        student.score,
                        student.maxScore,
                        student.grade
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            } else {
                Text(
                    text = stringResource(
                        R.string.dashboard_progress,
                        student.answeredCount,
                        student.totalQuestions
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (student.violations.isNotEmpty() || student.needsManualReview) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (student.violations.isNotEmpty()) {
                    StatusBadge(
                        status = SusmuStatus.ERROR,
                        labelOverride = stringResource(
                            R.string.dashboard_violations_badge,
                            student.violations.size
                        )
                    )
                }
                if (student.needsManualReview) {
                    StatusBadge(status = SusmuStatus.REVIEW)
                }
            }
        }
    }
}
