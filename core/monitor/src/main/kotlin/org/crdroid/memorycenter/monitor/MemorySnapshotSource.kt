package org.crdroid.memorycenter.monitor

/** Abstraction over live memory telemetry sampling for testability and clean separation. */
interface MemorySnapshotSource {
    suspend fun captureSnapshot(includeProcesses: Boolean = true): MemorySnapshot
}
