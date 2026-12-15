package org.crdroid.memorycenter.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.crdroid.memorycenter.MemoryCenterApplication
import org.crdroid.memorycenter.ui.theme.MemoryCenterTheme

private enum class MemoryCenterTab(val label: String, val icon: ImageVector) {
    DASHBOARD("Dashboard", Icons.Rounded.Memory),
    CLEANER("Cleaner", Icons.Rounded.CleaningServices),
    APPS("Apps", Icons.Rounded.Apps),
    POLICIES("Policies", Icons.Rounded.Tune),
}

class MainActivity : ComponentActivity() {

    private val viewModel: MemoryCenterViewModel by viewModels {
        MemoryCenterViewModel.Factory((application as MemoryCenterApplication).container)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            MemoryCenterTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                MemoryCenterRoot(
                    state = state,
                    viewModel = viewModel,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MemoryCenterRoot(
    state: MemoryCenterUiState,
    viewModel: MemoryCenterViewModel,
) {
    var activeTab by rememberSaveable { mutableStateOf(MemoryCenterTab.DASHBOARD) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.statusBannerMessage) {
        val msg = state.statusBannerMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissBanner()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Memory Center", fontWeight = FontWeight.Bold)
                        Text(
                            text = "crDroid 12.14 • Redmi 9T (chime)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.refreshAll() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh telemetry")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                MemoryCenterTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            val compat = state.compatibility
            if (compat != null && !compat.isSupported) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                    ),
                ) {
                    Text(
                        text = compat.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            when (activeTab) {
                MemoryCenterTab.DASHBOARD -> DashboardScreen(state = state)
                MemoryCenterTab.CLEANER -> CleanerScreen(
                    state = state,
                    onSelectMode = viewModel::setCleanupMode,
                    onCleanNow = viewModel::runCleanMemory,
                )
                MemoryCenterTab.APPS -> AppsScreen(
                    state = state,
                    onSelectCategory = viewModel::setAppFilter,
                    onSearchChange = viewModel::setSearchQuery,
                    onSetSleepState = viewModel::setPackageSleepState,
                    onToggleCleanerExclusion = viewModel::toggleCleanerExclusion,
                )
                MemoryCenterTab.POLICIES -> PoliciesScreen(
                    state = state,
                    onSelectProfile = viewModel::selectPerformanceProfile,
                    onUpdateSleepSettings = viewModel::updateSleepSettings,
                    onUpdateAutoClean = viewModel::updateAutoCleanEnabled,
                    onEmergencyDisable = viewModel::emergencyDisableAll,
                    onExportDiagnostics = viewModel::exportDiagnosticJson,
                )
            }
        }
    }
}
