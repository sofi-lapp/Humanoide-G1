package ar.habitat.ui.components

import android.content.res.Configuration
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.habitat.R
import ar.habitat.model.MapStatus
import ar.habitat.ui.theme.*

// Exact 112x92 coordinates from src/presentation.tsx:195-206
private val ROOM_POSITIONS = listOf(
    Offset(27f, 43f),
    Offset(53f, 29f),
    Offset(84f, 43f),
    Offset(70f, 63f),
    Offset(42f, 67f),
    Offset(56f, 49f),
    Offset(34f, 37f),
    Offset(69f, 38f),
    Offset(48f, 56f),
    Offset(88f, 52f),
)

private val SAFE_POINT = Offset(16f, 68f)

@Composable
fun FloorMap(
    rooms: List<String>,
    activeIndex: Int = -1,
    status: MapStatus = MapStatus.Idle,
    riskMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val points = rooms.mapIndexed { index, room ->
        ROOM_POSITIONS[index % ROOM_POSITIONS.size] to room
    }
    val targetRobot = when {
        status == MapStatus.Idle || status == MapStatus.Complete || points.isEmpty() -> SAFE_POINT
        else -> points[activeIndex.coerceIn(0, points.lastIndex)].first
    }
    val robotPos by animateOffsetAsState(
        targetValue = targetRobot,
        animationSpec = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
        label = "robotPosition",
    )

    val infinite = rememberInfiniteTransition(label = "holoMap")
    val scanY by infinite.animateFloat(
        initialValue = -0.15f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 4200, easing = LinearEasing)),
        label = "scannerLine",
    )
    val bobOffset by infinite.animateFloat(
        initialValue = 0f,
        targetValue = -1.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 580, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "robotBob",
    )
    val badgePulse by infinite.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "badgePulse",
    )

    val shape = RoundedCornerShape(28.dp)
    // Los lambdas del Canvas no son @Composable: los colores se leen del tema antes de dibujar
    val m = HabitatTheme.colors.map
    val errorStripe = HabitatTheme.colors.errorStripe

    // El Canvas no es accesible: TalkBack lee un resumen del recorrido, la posición y el estado
    val robotText = if (
        status == MapStatus.Idle || status == MapStatus.Complete || rooms.isEmpty()
    ) {
        stringResource(R.string.cd_route_map_robot_safe)
    } else {
        val idx = activeIndex.coerceIn(0, rooms.lastIndex)
        stringResource(R.string.cd_route_map_robot_room, rooms[idx], idx + 1, rooms.size)
    }
    val statusText = stringResource(
        when (status) {
            MapStatus.Idle -> R.string.map_status_idle
            MapStatus.Running -> R.string.map_status_running
            MapStatus.Paused -> R.string.map_status_paused
            MapStatus.Error -> R.string.map_status_error
            MapStatus.Complete -> R.string.map_status_complete
        },
    )
    val mapDescription = if (rooms.isEmpty()) {
        stringResource(R.string.cd_route_map_empty)
    } else {
        stringResource(R.string.cd_route_map, rooms.joinToString(", "), robotText, statusText)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1.12f)
            .clearAndSetSemantics { contentDescription = mapDescription },
        shape = shape,
        color = m.frame,
        border = BorderStroke(1.dp, m.frameBorder),
        shadowElevation = 6.dp,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val sx = maxWidth / 112f
            val sy = maxHeight / 92f

            // Isometric floorplan + route + nodes + scanner overlay
            Canvas(modifier = Modifier.fillMaxSize()) {
                val scaleX = size.width / 112f
                val scaleY = size.height / 92f

                // Top ambient sheen (.holo-map::before)
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to m.accent.copy(alpha = 0.06f),
                        0.30f to Color.Transparent,
                    ),
                )

                withTransform({ scale(scaleX, scaleY, Offset.Zero) }) {
                    // Building drop shadow
                    drawOval(
                        color = m.shadow.copy(alpha = 0.40f),
                        topLeft = Offset(7f, 73f),
                        size = Size(98f, 16f),
                    )

                    // Base floor polygon
                    val floorPath = polyPath(8f to 48f, 53f to 17f, 104f to 44f, 59f to 79f)
                    drawPath(
                        path = floorPath,
                        brush = Brush.linearGradient(
                            0f to m.floorLight,
                            0.5f to m.floorMid,
                            1f to m.floorDark,
                            start = Offset(8f, 17f),
                            end = Offset(104f, 79f),
                        ),
                    )
                    // Tech grid clipped to floor
                    clipPath(floorPath) {
                        var gx = 5f
                        while (gx < 112f) {
                            drawLine(m.grid.copy(alpha = 0.14f), Offset(gx, 15f), Offset(gx, 82f), strokeWidth = 0.28f)
                            gx += 5f
                        }
                        var gy = 15f
                        while (gy < 85f) {
                            drawLine(m.grid.copy(alpha = 0.14f), Offset(5f, gy), Offset(108f, gy), strokeWidth = 0.28f)
                            gy += 5f
                        }
                    }

                    // 3D floor thickness
                    drawPoly(m.baseLeft, 8f to 48f, 59f to 79f, 59f to 85f, 8f to 54f)
                    drawPoly(m.baseRight, 59f to 79f, 104f to 44f, 104f to 50f, 59f to 85f)

                    // Room finishes
                    drawPoly(m.roomWarm, 10f to 48f, 52f to 19f, 52f to 46f, 31f to 58f)
                    drawPoly(m.roomCool, 54f to 19f, 75f to 31f, 57f to 45f, 54f to 46f)
                    val roomGlowPath = polyPath(77f to 32f, 102f to 45f, 82f to 60f, 59f to 46f)
                    drawPath(
                        path = roomGlowPath,
                        brush = Brush.verticalGradient(
                            colors = if (riskMode) {
                                listOf(m.riskStart, m.riskEnd)
                            } else {
                                listOf(m.roomStart, m.roomEnd)
                            },
                            startY = 32f,
                            endY = 60f,
                        ),
                    )
                    drawPoly(m.hall, 32f to 60f, 54f to 47f, 81f to 61f, 59f to 77f)

                    // Raised exterior walls
                    val leftWall = polyPath(8f to 48f, 53f to 17f, 53f to 9f, 8f to 40f)
                    drawPath(
                        path = leftWall,
                        brush = Brush.verticalGradient(
                            colors = listOf(m.wallFace, m.wallShade),
                            startY = 9f,
                            endY = 48f,
                        ),
                    )
                    drawPoly(m.wallBack, 53f to 17f, 104f to 44f, 104f to 36f, 53f to 9f)
                    drawPoly(m.wallFace, 8f to 40f, 53f to 9f, 55f to 10f, 10f to 41f)
                    drawPoly(m.wallTop, 53f to 9f, 104f to 36f, 102f to 37f, 53f to 12f)
                    drawPoly(m.wallEdgeLeft, 8f to 48f, 8f to 54f, 59f to 85f, 59f to 79f)
                    drawPoly(m.wallEdgeRight, 59f to 79f, 59f to 85f, 104f to 50f, 104f to 44f)

                    // Interior walls with doorway gaps
                    drawPoly(m.wallInner, 53f to 17f, 53f to 32f, 55f to 33f, 55f to 18f)
                    drawPoly(m.wallInner, 53f to 39f, 53f to 47f, 55f to 48f, 55f to 40f)
                    drawPoly(m.wallTopSoft, 53f to 17f, 55f to 18f, 77f to 30f, 75f to 31f)
                    drawPoly(m.wallFace, 77f to 30f, 67f to 38f, 69f to 39f, 79f to 31f)
                    drawPoly(m.wallFace, 62f to 42f, 57f to 46f, 59f to 47f, 64f to 43f)
                    drawPoly(m.wallFace, 31f to 59f, 44f to 51f, 46f to 52f, 33f to 60f)
                    drawPoly(m.wallFace, 51f to 48f, 58f to 44f, 60f to 45f, 53f to 49f)
                    drawPoly(m.wallPost, 31f to 59f, 33f to 60f, 33f to 67f, 31f to 66f)

                    // Bedroom: bed and night table
                    drawPoly(m.bedTop, 16f to 45f, 29f to 36f, 40f to 42f, 27f to 51f)
                    drawPoly(m.bedSide, 16f to 45f, 27f to 51f, 27f to 55f, 16f to 49f)
                    drawPoly(m.bedFront, 27f to 51f, 40f to 42f, 40f to 46f, 27f to 55f)
                    drawPoly(m.pillow, 18f to 43f, 24f to 39f, 29f to 42f, 23f to 46f)
                    drawPoly(m.wood, 30f to 36f, 34f to 33f, 38f to 35f, 34f to 38f)

                    // Living / dining: rug, sofa and table
                    drawPoly(m.rug.copy(alpha = 0.55f), 36f to 64f, 52f to 54f, 66f to 62f, 50f to 72f)
                    drawPoly(m.sofaTop, 37f to 62f, 47f to 56f, 55f to 60f, 45f to 66f)
                    drawPoly(m.sofaSide, 37f to 62f, 45f to 66f, 45f to 70f, 37f to 66f)
                    drawPoly(m.tableTop, 55f to 62f, 61f to 58f, 66f to 61f, 60f to 65f)
                    drawPoly(m.tableLeg, 57f to 65f, 58.5f to 64f, 58.5f to 68f, 57f to 69f)
                    drawPoly(m.tableLeg, 63f to 61.5f, 64.5f to 60.5f, 64.5f to 64.5f, 63f to 65.5f)

                    // Kitchen counters & burners
                    drawPoly(m.counterTop, 79f to 38f, 92f to 45f, 87f to 49f, 74f to 42f)
                    drawPoly(m.counterSide, 74f to 42f, 87f to 49f, 87f to 53f, 74f to 46f)
                    drawPoly(m.counterFront, 87f to 49f, 92f to 45f, 92f to 49f, 87f to 53f)
                    drawCircle(m.burner, radius = 1.3f, center = Offset(83f, 44f))
                    drawCircle(m.burner, radius = 1.3f, center = Offset(87f, 46f))
                    drawPoly(m.sink, 94f to 45f, 99f to 48f, 95f to 51f, 90f to 48f)

                    // Bathroom fixtures
                    drawPoly(m.bathTop, 59f to 52f, 67f to 47f, 73f to 50f, 65f to 55f)
                    drawPoly(m.bathSide, 65f to 55f, 73f to 50f, 73f to 54f, 65f to 59f)
                    drawOval(m.basin, topLeft = Offset(73.2f, 53.2f), size = Size(5.6f, 3.6f))
                    drawPoly(m.bathFront, 73f to 55f, 79f to 52f, 79f to 55f, 76f to 57f)

                    // Dashed route path
                    if (points.isNotEmpty()) {
                        val routePath = Path().apply {
                            moveTo(SAFE_POINT.x, SAFE_POINT.y)
                            points.forEach { (pt, _) -> lineTo(pt.x, pt.y) }
                            lineTo(SAFE_POINT.x, SAFE_POINT.y)
                        }
                        drawPath(
                            path = routePath,
                            color = (if (riskMode) errorStripe else m.route).copy(alpha = 0.9f),
                            style = Stroke(
                                width = 2.1f,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.5f, 2.5f)),
                            ),
                        )
                    }

                    // Safe point circle P
                    drawCircle(color = m.safePoint, radius = 4f, center = SAFE_POINT)

                    // Robot shadow oval
                    val shadowCenter = Offset(robotPos.x, robotPos.y + if (status == MapStatus.Idle) 2f else 1f)
                    drawOval(
                        color = m.ink.copy(alpha = 0.32f),
                        topLeft = Offset(shadowCenter.x - 4.2f, shadowCenter.y - 1.6f),
                        size = Size(8.4f, 3.2f),
                    )
                }

                // Animated horizontal scanner beam (.holo-map::after)
                val bandHeight = size.height * 0.18f
                val bandTop = scanY * size.height
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.5f to m.accent.copy(alpha = 0.10f),
                        1f to Color.Transparent,
                        startY = bandTop,
                        endY = bandTop + bandHeight,
                    ),
                    topLeft = Offset(0f, bandTop),
                    size = Size(size.width, bandHeight),
                )
            }

            // Room stop markers (numbered / active / done ✓)
            points.forEachIndexed { index, (pt, roomName) ->
                val done = activeIndex > index || status == MapStatus.Complete
                val isActive = activeIndex == index && status != MapStatus.Complete
                val circleSize = if (isActive) 26.dp else 21.dp

                Column(
                    modifier = Modifier
                        .offset(x = sx * pt.x - 36.dp, y = sy * pt.y - circleSize / 2)
                        .width(72.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(circleSize)
                            .clip(CircleShape)
                            .background(
                                when {
                                    done -> m.ink
                                    isActive -> m.accent
                                    else -> m.markerFill
                                },
                            )
                            .border(1.5.dp, m.ink, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (done) "✓" else "${index + 1}",
                            fontSize = if (done) 11.sp else 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (done) m.accent else m.ink,
                        )
                    }
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = roomName.take(11),
                        fontSize = 9.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = m.ink,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Label "P" on safe point
            Box(
                modifier = Modifier
                    .offset(x = sx * SAFE_POINT.x - 10.dp, y = sy * SAFE_POINT.y - 10.dp)
                    .size(20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "P",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = m.ink,
                )
            }

            // Unitree G1 on map
            val robotW = sx * 10.5f
            val robotH = sy * 19.5f
            val walkDy = if (status == MapStatus.Running) bobOffset.dp else 0.dp
            Image(
                painter = painterResource(R.drawable.unitree_full),
                contentDescription = stringResource(R.string.cd_unitree),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .offset(
                        x = sx * robotPos.x - robotW / 2,
                        y = sy * robotPos.y - robotH * 0.90f + walkDy,
                    )
                    .size(width = robotW, height = robotH)
                    .rotate(if (status == MapStatus.Error) 72f else 0f),
            )

            // Red "!" badge when fallen (status == Error)
            if (status == MapStatus.Error) {
                Box(
                    modifier = Modifier
                        .offset(
                            x = sx * (robotPos.x + 8f) - 13.dp,
                            y = sy * (robotPos.y - 7f) - 13.dp,
                        )
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(HabitatTheme.colors.errorBadge),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "!",
                        color = HabitatTheme.colors.onErrorBadge,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Black,
                    )
                }
            }

            // Top badges
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = CircleShape,
                    color = m.badge.copy(alpha = 0.80f),
                    border = BorderStroke(1.dp, m.onBadge.copy(alpha = 0.10f)),
                ) {
                    Text(
                        text = stringResource(R.string.map_badge_schematic),
                        color = m.onBadge.copy(alpha = 0.72f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.2.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = if (riskMode) HabitatTheme.colors.errorCoral else m.accentLight,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val badgeFg = if (riskMode) m.onBadgeStrong else m.ink
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(badgeFg.copy(alpha = badgePulse)),
                        )
                        Text(
                            text = stringResource(if (riskMode) R.string.map_badge_incident else R.string.map_badge_route),
                            color = badgeFg,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.0.sp,
                        )
                    }
                }
            }

            // Bottom badges
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = m.badgeBottom.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, m.onBadge.copy(alpha = 0.10f)),
                ) {
                    Text(
                        text = stringResource(R.string.map_rooms_no_scale, rooms.size),
                        color = m.onBadge.copy(alpha = 0.72f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = m.badgeBottom.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, m.onBadge.copy(alpha = 0.10f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SmartToy,
                            contentDescription = null,
                            tint = m.accent,
                            modifier = Modifier.size(11.dp),
                        )
                        Text(
                            text = stringResource(R.string.map_schematic),
                            color = m.onBadge.copy(alpha = 0.72f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

private fun polyPath(vararg pts: Pair<Float, Float>): Path = Path().apply {
    moveTo(pts[0].first, pts[0].second)
    for (i in 1 until pts.size) {
        lineTo(pts[i].first, pts[i].second)
    }
    close()
}

private fun DrawScope.drawPoly(color: Color, vararg pts: Pair<Float, Float>) {
    drawPath(path = polyPath(*pts), color = color)
}

@Preview(name = "Plano normal", showBackground = true)
@Composable
private fun FloorMapNormalPreview() {
    HabitatTheme {
        FloorMap(
            rooms = listOf("Living", "Cocina", "Dormitorio", "Baño"),
            activeIndex = 1,
            status = MapStatus.Running,
            riskMode = false,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Preview(name = "Plano caída", showBackground = true)
@Composable
private fun FloorMapFallPreview() {
    HabitatTheme {
        FloorMap(
            rooms = listOf("Living", "Cocina", "Dormitorio", "Baño"),
            activeIndex = 1,
            status = MapStatus.Error,
            riskMode = true,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Preview(name = "Plano normal · oscuro", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FloorMapDarkPreview() {
    HabitatTheme {
        Surface(color = HabitatTheme.colors.surface) {
            FloorMap(
                rooms = listOf("Living", "Cocina", "Dormitorio", "Baño"),
                activeIndex = 1,
                status = MapStatus.Running,
                riskMode = false,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}
