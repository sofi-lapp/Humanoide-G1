package ar.habitat.ui.components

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
        color = Color(0xFF1A252B),
        border = BorderStroke(1.dp, Color(0xFF9BA6AC)),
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
                        0f to SteelAccent.copy(alpha = 0.06f),
                        0.30f to Color.Transparent,
                    ),
                )

                withTransform({ scale(scaleX, scaleY, Offset.Zero) }) {
                    // Building drop shadow
                    drawOval(
                        color = Color(0xFF030608).copy(alpha = 0.40f),
                        topLeft = Offset(7f, 73f),
                        size = Size(98f, 16f),
                    )

                    // Base floor polygon
                    val floorPath = polyPath(8f to 48f, 53f to 17f, 104f to 44f, 59f to 79f)
                    drawPath(
                        path = floorPath,
                        brush = Brush.linearGradient(
                            0f to Color(0xFFE8DDD0),
                            0.5f to Color(0xFFCBBDAE),
                            1f to Color(0xFFA99888),
                            start = Offset(8f, 17f),
                            end = Offset(104f, 79f),
                        ),
                    )
                    // Tech grid clipped to floor
                    clipPath(floorPath) {
                        var gx = 5f
                        while (gx < 112f) {
                            drawLine(Color.White.copy(alpha = 0.14f), Offset(gx, 15f), Offset(gx, 82f), strokeWidth = 0.28f)
                            gx += 5f
                        }
                        var gy = 15f
                        while (gy < 85f) {
                            drawLine(Color.White.copy(alpha = 0.14f), Offset(5f, gy), Offset(108f, gy), strokeWidth = 0.28f)
                            gy += 5f
                        }
                    }

                    // 3D floor thickness
                    drawPoly(Color(0xFF7B6E63), 8f to 48f, 59f to 79f, 59f to 85f, 8f to 54f)
                    drawPoly(Color(0xFF665D56), 59f to 79f, 104f to 44f, 104f to 50f, 59f to 85f)

                    // Room finishes
                    drawPoly(Color(0xFFDFD3C5), 10f to 48f, 52f to 19f, 52f to 46f, 31f to 58f)
                    drawPoly(Color(0xFFD8E0E2), 54f to 19f, 75f to 31f, 57f to 45f, 54f to 46f)
                    val roomGlowPath = polyPath(77f to 32f, 102f to 45f, 82f to 60f, 59f to 46f)
                    drawPath(
                        path = roomGlowPath,
                        brush = Brush.verticalGradient(
                            colors = if (riskMode) {
                                listOf(Color(0xFFFFD2CB), Color(0xFFD9978D))
                            } else {
                                listOf(Color(0xFFD7E7EC), Color(0xFFAFC5CE))
                            },
                            startY = 32f,
                            endY = 60f,
                        ),
                    )
                    drawPoly(Color(0xFFC8D7DA), 32f to 60f, 54f to 47f, 81f to 61f, 59f to 77f)

                    // Raised exterior walls
                    val leftWall = polyPath(8f to 48f, 53f to 17f, 53f to 9f, 8f to 40f)
                    drawPath(
                        path = leftWall,
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.White, Color(0xFFCFD5D8)),
                            startY = 9f,
                            endY = 48f,
                        ),
                    )
                    drawPoly(Color(0xFFD8DDE0), 53f to 17f, 104f to 44f, 104f to 36f, 53f to 9f)
                    drawPoly(Color.White, 8f to 40f, 53f to 9f, 55f to 10f, 10f to 41f)
                    drawPoly(Color(0xFFF7F8F8), 53f to 9f, 104f to 36f, 102f to 37f, 53f to 12f)
                    drawPoly(Color(0xFF87939A), 8f to 48f, 8f to 54f, 59f to 85f, 59f to 79f)
                    drawPoly(Color(0xFF66747B), 59f to 79f, 59f to 85f, 104f to 50f, 104f to 44f)

                    // Interior walls with doorway gaps
                    drawPoly(Color(0xFF95A2A8), 53f to 17f, 53f to 32f, 55f to 33f, 55f to 18f)
                    drawPoly(Color(0xFF95A2A8), 53f to 39f, 53f to 47f, 55f to 48f, 55f to 40f)
                    drawPoly(Color(0xFFF8F9F9), 53f to 17f, 55f to 18f, 77f to 30f, 75f to 31f)
                    drawPoly(Color.White, 77f to 30f, 67f to 38f, 69f to 39f, 79f to 31f)
                    drawPoly(Color.White, 62f to 42f, 57f to 46f, 59f to 47f, 64f to 43f)
                    drawPoly(Color.White, 31f to 59f, 44f to 51f, 46f to 52f, 33f to 60f)
                    drawPoly(Color.White, 51f to 48f, 58f to 44f, 60f to 45f, 53f to 49f)
                    drawPoly(Color(0xFF8C989E), 31f to 59f, 33f to 60f, 33f to 67f, 31f to 66f)

                    // Bedroom: bed and night table
                    drawPoly(Color(0xFFF5F2ED), 16f to 45f, 29f to 36f, 40f to 42f, 27f to 51f)
                    drawPoly(Color(0xFFA8B1B5), 16f to 45f, 27f to 51f, 27f to 55f, 16f to 49f)
                    drawPoly(Color(0xFF7F8C92), 27f to 51f, 40f to 42f, 40f to 46f, 27f to 55f)
                    drawPoly(Color(0xFFCBD5D9), 18f to 43f, 24f to 39f, 29f to 42f, 23f to 46f)
                    drawPoly(Color(0xFF765E4B), 30f to 36f, 34f to 33f, 38f to 35f, 34f to 38f)

                    // Living / dining: rug, sofa and table
                    drawPoly(Color(0xFFB5C5CB).copy(alpha = 0.55f), 36f to 64f, 52f to 54f, 66f to 62f, 50f to 72f)
                    drawPoly(Color(0xFF647984), 37f to 62f, 47f to 56f, 55f to 60f, 45f to 66f)
                    drawPoly(Color(0xFF3E535E), 37f to 62f, 45f to 66f, 45f to 70f, 37f to 66f)
                    drawPoly(Color(0xFFA47F60), 55f to 62f, 61f to 58f, 66f to 61f, 60f to 65f)
                    drawPoly(Color(0xFF5A4638), 57f to 65f, 58.5f to 64f, 58.5f to 68f, 57f to 69f)
                    drawPoly(Color(0xFF5A4638), 63f to 61.5f, 64.5f to 60.5f, 64.5f to 64.5f, 63f to 65.5f)

                    // Kitchen counters & burners
                    drawPoly(Color(0xFFE9ECEC), 79f to 38f, 92f to 45f, 87f to 49f, 74f to 42f)
                    drawPoly(Color(0xFF8D999F), 74f to 42f, 87f to 49f, 87f to 53f, 74f to 46f)
                    drawPoly(Color(0xFF66757C), 87f to 49f, 92f to 45f, 92f to 49f, 87f to 53f)
                    drawCircle(Color(0xFF38474E), radius = 1.3f, center = Offset(83f, 44f))
                    drawCircle(Color(0xFF38474E), radius = 1.3f, center = Offset(87f, 46f))
                    drawPoly(Color(0xFFBBC5C9), 94f to 45f, 99f to 48f, 95f to 51f, 90f to 48f)

                    // Bathroom fixtures
                    drawPoly(Color(0xFFE9F0F2), 59f to 52f, 67f to 47f, 73f to 50f, 65f to 55f)
                    drawPoly(Color(0xFF8EA0A8), 65f to 55f, 73f to 50f, 73f to 54f, 65f to 59f)
                    drawOval(Color(0xFFF5F7F7), topLeft = Offset(73.2f, 53.2f), size = Size(5.6f, 3.6f))
                    drawPoly(Color(0xFFA5B2B8), 73f to 55f, 79f to 52f, 79f to 55f, 76f to 57f)

                    // Dashed route path
                    if (points.isNotEmpty()) {
                        val routePath = Path().apply {
                            moveTo(SAFE_POINT.x, SAFE_POINT.y)
                            points.forEach { (pt, _) -> lineTo(pt.x, pt.y) }
                            lineTo(SAFE_POINT.x, SAFE_POINT.y)
                        }
                        drawPath(
                            path = routePath,
                            color = (if (riskMode) ErrorStripe else Color(0xFF527F95)).copy(alpha = 0.9f),
                            style = Stroke(
                                width = 2.1f,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.5f, 2.5f)),
                            ),
                        )
                    }

                    // Safe point circle P
                    drawCircle(color = MdPrimaryContainer, radius = 4f, center = SAFE_POINT)

                    // Robot shadow oval
                    val shadowCenter = Offset(robotPos.x, robotPos.y + if (status == MapStatus.Idle) 2f else 1f)
                    drawOval(
                        color = DarkInk.copy(alpha = 0.32f),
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
                        0.5f to SteelAccent.copy(alpha = 0.10f),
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
                                    done -> DarkInk
                                    isActive -> SteelAccent
                                    else -> Color.White
                                },
                            )
                            .border(1.5.dp, DarkInk, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (done) "✓" else "${index + 1}",
                            fontSize = if (done) 11.sp else 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (done) SteelAccent else DarkInk,
                        )
                    }
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = roomName.take(11),
                        fontSize = 9.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = DarkInk,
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
                    color = DarkInk,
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
                        .background(ErrorBadge),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "!",
                        color = Color.White,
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
                    color = DeepNight.copy(alpha = 0.80f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                ) {
                    Text(
                        text = "ESQUEMA · SIMULADO",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.2.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = if (riskMode) ErrorCoral else SteelLight,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val badgeFg = if (riskMode) Color.White else DarkInk
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(badgeFg.copy(alpha = badgePulse)),
                        )
                        Text(
                            text = if (riskMode) "INCIDENTE" else "RECORRIDO PREVISTO",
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
                    color = DeepNightBottom.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                ) {
                    Text(
                        text = "${rooms.size} ambientes · Sin escala",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = DeepNightBottom.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SmartToy,
                            contentDescription = null,
                            tint = SteelAccent,
                            modifier = Modifier.size(11.dp),
                        )
                        Text(
                            text = "Representación esquemática",
                            color = Color.White.copy(alpha = 0.72f),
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
