package org.crdroid.memorycenter.service

import android.app.PendingIntent
import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.crdroid.memorycenter.MemoryCenterApplication
import org.crdroid.memorycenter.ui.MainActivity
import kotlin.math.roundToInt

/**
 * Quick Settings tile showing live physical RAM utilization and opening Memory Center.
 */
class MemoryCenterTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        super.onStartListening()
        val app = applicationContext as? MemoryCenterApplication ?: return
        scope.launch {
            val snapshot = app.container.snapshotSource.captureSnapshot(includeProcesses = false)
            val compatibility = app.container.evaluateCompatibility()
            val tile = qsTile ?: return@launch
            val usedPct = snapshot.memInfo.usedPercent.roundToInt()
            val availMb = snapshot.memInfo.memAvailableBytes / (1024L * 1024L)
            tile.state = if (compatibility.isSupported) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.label = "Memory Center"
            tile.subtitle = if (compatibility.isSupported) "$usedPct% used • ${availMb}MB free" else "Unsupported ROM"
            tile.updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        startActivityAndCollapse(pending)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
