package ar.habitat.ui.notifications

import ar.habitat.ui.state.ui
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import ar.habitat.MainActivity
import ar.habitat.R
import ar.habitat.data.repository.AlertNotifier
import ar.habitat.model.AlertItem

/**
 * Notificación del sistema para alertas críticas. Solo si la app NO está en primer plano: adelante ya está el
 * popup. Sin permiso (Android 13+) o con las notificaciones apagadas, no hace nada.
 */
class AndroidAlertNotifier(context: Context) : AlertNotifier {
    private val context = context.applicationContext
    private val manager = NotificationManagerCompat.from(this.context)

    init {
        // Crear el canal es idempotente; desde Android 8 sin canal no se muestra nada.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                this.context.getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply { description = this@AndroidAlertNotifier.context.getString(R.string.notif_channel_description) }
            this.context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private val inForeground: Boolean
        get() = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    // El permiso se comprueba con areNotificationsEnabled(), que en Android 13+ refleja POST_NOTIFICATIONS.
    @SuppressLint("MissingPermission")
    override fun notifyCritical(alert: AlertItem) {
        if (inForeground || !manager.areNotificationsEnabled()) return
        val open = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_OPEN_ALERTS, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(
            context,
            0,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_alert)
            .setContentTitle(context.getString(R.string.notif_critical_title))
            .setContentText(alert.text.ui())
            .setStyle(NotificationCompat.BigTextStyle().bigText(alert.text.ui()))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        // Un id por alerta: dos alertas distintas no se pisan.
        manager.notify(alert.id.hashCode(), notification)
    }

    companion object {
        const val CHANNEL_ID = "alertas_criticas"
        /** Extra del intent: MainActivity lo lee y abre la pantalla Alertas. */
        const val EXTRA_OPEN_ALERTS = "ar.habitat.OPEN_ALERTS"
    }
}
