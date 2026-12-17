package ru.susmu.test.feature.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.susmu.test.R
import ru.susmu.test.core.model.TestMode
import ru.susmu.test.core.storage.mapper.TestSummary
import ru.susmu.test.core.ui.components.SusmuPrimaryButton
import ru.susmu.test.core.ui.components.SusmuSecondaryButton
import ru.susmu.test.core.ui.theme.SusmuThemeTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionSetupBottomSheet(
    test: TestSummary,
    onFixErrors: (String) -> Unit,
    onStartSession: (String, TestMode) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var skipBrokenConfirmed by remember(test.id) { mutableStateOf(false) }
    var selectedMode by remember(test.id) { mutableStateOf(test.settings.mode) }
    val semantic = SusmuThemeTokens.semanticColors

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(R.string.session_setup_title),
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                text = test.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (test.invalidQuestionCount > 0 && !skipBrokenConfirmed) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = semantic.warningContainer,
                    contentColor = semantic.onWarningContainer
                ) {
                    Text(
                        text = stringResource(
                            R.string.session_setup_broken_warning,
                            test.invalidQuestionCount
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(16.dp)
                    )
                }

                SusmuPrimaryButton(
                    text = stringResource(R.string.session_setup_fix),
                    onClick = {
                        onDismiss()
                        onFixErrors(test.id)
                    }
                )

                SusmuSecondaryButton(
                    text = stringResource(R.string.session_setup_skip_and_start),
                    onClick = { skipBrokenConfirmed = true }
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.session_setup_mode_label),
                        style = MaterialTheme.typography.titleMedium
                    )
                    val modes = listOf(
                        TestMode.EXAM to R.string.session_mode_exam,
                        TestMode.FREE to R.string.session_mode_free
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        modes.forEachIndexed { idx, (mode, labelRes) ->
                            SegmentedButton(
                                selected = selectedMode == mode,
                                onClick = { selectedMode = mode },
                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = modes.size)
                            ) {
                                Text(
                                    text = stringResource(labelRes),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                SusmuPrimaryButton(
                    text = stringResource(R.string.session_setup_open_access),
                    onClick = { onStartSession(test.id, selectedMode) },
                    enabled = test.validQuestionCount > 0
                )
            }
        }
    }
}
