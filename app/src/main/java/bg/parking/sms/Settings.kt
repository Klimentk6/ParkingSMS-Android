package bg.parking.sms

import android.content.Context
import android.content.SharedPreferences

/** User preferences that survive between parking sessions. */
object Settings {
    fun prefs(c: Context): SharedPreferences = c.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun cars(c: Context): List<String> =
        prefs(c).getString("cars", "").orEmpty().split(',').filter { it.isNotBlank() }

    fun saveCar(c: Context, plate: String) {
        val cars = (cars(c) + plate).distinct()
        prefs(c).edit().putString("cars", cars.joinToString(",")).apply()
    }

    fun removeCar(c: Context, plate: String) {
        prefs(c).edit().putString("cars", cars(c).filter { it != plate }.joinToString(",")).apply()
    }

    /** Subscription id of the SIM used to send SMS, or -1 for the phone's default. */
    fun simId(c: Context): Int = prefs(c).getInt("simId", -1)

    fun setSimId(c: Context, id: Int) = prefs(c).edit().putInt("simId", id).apply()
}
