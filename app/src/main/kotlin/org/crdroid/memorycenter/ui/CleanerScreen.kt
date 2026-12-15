package org.crdroid.memorycenter.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.crdroid.memorycenter.engine.CleanupMode

@Composable
fun CleanerScreen(
    state: MemoryCenterUiState,
    onSelectMode: (CleanupMode) -> Unit,
    onCleanNow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val supported = state.compatibility?.isSupported == true
    val latest = state.latestCleanupResult
    val history = state.cleanerPreferences.history
    val protectedCount = state.apps.count { it.protectionReason != null || it.excludedFromCleaner }
    val eligibleBgCount = state.apps.count { it.isBackgroundRunning && it.canAutoClean }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionCard(
                title = "Smart RAM Cleaner",
                subtitle = "Reclaims eligible background memory while preserving filesystem cache, active calls, media, IMEs, VPNs, and games.",
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CleanupMode.entries.forEach { mode ->
                        FilterChip(
                            selected = state.selectedCleanupMode == mode,
                            onClick = { onSelectMode(mode) },
                            label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) },
                        )
                    }
                }
                MetricRow("Eligible Background Apps", "$eligibleBgCount running")
                MetricRow("Protected & Excluded Apps", "$protectedCount guarded")

                Button(
                    onClick = onCleanNow,
                    enabled = supported && !state.isCleaning,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.isCleaning) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Text(
                            text = if (supported) "CLEAN MEMORY" else "CLEAN MEMORY (UNSUPPORTED ROM)",
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }

        if (latest != null) {
            item {
                SectionCard(
                    title = "Latest Cleanup Measurement",
                    subtitle = "${latest.mode} • ${Formatters.formatTimestamp(latest.timestampEpochMs)}",
                ) {
                    MetricRow("Available Before", Formatters.formatBytes(latest.beforeAvailableBytes))
                    MetricRow("Available After", Formatters.formatBytes(latest.afterAvailableBytes))
                    MetricRow("Measured Available Gain", "+${Formatters.formatBytes(latest.measuredAvailableGainBytes)}")
                    MetricRow("Pressure Before → After", "${latest.beforePressure} → ${latest.afterPressure}")
                    Text(
                        text = latest.explanation,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (state.cleanerPreferences.excludedPackages.isNotEmpty()) {
            item {
                SectionCard(
                    title = "Cleaner Exclusion List",
                    subtitle = "Skipped during all manual and automatic cleanup runs",
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        state.cleanerPreferences.excludedPackages.sorted().forEach { pkg ->
                            Text("• $pkg", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Cleanup History",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }

        items(history) { item ->
            SectionCard(
                title = "${item.mode} (+${Formatters.formatBytes(item.measuredAvailableGainBytes)})",
                subtitle = Formatters.formatTimestamp(item.timestampEpochMs),
            ) {
                Text(item.explanation, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
