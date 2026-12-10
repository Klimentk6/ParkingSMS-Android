package bg.parking.sms;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {
    private EditText plateIn, intervalIn;
    private Button bigButton;
    private TextView status;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() { public void run() { refresh(); h.postDelayed(this, 5000); } };
    private final SimpleDateFormat fmt = new SimpleDateFormat("HH:mm", Locale.getDefault());

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        int pad = dp(20);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad * 2, pad, pad);

        SharedPreferences p = Plan.prefs(this);
        root.addView(label("Регистрационен номер"));
        plateIn = new EditText(this);
        plateIn.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        plateIn.setText(p.getString("plate", ""));
        plateIn.setHint("CB1234AB");
        root.addView(plateIn);

        root.addView(label("Интервал между SMS-ите (минути)"));
        intervalIn = new EditText(this);
        intervalIn.setInputType(InputType.TYPE_CLASS_NUMBER);
        intervalIn.setText(String.valueOf(p.getInt("interval", 58)));
        root.addView(intervalIn);

        bigButton = new Button(this);
        bigButton.setTextSize(28);
        bigButton.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(180));
        lp.topMargin = dp(24); lp.bottomMargin = dp(24);
        root.addView(bigButton, lp);
        bigButton.setOnClickListener(v -> onButton());

        status = new TextView(this);
        status.setTextSize(16);
        status.setTypeface(Typeface.MONOSPACE);
        root.addView(status);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
    }

    @Override protected void onResume() { super.onResume(); h.post(tick); }
    @Override protected void onPause() { super.onPause(); h.removeCallbacks(tick); }

    private void onButton() {
        if (Plan.prefs(this).getBoolean("active", false)) {
            new AlertDialog.Builder(this).setMessage("Да спра ли графика? Следващите SMS-и няма да бъдат пратени.")
                    .setPositiveButton("Спри", (d, w) -> { Plan.stop(this); refresh(); })
                    .setNegativeButton("Не", null).show();
            return;
        }
        String plate = plateIn.getText().toString().trim().toUpperCase(Locale.ROOT).replace(" ", "");
        if (plate.isEmpty()) { toast("Въведи регистрационен номер"); return; }
        int interval;
        try { interval = Integer.parseInt(intervalIn.getText().toString().trim()); } catch (Exception e) { interval = 0; }
        if (interval < 1 || interval > 240) { toast("Невалиден интервал"); return; }
        if (checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.SEND_SMS}, 1);
            return;
        }
        final int iv = interval;
        new AlertDialog.Builder(this)
                .setMessage("Старт за " + plate + "?\n\nСега: SMS към 1303, после по едно на всеки " + iv
                        + " мин.\n4 x 1303 → 1 x 1302 → 4 x 1303")
                .setPositiveButton("Старт", (d, w) -> { Plan.start(this, plate, iv); refresh(); })
                .setNegativeButton("Отказ", null).show();
    }

    @Override public void onRequestPermissionsResult(int rc, String[] perms, int[] res) {
        if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) onButton();
        else toast("Без разрешение за SMS приложението не може да работи");
    }

    private void refresh() {
        SharedPreferences p = Plan.prefs(this);
        boolean active = p.getBoolean("active", false);
        bigButton.setText(active ? "СТОП" : "СТАРТ");
        bigButton.setBackgroundColor(active ? 0xFFD32F2F : 0xFF2E7D32);
        bigButton.setTextColor(0xFFFFFFFF);
        plateIn.setEnabled(!active);
        intervalIn.setEnabled(!active);

        StringBuilder sb = new StringBuilder();
        int step = p.getInt("step", 0);
        long nextAt = p.getLong("nextAt", 0);
        int interval = p.getInt("interval", 58);
        for (int i = 0; i < Plan.NUMBERS.length; i++) {
            String zone = Plan.NUMBERS[i].equals("1302") ? "синя " : "зелена";
            sb.append(i + 1).append(". ").append(Plan.NUMBERS[i]).append(" ").append(zone).append("  ");
            String st = p.getString("status" + i, null);
            if (st != null) {
                sb.append(fmt.format(new Date(p.getLong("time" + i, 0)))).append(" ").append(st);
            } else if (active && nextAt > 0 && i >= step) {
                long t = nextAt + (long) (i - step) * interval * 60_000L;
                sb.append("~").append(fmt.format(new Date(t))).append(" чака");
            } else {
                sb.append("—");
            }
            sb.append('\n');
        }
        status.setText(sb.toString());
    }

    private TextView label(String s) { TextView t = new TextView(this); t.setText(s); t.setPadding(0, dp(12), 0, 0); return t; }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
