package org.crdroid.memorycenter.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.crdroid.memorycenter.monitor.MemoryPressureLevel
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun DashboardScreen(
    state: MemoryCenterUiState,
    modifier: Modifier = Modifier,
) {
    val snapshot = state.snapshot
    if (snapshot == null) {
        Column(
            modifier = modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Reading kernel memory telemetry…", style = MaterialTheme.typography.bodyMedium)
        }
        return
    }

    val mem = snapshot.memInfo
    val animatedUsedFraction by animateFloatAsState(
        targetValue = (mem.usedPercent / 100f).coerceIn(0f, 1f),
        label = "ramUsageAnim",
    )

    val topApps = state.apps.filter { it.isRunning }.take(8)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionCard(
                title = "Physical RAM Overview",
                subtitle = "Non-overlapping kernel /proc/meminfo accounting",
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text(
                        text = "${mem.usedPercent.roundToInt()}% Active Working Set",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    AssistChip(
                        onClick = {},
                        label = { Text("Pressure: ${snapshot.pressureLevel}") },
                    )
                }
                LinearProgressIndicator(
                    progress = { animatedUsedFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp),
                    color = when (snapshot.pressureLevel) {
                        MemoryPressureLevel.CRITICAL -> MaterialTheme.colorScheme.error
                        MemoryPressureLevel.HIGH -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.primary
                    },
                )
                MetricRow("Total Physical RAM", Formatters.formatBytes(mem.memTotalBytes))
                MetricRow("Available RAM (MemAvailable)", Formatters.formatBytes(mem.memAvailableBytes), "Immediately usable without OOM kill")
                MetricRow("Active Working Used", Formatters.formatBytes(mem.usedBytes), "MemTotal - MemAvailable")
                MetricRow("Free Unallocated", Formatters.formatBytes(mem.memFreeBytes))
                MetricRow("Reclaimable Cache & Slab", Formatters.formatBytes(mem.reclaimableBytes), "SReclaimable + Inactive(file)")
                MetricRow("Page Cache (excl. Shmem)", Formatters.formatBytes(mem.pageCacheExclShmemBytes))
                MetricRow("Kernel Memory (Slab + Stack + PT + Vmalloc)", Formatters.formatBytes(mem.kernelMemoryBytes))
                MetricRow(
                    "User-space App PSS (System / User)",
                    "${Formatters.formatBytes(snapshot.systemProcessPssBytes)} / ${Formatters.formatBytes(snapshot.userAppPssBytes)}",
                    "Proportional set size; overlaps AnonPages/Shmem",
                )
            }
        }

        item {
            val psi = snapshot.psi
            SectionCard(
                title = "Memory Pressure (PSI) & Freezer",
                subtitle = "CPU load ${String.format(Locale.US, "%.2f / %.2f / %.2f", snapshot.cpuLoadAvg1m, snapshot.cpuLoadAvg5m, snapshot.cpuLoadAvg15m)}",
            ) {
                MetricRow("PSI some (10s / 60s / 300s)", "${psi.someAvg10}% / ${psi.someAvg60}% / ${psi.someAvg300}%")
                MetricRow("PSI full (10s / 60s / 300s)", "${psi.fullAvg10}% / ${psi.fullAvg60}% / ${psi.fullAvg300}%")
                MetricRow("Cached Apps Freezer", if (snapshot.freezerEnabled) "Enabled" else "Disabled")
                state.advisory?.let { adv ->
                    Text(
                        text = adv.recommendedAction,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            val zram = snapshot.zram
            SectionCard(
                title = "zRAM Compressed Swap",
                subtitle = if (zram.enabled) "Algorithm: ${zram.compAlgorithm}" else "zRAM inactive",
            ) {
                if (zram.enabled) {
                    val ratioStr = String.format(Locale.US, "%.2fx", zram.compressionRatio)
                    MetricRow("Allocated zRAM Disk", Formatters.formatBytes(zram.diskSizeBytes))
                    MetricRow("Original Data Compressed", Formatters.formatBytes(zram.origDataSizeBytes))
                    MetricRow("Physical RAM Used by zRAM", Formatters.formatBytes(zram.memUsedTotalBytes))
                    MetricRow("Effective Compression Ratio", ratioStr)
                    MetricRow("Swap Activity (in / out pages)", "${zram.swapInPages} / ${zram.swapOutPages}")
                } else {
                    Text("zRAM block device unavailable or unconfigured.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        item {
            Text(
                text = "Top Running Applications (by PSS)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }

        items(topApps, key = { it.packageName }) { app ->
            SectionCard(
                title = app.label,
                subtitle = "${app.packageName} • ${app.importanceBucket ?: "IDLE"}",
            ) {
                MetricRow(
                    label = if (app.isSystemApp) "System App" else "User App",
                    value = Formatters.formatKb(app.ramPssKb),
                    hint = app.protectionReason ?: "Sleep state: ${app.sleepState}",
                )
            }
        }
    }
}
