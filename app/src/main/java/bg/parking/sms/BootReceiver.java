package bg.parking.sms;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/** След рестарт на телефона възстановява графика. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        SharedPreferences p = Plan.prefs(c);
        if (!p.getBoolean("active", false)) return;
        long next = p.getLong("nextAt", 0);
        if (next <= System.currentTimeMillis()) Plan.sendStep(c); else Plan.schedule(c, next);
    }
}
