package ar.habitat.ui.components

import androidx.compose.material3.MaterialTheme

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ar.habitat.R
import ar.habitat.ui.theme.HabitatTheme

@Composable
fun RobotMark(
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val containerSize = if (compact) 48.dp else 96.dp
    val imageSize = if (compact) 46.dp else 91.dp
    val outerShape = MaterialTheme.shapes.large
    val innerShape = MaterialTheme.shapes.small

    Box(
        modifier = modifier
            .size(containerSize)
            .clip(outerShape)
            .background(HabitatTheme.colors.heroSurface)
            .border(1.dp, HabitatTheme.colors.heroOutline, outerShape),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.linearGradient(
                        0f to HabitatTheme.colors.onHero.copy(alpha = 0.12f),
                        0.45f to Color.Transparent,
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .padding(3.dp)
                .border(1.dp, HabitatTheme.colors.onHero.copy(alpha = 0.42f), innerShape),
        )
        Image(
            painter = painterResource(R.drawable.unitree_reference),
            contentDescription = stringResource(R.string.cd_unitree),
            contentScale = ContentScale.Fit,
            alignment = Alignment.BottomCenter,
            modifier = Modifier.size(imageSize),
        )
    }
}
