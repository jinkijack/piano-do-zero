package app.pianodozero

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.util.Calendar

object Reminder {
    /** [minutes] do dia, ou nulo para desligar. */
    fun set(context: Context, minutes: Int?) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = PendingIntent.getBroadcast(context, 1, Intent(context, ReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        alarms.cancel(intent)
        if (minutes == null) return
        val at = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, minutes / 60); set(Calendar.MINUTE, minutes % 60); set(Calendar.SECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        // Repete por dia e não por 24 h fixas: o próximo aviso é marcado quando este dispara.
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.timeInMillis, intent)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val minutes = Store(context).settings.reminder ?: return
        Reminder.set(context, minutes)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel("lembrete", "Lembrete para praticar", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val note = android.app.Notification.Builder(context, "lembrete")
            .setSmallIcon(R.drawable.ic_note).setContentTitle("Hora do piano")
            .setContentText("Dez minutos por dia já fazem diferença.").setContentIntent(open).setAutoCancel(true).build()
        if (manager.areNotificationsEnabled()) manager.notify(1, note)
    }
}
