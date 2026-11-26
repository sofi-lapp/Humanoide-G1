package ar.habitat.ui.components

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp

/** Factor de achique compartido: las etiquetas hermanas (barra de navegación) se achican juntas y miden igual. */
class AutoFitGroup {
    var factor by mutableFloatStateOf(1f)
}

@Composable
fun rememberAutoFitGroup(vararg keys: Any?): AutoFitGroup = remember(*keys) { AutoFitGroup() }

/**
 * Texto de una sola línea que achica la letra solo si hace falta para que la palabra entre entera.
 * Con escala de fuente grande una etiqueta corta («Propiedades») nunca debe partirse a mitad de palabra.
 */
@Composable
fun AutoFitText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    textAlign: TextAlign? = null,
    minFontSize: TextUnit = 8.sp,
    group: AutoFitGroup? = null,
) {
    var ownFactor by remember(text, style) { mutableFloatStateOf(1f) }
    val factor = group?.factor ?: ownFactor
    val base = style.fontSize
    Text(
        text = text,
        modifier = modifier,
        color = color,
        textAlign = textAlign,
        maxLines = 1,
        softWrap = false,
        style = if (base.isSpecified) style.copy(fontSize = base * factor) else style,
        onTextLayout = { result ->
            if (result.didOverflowWidth && base.isSpecified && base.value * factor > minFontSize.value) {
                if (group != null) group.factor *= 0.92f else ownFactor *= 0.92f
            }
        },
    )
}
