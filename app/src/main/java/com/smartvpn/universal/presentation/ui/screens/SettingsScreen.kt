package com.smartvpn.universal.presentation.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.smartvpn.universal.domain.model.PerformanceProfile
import com.smartvpn.universal.presentation.viewmodel.MainViewModel

@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToManualImport: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0E17))
            .systemBarsPadding()
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White.copy(alpha = 0.9f)
                    )
                }
                Text(
                    text = "Engine Controls",
                    color = Color.White.copy(alpha = 0.95f),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }

            IconButton(
                onClick = onNavigateToManualImport,
                modifier = Modifier
                    .size(34.dp)
                    .background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(10.dp))
                    .border(1.dp, Color(0xFF26D0CE).copy(alpha = 0.4f), RoundedCornerShape(10.dp))
            ) {
                Icon(
                    imageVector = Icons.Rounded.UploadFile,
                    contentDescription = "Manual Import",
                    tint = Color(0xFF26D0CE),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Performance Profiles Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PerformanceProfile.entries.forEach { profile ->
                val selected = state.activeProfile == profile
                Text(
                    text = profile.displayName,
                    color = if (selected) Color(0xFF0A0E17) else Color.White.copy(alpha = 0.8f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .background(
                            if (selected) Color(0xFF00FFAA) else Color.White.copy(alpha = 0.07f),
                            RoundedCornerShape(10.dp)
                        )
                        .border(
                            1.dp,
                            if (selected) Color(0xFF00FFAA) else Color.White.copy(alpha = 0.16f),
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { viewModel.setPerformanceProfile(profile) }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SettingGlassTile(
                    title = "Kill Switch",
                    subtitle = "Hot-Standby Auto-Heal",
                    enabled = state.killSwitchEnabled,
                    onToggle = { viewModel.toggleKillSwitch(!state.killSwitchEnabled) }
                )
            }
            item {
                SettingGlassTile(
                    title = "Auto Failover",
                    subtitle = "Best CQS + APE Switch",
                    enabled = state.autoFailoverEnabled,
                    onToggle = { viewModel.toggleAutoFailover(!state.autoFailoverEnabled) }
                )
            }
            item {
                SettingGlassTile(
                    title = "Predictive CQS",
                    subtitle = "Trend: ${state.cqsTrend}",
                    enabled = state.predictiveCqsEnabled,
                    onToggle = { viewModel.togglePredictiveCqs(!state.predictiveCqsEnabled) }
                )
            }
            item {
                SettingGlassTile(
                    title = "MTU / MSS Probe",
                    subtitle = "MTU ${state.cellularMtu} / MSS ${state.cellularMss}",
                    enabled = state.cellularMtu <= 1360,
                    onToggle = { viewModel.toggleCellularMtu(state.cellularMtu > 1360) }
                )
            }
            item {
                SettingGlassTile(
                    title = "DPI Bypass",
                    subtitle = state.dpiProtocol,
                    enabled = state.dpiBypassActive,
                    onToggle = { viewModel.toggleDpiBypass(!state.dpiBypassActive) }
                )
            }
            item {
                SettingGlassTile(
                    title = "Data & Battery",
                    subtitle = if (state.dataSaverEnabled) "Saver 15s Poll" else "Normal 5s Poll",
                    enabled = state.dataSaverEnabled,
                    onToggle = { viewModel.toggleDataSaver(!state.dataSaverEnabled) }
                )
            }
            item {
                SettingGlassTile(
                    title = "Weak Signal",
                    subtitle = "Auto MTU <= 1320B",
                    enabled = state.weakSignalStabilizationEnabled,
                    onToggle = { viewModel.toggleWeakSignalStabilization(!state.weakSignalStabilizationEnabled) }
                )
            }
            item {
                SettingGlassTile(
                    title = "Shizuku ADB",
                    subtitle = if (state.shizukuReady) "Authorized" else "Tap to Authorize",
                    enabled = state.shizukuReady,
                    onToggle = { viewModel.requestShizukuAuthorization() }
                )
            }
            item {
                SettingGlassTile(
                    title = "Doze Exempt",
                    subtitle = if (state.isIgnoringBatteryOptimizations) "Unrestricted" else "Tap to Allow",
                    enabled = state.isIgnoringBatteryOptimizations,
                    onToggle = {
                        try {
                            val intent = Intent(
                                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:${context.packageName}")
                            )
                            context.startActivity(intent)
                        } catch (_: Exception) {
                        }
                    }
                )
            }
            item {
                SettingGlassTile(
                    title = "DNS DoH/DoT & RSA",
                    subtitle = "${state.activeDnsResolver} • RSA ${if (state.skillsVerified) "OK" else "ERR"}",
                    enabled = state.skillsVerified,
                    onToggle = { viewModel.refreshTelemetry() }
                )
            }
        }
    }
}

@Composable
private fun SettingGlassTile(
    title: String,
    subtitle: String,
    enabled: Boolean,
    onToggle: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
            .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)), RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (enabled) "AUTO" else "OFF",
                color = if (enabled) Color(0xFF00FFAA) else Color(0xFFFF3366),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
            IconButton(
                onClick = onToggle,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = if (enabled) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = "Toggle $title",
                    tint = if (enabled) Color(0xFF00FFAA) else Color.White.copy(alpha = 0.5f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = title,
            color = Color.White.copy(alpha = 0.92f),
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitle,
            color = Color.White.copy(alpha = 0.55f),
            fontSize = 11.sp
        )
    }
}
