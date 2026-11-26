package ar.habitat.ui.notifications

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import ar.habitat.R
import ar.habitat.ui.components.HabitatAlertDialog
import ar.habitat.ui.theme.HabitatTheme

/**
 * Pide POST_NOTIFICATIONS (Android 13+) recién después de conectar, con una explicación previa y «Ahora no».
 * [promptDone] viene de DataStore: una vez respondida, no se vuelve a insistir.
 */
@Composable
fun NotificationPermissionPrompt(promptDone: Boolean?, onDone: () -> Unit) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || promptDone != false) return
    val context = LocalContext.current
    val alreadyGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    if (alreadyGranted) return
    // Concedido o negado, se registra igual: si lo negó, Alertas ofrece ir a los ajustes.
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onDone() }
    HabitatAlertDialog(
        title = stringResource(R.string.notif_prompt_title),
        text = stringResource(R.string.notif_prompt_body),
        confirmText = stringResource(R.string.notif_prompt_allow),
        onConfirm = { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) },
        dismissText = stringResource(R.string.notif_prompt_later),
        onDismiss = onDone,
    )
}

/** Si el sistema deja mostrar notificaciones. Se vuelve a leer al volver a la app (pudo cambiarlo en ajustes). */
@Composable
fun rememberNotificationsEnabled(): Boolean {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    LifecycleResumeEffect(Unit) {
        enabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        onPauseOrDispose { }
    }
    return enabled
}

/** Abre los ajustes de notificaciones de esta app. */
fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}
