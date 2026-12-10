package bg.parking.sms;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class SentReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent intent) {
        int i = intent.getIntExtra("i", -1);
        if (i < 0) return;
        String st = getResultCode() == Activity.RESULT_OK ? Plan.ST_OK : Plan.ST_FAIL + " (код " + getResultCode() + ")";
        Plan.prefs(c).edit().putString("status" + i, st).commit();
    }
}
