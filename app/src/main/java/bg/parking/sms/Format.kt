package bg.parking.sms

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun formatEur(amount: Double): String = String.format(Locale.US, "€%.2f", amount)

fun formatTime(ms: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))

/** "18:00" for today, "Mon 08:30" for another day. */
fun formatDayTime(ms: Long, now: Long = System.currentTimeMillis()): String {
    val sameDay = SimpleDateFormat("yyyyMMdd", Locale.US).let { it.format(Date(ms)) == it.format(Date(now)) }
    return SimpleDateFormat(if (sameDay) "HH:mm" else "EEE HH:mm", Locale.ENGLISH).format(Date(ms))
}

fun formatDate(ms: Long): String = SimpleDateFormat("EEE d MMM", Locale.ENGLISH).format(Date(ms))

fun formatMonth(ms: Long): String = SimpleDateFormat("MMMM yyyy", Locale.ENGLISH).format(Date(ms))

fun formatDuration(ms: Long): String {
    val totalMin = (ms / 60_000).toInt().coerceAtLeast(0)
    val h = totalMin / 60
    val m = totalMin % 60
    return when {
        h > 0 && m > 0 -> "${h}h ${m}m"
        h > 0 -> "${h}h"
        else -> "${m}m"
    }
}
