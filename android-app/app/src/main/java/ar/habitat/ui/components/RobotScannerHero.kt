package ar.habitat.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.habitat.R
import ar.habitat.ui.theme.HabitatTheme

@Composable
fun RobotScannerHero(
    found: Boolean,
    modifier: Modifier = Modifier,
) {
    val cycle = rememberInfiniteTransition(label = "scanner")
    val time by cycle.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1500, easing = LinearEasing)),
        label = "pulse",
    )
    val easeOut = remember { CubicBezierEasing(0f, 0f, 0.58f, 1f) }

    // El Canvas dibuja fuera de la composición: el color del tema se lee antes
    val accent = HabitatTheme.colors.accent
    Box(
        modifier = modifier.background(
            Brush.verticalGradient(listOf(HabitatTheme.colors.heroSurface, HabitatTheme.colors.heroBackgroundBottom)),
        ),
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val center = Offset(size.width / 2f, size.height * 0.53f)
            val glowCenter = Offset(size.width / 2f, size.height * 0.45f)
            val outerRadius = 128.dp.toPx()
            val innerGlowRadius = 72.dp.toPx()

            // Radial ambient glow matching ConnectScreen
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.16f), Color.Transparent),
                    center = glowCenter,
                    radius = size.minDimension * 0.45f,
                ),
                radius = size.minDimension * 0.45f,
                center = glowCenter,
            )
            // Inner soft blur circle (h-36 w-36 bg-[#6D91A3]/10)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.14f), Color.Transparent),
                    center = center,
                    radius = innerGlowRadius * 1.4f,
                ),
                radius = innerGlowRadius * 1.4f,
                center = center,
            )
            // Fixed outer ring (h-64 w-64 border-[#6D91A3]/20)
            drawCircle(
                color = accent.copy(alpha = 0.20f),
                radius = outerRadius,
                center = center,
                style = Stroke(width = 1.dp.toPx()),
            )
            // Expanding scanner pulse ring (h-52 w-52 scale 0.8 -> 1.35)
            val pulseAlpha = if (time < 0.35f) {
                easeOut.transform(time / 0.35f) * 0.8f
            } else {
                (1f - easeOut.transform((time - 0.35f) / 0.65f)) * 0.8f
            }
            val pulseRadius = 104.dp.toPx() * (0.8f + 0.55f * easeOut.transform(time))
            drawCircle(
                color = accent.copy(alpha = 0.45f * pulseAlpha),
                radius = pulseRadius,
                center = center,
                style = Stroke(width = 1.2.dp.toPx()),
            )
        }

        // Top header badge
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(HabitatTheme.colors.accent, CircleShape),
            )
            Text(
                text = stringResource(R.string.brand_header),
                color = HabitatTheme.colors.onHero.copy(alpha = 0.7f),
                fontWeight = FontWeight.ExtraBold,
                fontSize = 12.sp,
                letterSpacing = 2.16.sp,
            )
        }

        // Robot stage
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = 28.dp)
                .size(width = 300.dp, height = 330.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Image(
                painter = painterResource(R.drawable.unitree_full),
                contentDescription = stringResource(R.string.cd_unitree),
                contentScale = ContentScale.Fit,
                alignment = Alignment.BottomCenter,
                modifier = Modifier.size(310.dp),
            )
            androidx.compose.animation.AnimatedVisibility(
                visible = found,
                enter = scaleIn(
                    initialScale = 0.3f,
                    animationSpec = tween(450, easing = FastOutSlowInEasing),
                ) + fadeIn(tween(450)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-8).dp, y = 64.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(HabitatTheme.colors.accent, CircleShape)
                        .border(2.dp, HabitatTheme.colors.heroBackground, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Check,
                        contentDescription = stringResource(R.string.connect_found),
                        tint = HabitatTheme.colors.onAccent,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}
