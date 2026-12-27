package bg.parking.sms

import android.content.Context
import java.util.Calendar

/** One paid hour: an SMS that left the phone successfully. */
data class HistoryEntry(val time: Long, val plate: String, val zone: Zone) {
    fun encode() = "$time;$plate;${zone.number}"

    companion object {
        fun decode(line: String): HistoryEntry? {
            val parts = line.split(';')
            if (parts.size != 3) return null
            val time = parts[0].toLongOrNull() ?: return null
            val zone = Zone.entries.firstOrNull { it.number == parts[2] } ?: return null
            return HistoryEntry(time, parts[1], zone)
        }
    }
}

/** Local log of paid hours, newest first, capped at [MAX_ENTRIES]. */
object History {
    private const val MAX_ENTRIES = 1000
    private fun prefs(c: Context) = c.getSharedPreferences("history", Context.MODE_PRIVATE)

    fun all(c: Context): List<HistoryEntry> =
        prefs(c).getString("entries", "").orEmpty().lines().mapNotNull(HistoryEntry::decode)

    @Synchronized
    fun add(c: Context, entry: HistoryEntry) {
        val entries = (listOf(entry) + all(c)).take(MAX_ENTRIES)
        prefs(c).edit().putString("entries", entries.joinToString("\n") { it.encode() }).apply()
    }

    fun clear(c: Context) = prefs(c).edit().clear().apply()
}

/** Entries from the same calendar month as [now]. */
fun List<HistoryEntry>.inMonthOf(now: Long): List<HistoryEntry> {
    val ref = Calendar.getInstance().apply { timeInMillis = now }
    val cal = Calendar.getInstance()
    return filter {
        cal.timeInMillis = it.time
        cal.get(Calendar.YEAR) == ref.get(Calendar.YEAR) && cal.get(Calendar.MONTH) == ref.get(Calendar.MONTH)
    }
}

fun List<HistoryEntry>.total(): String = formatEur(sumOf { it.zone.priceEur })
