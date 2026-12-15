package org.crdroid.memorycenter.ui

import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import org.crdroid.memorycenter.apps.AppCategoryFilter
import org.crdroid.memorycenter.apps.AppSafetyTier
import org.crdroid.memorycenter.apps.ManagedAppEntry
import org.crdroid.memorycenter.apps.SleepState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppsScreen(
    state: MemoryCenterUiState,
    onSelectCategory: (AppCategoryFilter) -> Unit,
    onSearchChange: (String) -> Unit,
    onSetSleepState: (ManagedAppEntry, SleepState, Boolean) -> Unit,
    onToggleCleanerExclusion: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var inspectingApp by remember { mutableStateOf<ManagedAppEntry?>(null) }
    val supported = state.compatibility?.isSupported == true

    Column(modifier = modifier.fillMaxSize()) {
        OutlinedTextField(
            value = state.appSearchQuery,
            onValueChange = onSearchChange,
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            placeholder = { Text("Search apps or package names") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(AppCategoryFilter.entries) { category ->
                FilterChip(
                    selected = state.selectedCategory == category,
                    onClick = { onSelectCategory(category) },
                    label = { Text(categoryLabel(category)) },
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(state.filteredApps, key = { it.packageName }) { app ->
                AppListRow(
                    app = app,
                    onClick = { inspectingApp = app },
                )
            }
        }
    }

    val activeSheetApp = inspectingApp?.let { sel ->
        state.apps.firstOrNull { it.packageName == sel.packageName } ?: sel
    }
    if (activeSheetApp != null) {
        ModalBottomSheet(onDismissRequest = { inspectingApp = null }) {
            AppControlSheet(
                app = activeSheetApp,
                policiesSupported = supported,
                onSetSleepState = { target, allowOverride ->
                    onSetSleepState(activeSheetApp, target, allowOverride)
                },
                onToggleCleanerExclusion = {
                    onToggleCleanerExclusion(activeSheetApp.packageName)
                },
            )
        }
    }
}

@Composable
private fun AppListRow(
    app: ManagedAppEntry,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val iconBitmap = remember(app.packageName) {
        runCatching {
            val drawable: Drawable = context.packageManager.getApplicationIcon(app.packageName)
            drawable.toBitmap(width = 96, height = 96).asImageBitmap()
        }.getOrNull()
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap,
                    contentDescription = app.label,
                    modifier = Modifier.size(40.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = app.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        append(if (app.isBackgroundRunning) "BG active" else if (app.isRunning) "Running" else "Idle")
                        append(" • Last: ${Formatters.formatRelativeTime(app.lastUsedEpochMs)}")
                        if (app.protectionReason != null) append(" • ${app.protectionReason}")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = if (app.ramPssKb > 0) Formatters.formatKb(app.ramPssKb) else "0 MB",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                AssistChip(
                    onClick = onClick,
                    label = { Text(sleepLabel(app.sleepState)) },
                )
            }
        }
    }
}

@Composable
private fun AppControlSheet(
    app: ManagedAppEntry,
    policiesSupported: Boolean,
    onSetSleepState: (SleepState, Boolean) -> Unit,
    onToggleCleanerExclusion: () -> Unit,
) {
    val isCritical = app.safetyTier == AppSafetyTier.PROTECTED_CRITICAL
    val isEssential = app.safetyTier == AppSafetyTier.ESSENTIAL_SERVICE

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(app.label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        MetricRow("RAM Consumption (PSS)", Formatters.formatKb(app.ramPssKb))
        MetricRow("Standby Bucket / AppOps", "${app.standbyBucket} / ${if (app.appOpsRestricted) "Restricted" else "Allowed"}")
        MetricRow("Safety Tier", app.safetyTier.name)
        if (app.protectionReason != null) {
            Text(
                text = "Protected: ${app.protectionReason}. Sleep and deep sleep controls are locked for system stability.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        } else if (isEssential || app.isSystemApp) {
            Text(
                text = "System/essential component: inspect carefully before restricting background work.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Exclude from Smart Cleaner", style = MaterialTheme.typography.bodyMedium)
            Switch(checked = app.excludedFromCleaner, onCheckedChange = { onToggleCleanerExclusion() })
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = { onSetSleepState(SleepState.NORMAL, false) },
                enabled = policiesSupported,
                modifier = Modifier.weight(1f),
            ) { Text("Wake / Normal") }

            OutlinedButton(
                onClick = { onSetSleepState(SleepState.NEVER_SLEEPING, false) },
                enabled = policiesSupported,
                modifier = Modifier.weight(1f),
            ) { Text("Never Sleep") }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = { onSetSleepState(SleepState.SLEEPING, false) },
                enabled = policiesSupported && !isCritical,
                modifier = Modifier.weight(1f),
            ) { Text("Put to Sleep") }

            Button(
                onClick = { onSetSleepState(SleepState.DEEP_SLEEPING, isEssential) },
                enabled = policiesSupported && !isCritical,
                modifier = Modifier.weight(1f),
            ) { Text("Deep Sleep") }
        }
    }
}

private fun categoryLabel(cat: AppCategoryFilter): String = when (cat) {
    AppCategoryFilter.ALL -> "All"
    AppCategoryFilter.RUNNING -> "Running"
    AppCategoryFilter.BACKGROUND -> "Background"
    AppCategoryFilter.SLEEPING -> "Sleeping"
    AppCategoryFilter.DEEP_SLEEPING -> "Deep Sleeping"
    AppCategoryFilter.NEVER_SLEEPING -> "Never Sleeping"
    AppCategoryFilter.SYSTEM -> "System"
    AppCategoryFilter.RECENTLY_ACTIVE -> "Recently Active"
}

private fun sleepLabel(state: SleepState): String = when (state) {
    SleepState.NORMAL -> "Normal"
    SleepState.SLEEPING -> "Sleeping"
    SleepState.DEEP_SLEEPING -> "Deep Sleep"
    SleepState.NEVER_SLEEPING -> "Never Sleep"
}
