package ar.habitat.ui.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import ar.habitat.HabitatApplication
import ar.habitat.MainActivity
import ar.habitat.R
import ar.habitat.data.repository.InspectionMonitoring

/** Interruptor idempotente de vida de proceso. Negar POST_NOTIFICATIONS no debe desactivar la ejecución en primer plano. */
class AndroidInspectionMonitoring(context: Context) : InspectionMonitoring {
    private val context = context.applicationContext
    private val lifecycle = MonitoringLifecycle(
        start = { id ->
            checkNotNull(ContextCompat.startForegroundService(this.context,
                Intent(this.context, InspectionMonitoringService::class.java).putExtra(EXTRA_REQUEST_ID, id))) {
                "Android no encontró el servicio de monitoreo."
            }
        },
        stop = { this.context.stopService(Intent(this.context, InspectionMonitoringService::class.java)) },
    )

    override fun setActive(active: Boolean) = lifecycle.setActive(active)

    internal fun isRequested(id: Long) = lifecycle.isRequested(id)
    internal fun serviceDestroyed(id: Long) = lifecycle.serviceDestroyed(id)
    internal fun serviceStartFailed(id: Long, error: RuntimeException) = lifecycle.serviceStartFailed(id, error)

    internal companion object {
        const val EXTRA_REQUEST_ID = "ar.habitat.MONITORING_REQUEST_ID"
    }
}

/** Mantiene en ejecución la única conexión del proceso; nunca crea otra ni envía órdenes. */
class InspectionMonitoringService : Service() {
    private var requestId = 0L
    private val container get() = (application as HabitatApplication).container
    private val controller: AndroidInspectionMonitoring
        get() = container.inspectionMonitoring

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        requestId = intent?.getLongExtra(AndroidInspectionMonitoring.EXTRA_REQUEST_ID, 0L) ?: 0L
        try {
            promote()
            if (!controller.isRequested(requestId) ||
                !container.connection.monitoringRequired) stopSelf(startId)
        } catch (error: RuntimeException) {
            // startForegroundService() pudo volver bien y que la promoción falle recién acá.
            controller.serviceStartFailed(requestId, error)
            stopSelf(startId)
        }
        // «Detener» del administrador de tareas mata el proceso sin callbacks. Sin timers ni START_STICKY.
        return START_NOT_STICKY
    }

    private fun promote() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(
            CHANNEL_ID, getString(R.string.monitoring_channel_name), NotificationManager.IMPORTANCE_LOW,
        ).apply { description = getString(R.string.monitoring_channel_description) })
        val open = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(this, 1, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_alert)
            .setContentTitle(getString(R.string.monitoring_title))
            .setContentText(getString(R.string.monitoring_text))
            .setContentIntent(pending)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOngoing(true)
            .setSilent(true)
            .build()
        // Se promueve aunque la tarea haya terminado mientras Android entregaba el pedido de inicio.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onDestroy() {
        controller.serviceDestroyed(requestId)
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "inspection_monitoring"
        private const val NOTIFICATION_ID = 41001
    }
}
