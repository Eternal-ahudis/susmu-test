package ru.susmu.test.feature.student.join

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import ru.susmu.test.R
import ru.susmu.test.core.ui.components.StatusBadge
import ru.susmu.test.core.ui.components.SusmuCard
import ru.susmu.test.core.ui.components.SusmuPrimaryButton
import ru.susmu.test.core.ui.components.SusmuSecondaryButton
import ru.susmu.test.core.ui.components.SusmuStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JoinExamScreen(
    onBack: () -> Unit,
    onConnected: () -> Unit,
    viewModel: JoinExamViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.setScannerOpen(true)
        } else {
            viewModel.showCameraDeniedError()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.join_screen_title)) },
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
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SusmuSecondaryButton(
                text = stringResource(
                    if (uiState.isScannerOpen) R.string.join_hide_qr_button else R.string.join_scan_qr_button
                ),
                onClick = {
                    if (uiState.isScannerOpen) {
                        viewModel.setScannerOpen(false)
                    } else {
                        val hasPerm = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.CAMERA
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasPerm) {
                            viewModel.setScannerOpen(true)
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    }
                }
            )

            AnimatedVisibility(visible = uiState.isScannerOpen) {
                SusmuCard {
                    QrScannerView(onQrScanned = viewModel::onQrScanned)
                }
            }

            // Автоматически найденные экзамены в Wi-Fi
            SusmuCard {
                Text(
                    text = stringResource(R.string.join_discovered_title),
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (uiState.discoveredServers.isEmpty()) {
                    Text(
                        text = stringResource(R.string.join_discovered_searching),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        uiState.discoveredServers.forEach { server ->
                            val isSelected = uiState.selectedBaseUrl == server.baseUrl
                            SusmuCard(
                                onClick = { viewModel.selectDiscoveredServer(server) }
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = server.serviceName,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    if (isSelected) {
                                        StatusBadge(status = SusmuStatus.READY)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Поля подключения
            SusmuCard {
                OutlinedTextField(
                    value = uiState.fullName,
                    onValueChange = viewModel::onFullNameChanged,
                    label = { Text(stringResource(R.string.join_full_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = uiState.group,
                    onValueChange = viewModel::onGroupChanged,
                    label = { Text(stringResource(R.string.join_group_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = uiState.pinCode,
                    onValueChange = viewModel::onPinChanged,
                    label = { Text(stringResource(R.string.join_code_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = uiState.selectedBaseUrl,
                    onValueChange = viewModel::onAddressChanged,
                    label = { Text(stringResource(R.string.join_address_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            val errorDisplay = uiState.errorResId?.let { stringResource(it) } ?: uiState.errorText
            if (!errorDisplay.isNullOrBlank()) {
                Text(
                    text = errorDisplay,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error
                )
            }

            SusmuPrimaryButton(
                text = stringResource(
                    if (uiState.isConnecting) R.string.join_connecting else R.string.action_start
                ),
                onClick = { viewModel.joinAndStart(onConnected) },
                enabled = !uiState.isConnecting
            )
        }
    }
}
