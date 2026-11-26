package ar.habitat.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import ar.habitat.ui.theme.*

/**
 * Encabezado de sección compartido por todas las listas (Propiedades, Alertas, Historial):
 * mismo estilo (título > caption) y misma separación arriba, para que el ritmo vertical sea idéntico.
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val titles: @Composable (Modifier) -> Unit = { m ->
        Column(modifier = m) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = HabitatTheme.colors.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = HabitatTheme.colors.textMuted,
                )
            }
        }
    }
    if (isLargeFont() && trailing != null) {
        // Con fuente grande la acción baja debajo del título: así ninguno de los dos se aprieta
        Column(
            modifier = modifier.fillMaxWidth().padding(top = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            titles(Modifier.fillMaxWidth())
            trailing()
        }
        return
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        titles(Modifier.weight(1f))
        trailing?.invoke()
    }
}
