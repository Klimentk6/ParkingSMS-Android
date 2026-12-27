package bg.parking.sms

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony

/** Alarms: the next SMS is due, the session is about to end, or it has ended. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        when {
            Plan.isStepAction(intent.action) -> Plan.sendStep(c)
            intent.action == Plan.ACTION_REMINDER -> Notifications.reminder(c)
            intent.action == Plan.ACTION_END -> Plan.refresh(c)
        }
    }
}

/** Records whether an SMS left the phone successfully. */
class SentReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        val i = intent.getIntExtra("i", -1)
        if (i < 0) return
        val ok = resultCode == Activity.RESULT_OK
        Plan.markResult(c, i, ok, if (ok) null else "code $resultCode")
    }
}

/** Buttons in notifications: "+1 hour" and "Stop". */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        when (intent.action) {
            ACTION_EXTEND -> Plan.extend(c)
            ACTION_STOP -> Plan.stop(c)
        }
        Notifications.dismissAlert(c)
    }

    companion object {
        const val ACTION_EXTEND = "bg.parking.sms.EXTEND"
        const val ACTION_STOP = "bg.parking.sms.STOP"
    }
}

/** Incoming SMS: a reply from 1302/1303 confirms the payment. */
class SmsReplyReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        Telephony.Sms.Intents.getMessagesFromIntent(intent).orEmpty()
            .mapNotNull { it.originatingAddress }
            .distinct()
            .forEach { Plan.confirm(c, it) }
    }
}

/** Restores the schedule after the phone reboots. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) Plan.restore(c)
    }
}
