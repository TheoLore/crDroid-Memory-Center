package org.crdroid.memorycenter.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.crdroid.memorycenter.performance.PerformanceProfile
import org.crdroid.memorycenter.performance.TuningParameters
import kotlin.math.roundToInt

@Composable
fun PoliciesScreen(
    state: MemoryCenterUiState,
    onSelectProfile: (PerformanceProfile, TuningParameters?) -> Unit,
    onUpdateSleepSettings: (Boolean?, Int?, Int?, Boolean?) -> Unit,
    onUpdateAutoClean: (Boolean) -> Unit,
    onEmergencyDisable: () -> Unit,
    onExportDiagnostics: () -> String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val compat = state.compatibility
    val supported = compat?.isSupported == true
    val perf = state.performanceState
    val sleepCfg = state.sleepConfig

    var manualCached by remember(perf.manualParameters.maxCachedProcesses) {
        mutableFloatStateOf(perf.manualParameters.maxCachedProcesses.toFloat())
    }
    var manualDebounceSec by remember(perf.manualParameters.freezeDebounceMs) {
        mutableFloatStateOf((perf.manualParameters.freezeDebounceMs / 1000L).toFloat())
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionCard(
                title = "ROM & Device Compatibility Gate",
                subtitle = compat?.summary ?: "Checking device build…",
            ) {
                compat?.checks?.forEach { check ->
                    MetricRow(
                        label = "${if (check.passed) "✓" else "✗"} ${check.label}",
                        value = check.actual,
                        hint = "Required: ${check.expected}",
                    )
                }
                state.privilegeStatus?.let { priv ->
                    MetricRow("Integration Mode", priv.modeLabel)
                }
                if (state.kernelVersion.isNotBlank()) {
                    MetricRow("Kernel", state.kernelVersion.take(48))
                }
            }
        }

        item {
            SectionCard(
                title = "Memory Management Profile",
                subtitle = perf.lastAppliedSummary,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PerformanceProfile.entries.take(3).forEach { profile ->
                        FilterChip(
                            selected = perf.profile == profile,
                            onClick = { if (supported) onSelectProfile(profile, null) },
                            label = { Text(profile.name.lowercase().replaceFirstChar { it.uppercase() }) },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PerformanceProfile.entries.drop(3).forEach { profile ->
                        FilterChip(
                            selected = perf.profile == profile,
                            onClick = { if (supported) onSelectProfile(profile, null) },
                            label = { Text(profile.name.lowercase().replaceFirstChar { it.uppercase() }) },
                        )
                    }
                }

                if (perf.profile == PerformanceProfile.MANUAL) {
                    Text("Max Cached Processes: ${manualCached.roundToInt()}", style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = manualCached,
                        onValueChange = { manualCached = it },
                        valueRange = 12f..48f,
                    )
                    Text("Freezer Debounce: ${manualDebounceSec.roundToInt()}s", style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = manualDebounceSec,
                        onValueChange = { manualDebounceSec = it },
                        valueRange = 30f..600f,
                    )
                    Button(
                        onClick = {
                            onSelectProfile(
                                PerformanceProfile.MANUAL,
                                perf.manualParameters.copy(
                                    maxCachedProcesses = manualCached.roundToInt(),
                                    freezeDebounceMs = manualDebounceSec.roundToInt() * 1000L,
                                ),
                            )
                        },
                        enabled = supported,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Apply Manual Parameters") }
                }
            }
        }

        item {
            SectionCard(
                title = "Deep Sleep & Automatic Rules",
                subtitle = "Uses Android App Standby Buckets & AppOps without polling loops",
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Auto-sleep unused apps", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = sleepCfg.autoSleepEnabled,
                        onCheckedChange = { onUpdateSleepSettings(it, null, null, null) },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Restrict background metered net on Deep Sleep", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = sleepCfg.restrictNetworkOnDeepSleep,
                        onCheckedChange = { onUpdateSleepSettings(null, null, null, it) },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Auto-clean under high PSI pressure", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = state.cleanerPreferences.autoCleanOnHighPressure,
                        onCheckedChange = onUpdateAutoClean,
                    )
                }
                MetricRow("Sleeping / Deep Sleeping Threshold", "${sleepCfg.sleepingInactivityDays}d / ${sleepCfg.deepSleepingInactivityDays}d")
            }
        }

        item {
            SectionCard(
                title = "Safety Recovery & Diagnostics",
                subtitle = "Instant rollback clears all DeviceConfig overrides back to stock crDroid defaults",
            ) {
                Button(
                    onClick = onEmergencyDisable,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Emergency Disable & Restore Defaults", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        val report = onExportDiagnostics()
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/json"
                            putExtra(Intent.EXTRA_SUBJECT, "crDroid Memory Center Diagnostic Report")
                            putExtra(Intent.EXTRA_TEXT, report)
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "Export Memory Center Diagnostics"))
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Export Diagnostics JSON")
                }
            }
        }

        items(state.diagnosticEvents.take(20)) { ev ->
            SectionCard(
                title = "[${ev.level}] ${ev.component} • ${ev.action}",
                subtitle = Formatters.formatTimestamp(ev.timestampEpochMs),
            ) {
                Text(ev.message, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
