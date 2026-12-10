package bg.parking.sms

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var plateIn: EditText
    private lateinit var intervalIn: EditText
    private lateinit var bigButton: Button
    private lateinit var status: TextView
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() { refresh(); handler.postDelayed(this, 5000) }
    }
    private val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val p = Plan.prefs(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(40), dp(20), dp(20))
        }

        root.addView(label("Регистрационен номер"))
        plateIn = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setText(p.getString("plate", ""))
            hint = "CB1234AB"
        }
        root.addView(plateIn)

        root.addView(label("Интервал между SMS-ите (минути)"))
        intervalIn = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(p.getInt("interval", Plan.DEFAULT_INTERVAL).toString())
        }
        root.addView(intervalIn)

        bigButton = Button(this).apply {
            textSize = 28f
            typeface = Typeface.DEFAULT_BOLD
            setOnClickListener { onButton() }
        }
        root.addView(bigButton, LinearLayout.LayoutParams(-1, dp(180)).apply {
            topMargin = dp(24); bottomMargin = dp(24)
        })

        status = TextView(this).apply { textSize = 16f; typeface = Typeface.MONOSPACE }
        root.addView(status)

        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() { super.onResume(); handler.post(tick) }
    override fun onPause() { super.onPause(); handler.removeCallbacks(tick) }

    private fun onButton() {
        if (Plan.prefs(this).getBoolean("active", false)) {
            AlertDialog.Builder(this)
                .setMessage("Да спра ли графика? Следващите SMS-и няма да бъдат пратени.")
                .setPositiveButton("Спри") { _, _ -> Plan.stop(this); refresh() }
                .setNegativeButton("Не", null).show()
            return
        }
        val plate = plateIn.text.toString().trim().uppercase(Locale.ROOT).replace(" ", "")
        if (plate.isEmpty()) { toast("Въведи регистрационен номер"); return }
        val interval = intervalIn.text.toString().trim().toIntOrNull()
        if (interval == null || interval !in 1..240) { toast("Невалиден интервал"); return }
        if (checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.SEND_SMS), 1)
            return
        }
        AlertDialog.Builder(this)
            .setMessage("Старт за $plate?\n\nСега: SMS към 1303, после по едно на всеки $interval мин.\n4 x 1303 → 1 x 1302 → 4 x 1303")
            .setPositiveButton("Старт") { _, _ -> Plan.start(this, plate, interval); refresh() }
            .setNegativeButton("Отказ", null).show()
    }

    override fun onRequestPermissionsResult(rc: Int, perms: Array<String>, res: IntArray) {
        super.onRequestPermissionsResult(rc, perms, res)
        if (res.firstOrNull() == PackageManager.PERMISSION_GRANTED) onButton()
        else toast("Без разрешение за SMS приложението не може да работи")
    }

    private fun refresh() {
        val p = Plan.prefs(this)
        val active = p.getBoolean("active", false)
        bigButton.text = if (active) "СТОП" else "СТАРТ"
        bigButton.setBackgroundColor(if (active) 0xFFD32F2F.toInt() else 0xFF2E7D32.toInt())
        bigButton.setTextColor(0xFFFFFFFF.toInt())
        plateIn.isEnabled = !active
        intervalIn.isEnabled = !active

        val step = p.getInt("step", 0)
        val nextAt = p.getLong("nextAt", 0)
        val interval = p.getInt("interval", Plan.DEFAULT_INTERVAL)
        status.text = Plan.NUMBERS.mapIndexed { i, number ->
            val zone = if (number == "1302") "синя  " else "зелена"
            val st = p.getString("status$i", null)
            val detail = when {
                st != null -> "${fmt.format(Date(p.getLong("time$i", 0)))} $st"
                active && nextAt > 0 && i >= step ->
                    "~${fmt.format(Date(nextAt + (i - step) * interval * 60_000L))} чака"
                else -> "—"
            }
            "${i + 1}. $number $zone  $detail"
        }.joinToString("\n")
    }

    private fun label(s: String) = TextView(this).apply { text = s; setPadding(0, dp(12), 0, 0) }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    private fun dp(v: Int) = Math.round(v * resources.displayMetrics.density)
}
