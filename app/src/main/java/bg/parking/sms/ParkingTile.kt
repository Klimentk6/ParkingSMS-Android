package bg.parking.sms

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Quick settings tile: shows whether parking is running and opens the app. */
class ParkingTile : TileService() {
    override fun onStartListening() {
        val tile = qsTile ?: return
        val s = Plan.state(this)
        val now = System.currentTimeMillis()
        val ongoing = s.isOngoing(now)
        tile.state = if (ongoing) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "Parking"
        if (Build.VERSION.SDK_INT >= 29) {
            tile.subtitle = when {
                s.scheduled -> "Starts ${formatDayTime(s.nextAt, now)}"
                ongoing -> "Until ${formatTime(s.paidEnd)}"
                else -> "Off"
            }
        }
        tile.updateTile()
    }

    @Suppress("DEPRECATION")
    override fun onClick() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 11, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        fun requestUpdate(c: Context) {
            try {
                requestListeningState(c, ComponentName(c, ParkingTile::class.java))
            } catch (_: Exception) {
                // The tile is not added or the system refused; nothing to update.
            }
        }
    }
}
