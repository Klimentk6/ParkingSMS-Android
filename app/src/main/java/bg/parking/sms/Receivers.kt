package bg.parking.sms

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Изпраща следващия SMS в уречения час. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) = Plan.sendStep(c)
}

/** Отбелязва дали SMS-ът е излязъл успешно. */
class SentReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        val i = intent.getIntExtra("i", -1)
        if (i < 0) return
        val st = if (resultCode == Activity.RESULT_OK) Plan.ST_OK else "${Plan.ST_FAIL} (код $resultCode)"
        Plan.prefs(c).edit().putString("status$i", st).commit()
    }
}

/** След рестарт на телефона възстановява графика. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val p = Plan.prefs(c)
        if (!p.getBoolean("active", false)) return
        val next = p.getLong("nextAt", 0)
        if (next <= System.currentTimeMillis()) Plan.sendStep(c) else Plan.schedule(c, next)
    }
}
