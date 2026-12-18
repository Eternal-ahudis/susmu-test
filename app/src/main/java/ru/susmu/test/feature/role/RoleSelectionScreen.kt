package ru.susmu.test.feature.role

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import ru.susmu.test.R
import ru.susmu.test.core.storage.ThemePreferenceStore
import ru.susmu.test.core.ui.components.SusmuBrandHeader
import ru.susmu.test.core.ui.components.SusmuCard
import ru.susmu.test.core.ui.components.SusmuPrimaryButton
import ru.susmu.test.core.ui.components.SusmuSecondaryButton
import ru.susmu.test.core.ui.theme.MontserratFontFamily

@Composable
fun RoleSelectionScreen(
    onSelectStudent: () -> Unit,
    onSelectTeacher: () -> Unit,
    viewModel: RoleSelectionViewModel = koinViewModel(),
    themePreferenceStore: ThemePreferenceStore = koinInject()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val themeMode by themePreferenceStore.themeMode.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            SusmuBrandHeader(
                themeMode = themeMode,
                onToggleTheme = { themePreferenceStore.cycleThemeMode() }
            )

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.TopCenter
            ) {
                val isTablet = maxWidth >= 600.dp

                Column(
                    modifier = Modifier
                        .then(
                            if (isTablet) {
                                Modifier
                                    .widthIn(max = 840.dp)
                                    .fillMaxWidth()
                                    .padding(horizontal = 32.dp, vertical = 28.dp)
                            } else {
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 20.dp)
                            }
                        ),
                    verticalArrangement = Arrangement.spacedBy(if (isTablet) 20.dp else 16.dp)
                ) {
                    Text(
                        text = stringResource(R.string.role_choose_mode),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (isTablet) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            TabletRoleCard(
                                title = stringResource(R.string.role_student_title),
                                description = stringResource(R.string.role_student_desc),
                                icon = Icons.Default.School,
                                actionLabel = stringResource(R.string.role_action_proceed),
                                isProtected = false,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .heightIn(min = 200.dp),
                                onClick = { viewModel.onStudentClicked(onSelectStudent) }
                            )

                            TabletRoleCard(
                                title = stringResource(R.string.role_teacher_title),
                                description = stringResource(R.string.role_teacher_desc),
                                icon = Icons.Default.Person,
                                actionLabel = stringResource(R.string.role_action_by_pin),
                                isProtected = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .heightIn(min = 200.dp),
                                onClick = viewModel::onTeacherClicked
                            )
                        }
                    } else {
                        CompactRoleCard(
                            title = stringResource(R.string.role_student_title),
                            description = stringResource(R.string.role_student_desc),
                            icon = Icons.Default.School,
                            pinBadgeText = null,
                            onClick = { viewModel.onStudentClicked(onSelectStudent) }
                        )

                        CompactRoleCard(
                            title = stringResource(R.string.role_teacher_title),
                            description = stringResource(R.string.role_teacher_desc),
                            icon = Icons.Default.Person,
                            pinBadgeText = stringResource(R.string.role_teacher_pin_badge),
                            onClick = viewModel::onTeacherClicked
                        )
                    }
                }
            }
        }
    }

    if (uiState.pinDialogMode != PinDialogMode.NONE) {
        TeacherPinDialog(
            state = uiState,
            onPinChange = viewModel::onPinInputChanged,
            onConfirmPinChange = viewModel::onConfirmPinInputChanged,
            onConfirm = { viewModel.submitPin(onSelectTeacher) },
            onDismiss = viewModel::onDismissPinDialog
        )
    }
}

@Composable
private fun TabletRoleCard(
    title: String,
    description: String,
    icon: ImageVector,
    actionLabel: String,
    isProtected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    SusmuCard(
        modifier = modifier,
        onClick = onClick,
        fillMaxHeight = true
    ) {
        Surface(
            modifier = Modifier.size(48.dp),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primaryContainer
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(26.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = title,
            fontFamily = MontserratFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            lineHeight = 26.sp,
            color = MaterialTheme.colorScheme.onSurface
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = description,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.height(16.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isProtected) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun CompactRoleCard(
    title: String,
    description: String,
    icon: ImageVector,
    pinBadgeText: String?,
    onClick: () -> Unit
) {
    SusmuCard(onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                modifier = Modifier.size(52.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = title,
                        fontFamily = MontserratFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        lineHeight = 26.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!pinBadgeText.isNullOrBlank()) {
                        PinBadge(text = pinBadgeText)
                    }
                }

                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun PinBadge(text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.primaryContainer
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
private fun TeacherPinDialog(
    state: RoleSelectionUiState,
    onPinChange: (String) -> Unit,
    onConfirmPinChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val isSetup = state.pinDialogMode == PinDialogMode.SETUP_FIRST_TIME
    val titleRes = if (isSetup) R.string.pin_setup_title else R.string.pin_verify_title
    val subtitleRes = if (isSetup) R.string.pin_setup_subtitle else R.string.pin_verify_subtitle
    val errorText = when (state.pinError) {
        PinValidationError.LENGTH -> stringResource(R.string.pin_error_length)
        PinValidationError.MISMATCH -> stringResource(R.string.pin_error_mismatch)
        PinValidationError.WRONG -> stringResource(R.string.pin_error_wrong)
        null -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(16.dp),
        title = {
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(subtitleRes),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = state.pinInput,
                    onValueChange = onPinChange,
                    label = { Text(stringResource(R.string.pin_field_label)) },
                    singleLine = true,
                    isError = errorText != null,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )

                if (isSetup) {
                    OutlinedTextField(
                        value = state.confirmPinInput,
                        onValueChange = onConfirmPinChange,
                        label = { Text(stringResource(R.string.pin_confirm_field_label)) },
                        singleLine = true,
                        isError = errorText != null,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (errorText != null) {
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SusmuPrimaryButton(
                    text = stringResource(if (isSetup) R.string.action_save else R.string.action_enter),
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
