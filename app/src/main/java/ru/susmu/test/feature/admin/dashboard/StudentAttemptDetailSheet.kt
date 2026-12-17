package ru.susmu.test.feature.admin.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.susmu.test.R
import ru.susmu.test.core.model.ClientPlatform
import ru.susmu.test.core.model.ViolationType
import ru.susmu.test.core.server.ConnectedStudentState
import ru.susmu.test.core.storage.mapper.AttemptRecord
import ru.susmu.test.core.ui.components.SusmuCard
import ru.susmu.test.core.ui.components.SusmuPrimaryButton
import ru.susmu.test.core.ui.components.SusmuSecondaryButton
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentAttemptDetailSheet(
    student: ConnectedStudentState,
    attemptRecord: AttemptRecord?,
    onForceFinish: () -> Unit,
    onOverrideQuestion: (String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val deviceLabel = stringResource(
        when (student.clientPlatform) {
            ClientPlatform.ANDROID_APK -> R.string.dashboard_device_app
            ClientPlatform.WEB_IOS -> R.string.dashboard_device_browser
        }
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = student.studentName,
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = "${student.studentGroup} · $deviceLabel",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
                }
            }

            if (!student.isFinished) {
                SusmuSecondaryButton(
                    text = stringResource(R.string.student_detail_force_finish),
                    onClick = onForceFinish
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Хронология нарушений
            Text(
                text = stringResource(R.string.student_detail_violations_title),
                style = MaterialTheme.typography.titleMedium
            )
            if (student.violations.isEmpty()) {
                Text(
                    text = stringResource(R.string.student_detail_no_violations),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    student.violations.forEach { event ->
                        val timeText = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(event.timestamp))
                        val reasonText = stringResource(
                            when (event.type) {
                                ViolationType.APP_BACKGROUNDED -> R.string.violation_app_backgrounded
                                ViolationType.FOCUS_LOST -> R.string.violation_focus_lost
                                ViolationType.PIN_EXITED -> R.string.violation_pin_exited
                                ViolationType.SCREEN_OFF -> R.string.violation_screen_off
                                ViolationType.TAB_SWITCHED -> R.string.violation_tab_switched
                            }
                        )
                        Text(
                            text = stringResource(
                                R.string.violation_timeline_entry,
                                timeText,
                                event.questionIndex + 1,
                                reasonText
                            ),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            // Блок спорных ответов
            val disputedItems = attemptRecord?.result?.questionResults
                ?.filter { it.needsManualReview }
                .orEmpty()

            if (disputedItems.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    text = stringResource(R.string.student_detail_disputed_title),
                    style = MaterialTheme.typography.titleMedium
                )
                disputedItems.forEach { item ->
                    SusmuCard {
                        if (item.questionText.isNotBlank()) {
                            Text(
                                text = item.questionText,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                        Text(
                            text = stringResource(
                                R.string.student_detail_reference_label,
                                item.matchedReference.orEmpty()
                            ),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(
                                R.string.student_detail_answer_label,
                                item.studentAnswer.orEmpty()
                            ),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            SusmuPrimaryButton(
                                text = stringResource(R.string.student_detail_accept),
                                onClick = { onOverrideQuestion(item.questionId, true) },
                                modifier = Modifier.weight(1f)
                            )
                            SusmuSecondaryButton(
                                text = stringResource(R.string.student_detail_reject),
                                onClick = { onOverrideQuestion(item.questionId, false) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}
