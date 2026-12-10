package bg.parking.sms

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Fires when the next SMS is due. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) = Plan.sendStep(c)
}

/** Records whether an SMS left the phone successfully. */
class SentReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        val i = intent.getIntExtra("i", -1)
        if (i < 0) return
        val ok = resultCode == Activity.RESULT_OK
        Plan.prefs(c).edit()
            .putString("status$i", (if (ok) SmsStatus.SENT else SmsStatus.FAILED).name)
            .apply { if (!ok) putString("error$i", "code $resultCode") }
            .commit()
    }
}

/** Restores the schedule after the phone reboots. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val p = Plan.prefs(c)
        if (!p.getBoolean("active", false)) return
        val next = p.getLong("nextAt", 0)
        if (next <= System.currentTimeMillis()) Plan.sendStep(c) else Plan.schedule(c, next)
    }
}
