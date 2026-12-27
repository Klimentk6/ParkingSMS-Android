package bg.parking.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager

data class Sim(val id: Int, val name: String)

/** Dual-SIM support: which SIM cards are available for sending SMS. */
object Sims {
    /** Number of SIM slots the phone supports; needs no permission. */
    @Suppress("DEPRECATION")
    fun slotCount(c: Context): Int {
        val tm = c.getSystemService(TelephonyManager::class.java) ?: return 1
        return if (Build.VERSION.SDK_INT >= 30) tm.activeModemCount else tm.phoneCount
    }

    fun hasPermission(c: Context) =
        c.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED

    fun list(c: Context): List<Sim> {
        if (!hasPermission(c)) return emptyList()
        return try {
            c.getSystemService(SubscriptionManager::class.java)?.activeSubscriptionInfoList.orEmpty().map {
                Sim(it.subscriptionId, "SIM ${it.simSlotIndex + 1} · ${it.displayName}")
            }
        } catch (e: SecurityException) {
            emptyList()
        }
    }
}
