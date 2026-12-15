package org.crdroid.memorycenter.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.crdroid.memorycenter.MemoryCenterContainer
import org.crdroid.memorycenter.apps.AppCategoryFilter
import org.crdroid.memorycenter.apps.ManagedAppEntry
import org.crdroid.memorycenter.apps.SleepState
import org.crdroid.memorycenter.compatibility.CompatibilityReport
import org.crdroid.memorycenter.diagnostics.DiagnosticEvent
import org.crdroid.memorycenter.engine.CleanerPreferences
import org.crdroid.memorycenter.engine.CleanupMode
import org.crdroid.memorycenter.engine.CleanupResult
import org.crdroid.memorycenter.monitor.MemorySnapshot
import org.crdroid.memorycenter.performance.AdaptiveAdvisory
import org.crdroid.memorycenter.performance.PerformancePolicyState
import org.crdroid.memorycenter.performance.PerformanceProfile
import org.crdroid.memorycenter.performance.TuningParameters
import org.crdroid.memorycenter.sleep.SleepActionOutcome
import org.crdroid.memorycenter.sleep.SleepConfig
import org.crdroid.memorycenter.system.PlatformActionResult
import org.crdroid.memorycenter.system.PrivilegeStatus

/** Immutable UI state powering all four Memory Center tabs. */
data class MemoryCenterUiState(
    val isLoading: Boolean = true,
    val isCleaning: Boolean = false,
    val compatibility: CompatibilityReport? = null,
    val privilegeStatus: PrivilegeStatus? = null,
    val kernelVersion: String = "",
    val snapshot: MemorySnapshot? = null,
    val apps: List<ManagedAppEntry> = emptyList(),
    val filteredApps: List<ManagedAppEntry> = emptyList(),
    val selectedCategory: AppCategoryFilter = AppCategoryFilter.ALL,
    val appSearchQuery: String = "",
    val sleepConfig: SleepConfig = SleepConfig(),
    val cleanerPreferences: CleanerPreferences = CleanerPreferences(),
    val selectedCleanupMode: CleanupMode = CleanupMode.SMART,
    val latestCleanupResult: CleanupResult? = null,
    val performanceState: PerformancePolicyState = PerformancePolicyState(),
    val advisory: AdaptiveAdvisory? = null,
    val diagnosticEvents: List<DiagnosticEvent> = emptyList(),
    val statusBannerMessage: String? = null,
)

class MemoryCenterViewModel(
    private val container: MemoryCenterContainer,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MemoryCenterUiState())
    val uiState: StateFlow<MemoryCenterUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            container.logger.events.collect { events ->
                _uiState.update { it.copy(diagnosticEvents = events.asReversed()) }
            }
        }
        refreshAll()
    }

    fun refreshAll() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val compatibility = container.evaluateCompatibility()
            val privilege = container.platformBridge.auditPrivileges()
            val kernel = container.platformBridge.readKernelVersion()
            val snapshot = container.snapshotSource.captureSnapshot(includeProcesses = true)
            val sleepCfg = container.sleepStore.load()
            val cleanerPrefs = container.cleanerStore.load()
            val perfState = container.performanceStore.load()

            val inventory = container.appInventoryService.buildInventory(
                snapshot = snapshot,
                sleepStates = sleepCfg.packageStates,
                cleanerExclusions = cleanerPrefs.excludedPackages,
            )

            val signals = container.platformBridge.readLiveProtectionSignals()
            val fgApp = inventory.firstOrNull { it.packageName == signals.foregroundPackage }
            val advisory = container.performanceController.evaluateAdvisory(
                snapshot = snapshot,
                signals = signals,
                isForegroundGame = fgApp?.isGame == true,
            )

            _uiState.update { current ->
                current.copy(
                    isLoading = false,
                    compatibility = compatibility,
                    privilegeStatus = privilege,
                    kernelVersion = kernel,
                    snapshot = snapshot,
                    apps = inventory,
                    filteredApps = container.appInventoryService.filter(
                        inventory,
                        current.selectedCategory,
                        current.appSearchQuery,
                    ),
                    sleepConfig = sleepCfg,
                    cleanerPreferences = cleanerPrefs,
                    latestCleanupResult = current.latestCleanupResult ?: cleanerPrefs.history.firstOrNull(),
                    performanceState = perfState,
                    advisory = advisory,
                )
            }
        }
    }

    fun setAppFilter(category: AppCategoryFilter) {
        _uiState.update { state ->
            state.copy(
                selectedCategory = category,
                filteredApps = container.appInventoryService.filter(state.apps, category, state.appSearchQuery),
            )
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { state ->
            state.copy(
                appSearchQuery = query,
                filteredApps = container.appInventoryService.filter(state.apps, state.selectedCategory, query),
            )
        }
    }

    fun setCleanupMode(mode: CleanupMode) {
        _uiState.update { it.copy(selectedCleanupMode = mode) }
    }

    fun runCleanMemory() {
        val compat = _uiState.value.compatibility ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isCleaning = true) }
            val result = container.cleanerEngine.cleanMemory(
                inventory = _uiState.value.apps,
                compatibility = compat,
                mode = _uiState.value.selectedCleanupMode,
            )
            _uiState.update {
                it.copy(
                    isCleaning = false,
                    latestCleanupResult = result,
                    statusBannerMessage = result.explanation,
                )
            }
            refreshAll()
        }
    }

    fun setPackageSleepState(app: ManagedAppEntry, targetState: SleepState, allowOverride: Boolean = false) {
        val compat = _uiState.value.compatibility ?: return
        viewModelScope.launch {
            val outcome = container.sleepManager.setPackageSleepState(app, targetState, compat, allowOverride)
            val msg = when (outcome) {
                is SleepActionOutcome.Applied ->
                    "${app.label} set to ${outcome.newState}. ${outcome.warnings.joinToString(" ")}".trim()
                is SleepActionOutcome.Blocked -> outcome.reason
            }
            _uiState.update { it.copy(statusBannerMessage = msg) }
            refreshAll()
        }
    }

    fun toggleCleanerExclusion(packageName: String) {
        viewModelScope.launch {
            val current = container.cleanerStore.load()
            val updated = if (packageName in current.excludedPackages) {
                current.excludedPackages - packageName
            } else {
                current.excludedPackages + packageName
            }
            container.cleanerStore.save(current.copy(excludedPackages = updated))
            refreshAll()
        }
    }

    fun selectPerformanceProfile(profile: PerformanceProfile, manualParams: TuningParameters? = null) {
        val compat = _uiState.value.compatibility ?: return
        viewModelScope.launch {
            val result = container.performanceController.applyProfile(profile, compat, manualParams)
            val msg = when (result) {
                is PlatformActionResult.Success -> result.value.lastAppliedSummary
                is PlatformActionResult.PermissionDenied -> result.detail
                is PlatformActionResult.Failed -> result.reason
            }
            _uiState.update { it.copy(statusBannerMessage = msg) }
            refreshAll()
        }
    }

    fun updateSleepSettings(
        autoSleepEnabled: Boolean? = null,
        sleepingDays: Int? = null,
        deepSleepingDays: Int? = null,
        restrictNetworkOnDeepSleep: Boolean? = null,
    ) {
        viewModelScope.launch {
            val cur = container.sleepStore.load()
            val next = cur.copy(
                autoSleepEnabled = autoSleepEnabled ?: cur.autoSleepEnabled,
                sleepingInactivityDays = sleepingDays ?: cur.sleepingInactivityDays,
                deepSleepingInactivityDays = deepSleepingDays ?: cur.deepSleepingInactivityDays,
                restrictNetworkOnDeepSleep = restrictNetworkOnDeepSleep ?: cur.restrictNetworkOnDeepSleep,
            )
            container.sleepStore.save(next)
            _uiState.update { it.copy(sleepConfig = next) }
        }
    }

    fun updateAutoCleanEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val cur = container.cleanerStore.load()
            val next = cur.copy(autoCleanOnHighPressure = enabled)
            container.cleanerStore.save(next)
            _uiState.update { it.copy(cleanerPreferences = next) }
        }
    }

    fun emergencyDisableAll() {
        viewModelScope.launch {
            val resetState = container.performanceController.emergencyDisableAndRestore()
            _uiState.update {
                it.copy(
                    performanceState = resetState,
                    statusBannerMessage = resetState.lastAppliedSummary,
                )
            }
            refreshAll()
        }
    }

    fun exportDiagnosticJson(): String {
        val snap = _uiState.value.compatibility?.snapshot
        val summary = buildMap {
            if (snap != null) {
                put("device", snap.productDevice)
                put("romTarget", snap.crdroidDevice.ifBlank { snap.buildProduct })
                put("crdroid", snap.crdroidBuildVersion)
                put("sdk", snap.sdkInt.toString())
                put("platform", snap.boardPlatform)
            }
            put("kernel", _uiState.value.kernelVersion)
            put("privilege", _uiState.value.privilegeStatus?.modeLabel.orEmpty())
        }
        return container.logger.exportJson(summary)
    }

    fun dismissBanner() {
        _uiState.update { it.copy(statusBannerMessage = null) }
    }

    class Factory(private val container: MemoryCenterContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            MemoryCenterViewModel(container) as T
    }
}
