package ar.habitat.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.GppMaybe
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ar.habitat.R
import ar.habitat.ui.theme.HabitatTheme

/** Una orden que no llegó al robot. Queda visible hasta que el operador la descarta y se anuncia al lector de pantalla. */
@Composable
fun ActionErrorBanner(message: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Assertive },
        shape = RoundedCornerShape(16.dp),
        color = HabitatTheme.colors.errorContainer,
        border = BorderStroke(1.dp, HabitatTheme.colors.errorBannerBorder),
        shadowElevation = 6.dp,
    ) {
        Row(modifier = Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.GppMaybe, contentDescription = null, tint = HabitatTheme.colors.onErrorBanner, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text(message, color = HabitatTheme.colors.onErrorBanner, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), modifier = Modifier.weight(1f))
            IconButton(onClick = onDismiss) { // 48 dp de área táctil
                Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.cd_dismiss_error), tint = HabitatTheme.colors.onErrorBanner)
            }
        }
    }
}

/** Sin conexión con el backend: lo que se ve es lo guardado en el teléfono y no se puede operar. */
@Composable
fun OfflineCacheBanner(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = HabitatTheme.colors.warningBanner,
        border = BorderStroke(1.dp, HabitatTheme.colors.warning),
    ) {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.CloudOff, contentDescription = null, tint = HabitatTheme.colors.onWarningBanner, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.offline_cache_banner), color = HabitatTheme.colors.onWarningBanner, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Preview
@Composable
private fun ActionErrorBannerPreview() {
    ActionErrorBanner(
        message = "No se pudo enviar «Detención operativa»: HTTP 503. El robot puede NO haberse detenido: acudí al lugar y usá medios físicos.",
        onDismiss = {},
    )
}
