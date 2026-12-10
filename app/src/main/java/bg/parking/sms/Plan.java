package bg.parking.sms;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.telephony.SmsManager;

/** Графикът: 4 x 1303 (зелена), 1 x 1302 (синя), 4 x 1303 (зелена). Едно SMS на всеки интервал. */
public final class Plan {
    public static final String[] NUMBERS = {"1303", "1303", "1303", "1303", "1302", "1303", "1303", "1303", "1303"};
    public static final String ST_SENDING = "изпраща се…", ST_OK = "✓ изпратен", ST_FAIL = "✗ грешка";

    private Plan() {}

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("plan", Context.MODE_PRIVATE);
    }

    public static void start(Context c, String plate, int intervalMin) {
        SharedPreferences.Editor e = prefs(c).edit();
        for (int i = 0; i < NUMBERS.length; i++) { e.remove("status" + i); e.remove("time" + i); }
        e.putString("plate", plate).putInt("interval", intervalMin)
         .putInt("step", 0).putBoolean("active", true).putLong("nextAt", 0).commit();
        sendStep(c);
    }

    public static void stop(Context c) {
        alarmManager(c).cancel(alarmIntent(c));
        prefs(c).edit().putBoolean("active", false).putLong("nextAt", 0).commit();
    }

    /** Праща текущото SMS и насрочва следващото. */
    public static synchronized void sendStep(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.getBoolean("active", false)) return;
        int i = p.getInt("step", 0);
        if (i >= NUMBERS.length) { stop(c); return; }
        long now = System.currentTimeMillis();

        p.edit().putString("status" + i, ST_SENDING).putLong("time" + i, now).putInt("step", i + 1).commit();

        try {
            Intent sent = new Intent(c, SentReceiver.class).putExtra("i", i);
            PendingIntent sentPi = PendingIntent.getBroadcast(c, 100 + i, sent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            sms(c).sendTextMessage(NUMBERS[i], null, p.getString("plate", ""), sentPi, null);
        } catch (Exception ex) {
            p.edit().putString("status" + i, ST_FAIL + " (" + ex.getMessage() + ")").commit();
        }

        if (i + 1 < NUMBERS.length) {
            long next = now + p.getInt("interval", 58) * 60_000L;
            p.edit().putLong("nextAt", next).commit();
            schedule(c, next);
        } else {
            p.edit().putBoolean("active", false).putLong("nextAt", 0).commit();
        }
    }

    public static void schedule(Context c, long at) {
        AlarmManager am = alarmManager(c);
        PendingIntent pi = alarmIntent(c);
        boolean exactOk = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
        if (exactOk) {
            PendingIntent show = PendingIntent.getActivity(c, 1, new Intent(c, MainActivity.class),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            am.setAlarmClock(new AlarmManager.AlarmClockInfo(at, show), pi);
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }

    private static PendingIntent alarmIntent(Context c) {
        return PendingIntent.getBroadcast(c, 0, new Intent(c, AlarmReceiver.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static AlarmManager alarmManager(Context c) {
        return (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
    }

    @SuppressWarnings("deprecation")
    private static SmsManager sms(Context c) {
        return Build.VERSION.SDK_INT >= 31 ? c.getSystemService(SmsManager.class) : SmsManager.getDefault();
    }
}
