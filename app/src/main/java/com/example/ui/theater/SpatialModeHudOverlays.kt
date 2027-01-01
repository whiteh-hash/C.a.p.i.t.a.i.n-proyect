package com.example.ui.theater

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GpsNotFixed
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.godseye.GodsEyeSpatialBuilders
import com.example.godseye.RouteFlythroughData
import com.example.godseye.TacticalScenarioData
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TitaniumPrimary
import java.util.Locale
import kotlin.math.roundToInt

private val RouteOrange = Color(0xFFFF9D2E)
private val RouteBlue = Color(0xFF2589FF)
private val TacticalCrimson = Color(0xFFD93636)
private val TacticalSteel = Color(0xFF94A3B8)

/**
 * Komoot-inspired cinematic GPS route telemetry HUD:
 * - Top: clean Distance, Elevation Gain, and Elapsed Time tabular metrics
 * - Bottom: interactive elevation profile area chart filled progressively in orange
 *   synced with the live 3D CesiumJS blue tracker marker and Polaroid photo stacks.
 */
@Composable
fun RouteFlythroughHudOverlay(
    route: RouteFlythroughData,
    sampledElevations: List<Double>?,
    progress: Float,
    isPlaying: Boolean,
    followCamera: Boolean,
    onTogglePlay: () -> Unit,
    onReplay: () -> Unit,
    onSeek: (Float) -> Unit,
    onToggleFollow: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clamped = progress.coerceIn(0f, 1f)
    val elevations = remember(route, sampledElevations) {
        when {
            sampledElevations != null && sampledElevations.size == route.waypoints.size -> sampledElevations
            route.hasRealElevation -> route.waypoints.map { it.elevationM }
            else -> emptyList()
        }
    }
    val hasElevation = elevations.size >= 2 && (elevations.max() - elevations.min()) > 0.5
    val totalGain = remember(elevations, route.totalElevationGainM) {
        if (elevations.size >= 2) {
            var g = 0.0
            for (i in 1 until elevations.size) {
                val d = elevations[i] - elevations[i - 1]
                if (d > 0.0) g += d
            }
            g
        } else {
            route.totalElevationGainM
        }
    }

    val currentDistKm = route.totalDistanceKm * clamped
    val currentElevGain = totalGain * clamped
    val currentTimeSec = route.totalDurationSec * clamped
    val (distVal, distUnit) = GodsEyeSpatialBuilders.formatDistance(currentDistKm)
    val (timeVal, timeUnit) = GodsEyeSpatialBuilders.formatDuration(currentTimeSec)
    val currentElevM = remember(elevations, clamped) {
        if (elevations.isEmpty()) 0.0
        else {
            val pos = clamped * (elevations.lastIndex)
            val lo = pos.toInt().coerceIn(0, elevations.lastIndex)
            val hi = (lo + 1).coerceIn(0, elevations.lastIndex)
            val frac = pos - lo
            elevations[lo] + (elevations[hi] - elevations[lo]) * frac
        }
    }
    val isFinished = clamped >= 0.995f
    val metricShadow = remember {
        Shadow(color = Color.Black.copy(alpha = 0.85f), offset = Offset(0f, 2f), blurRadius = 10f)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("route_flythrough_hud")
    ) {
        // Top soft gradient scrim + tabular telemetry counters
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to ObsidianVoid.copy(alpha = 0.72f),
                            0.72f to ObsidianVoid.copy(alpha = 0.28f),
                            1.0f to Color.Transparent
                        )
                    )
                )
                .displayCutoutPadding()
                .padding(top = 56.dp, start = 18.dp, end = 18.dp, bottom = 22.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (route.title.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(RouteBlue)
                        )
                        Text(
                            text = route.title.uppercase(Locale.ROOT),
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.9.sp,
                            color = TitaniumPrimary.copy(alpha = 0.9f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }

                Row(
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.Bottom
                ) {
                    RouteMetricColumn(
                        label = "DISTANCIA",
                        value = distVal,
                        unit = distUnit,
                        shadow = metricShadow
                    )
                    RouteMetricColumn(
                        label = if (isFinished) "ASCENSO" else "DESNIVEL",
                        value = if (hasElevation) currentElevGain.roundToInt().toString() else "—",
                        unit = if (hasElevation) "M" else "",
                        shadow = metricShadow
                    )
                    RouteMetricColumn(
                        label = "TIEMPO",
                        value = timeVal,
                        unit = timeUnit,
                        shadow = metricShadow
                    )
                }
            }
        }

        // Bottom elevation profile + scrubber + playback controls
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Transparent,
                            0.35f to ObsidianVoid.copy(alpha = 0.56f),
                            1.0f to ObsidianVoid.copy(alpha = 0.90f)
                        )
                    )
                )
                .navigationBarsPadding()
                .displayCutoutPadding()
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (hasElevation) "PERFIL DE ELEVACIÓN" else "PROGRESO DEL RECORRIDO",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.sp,
                        letterSpacing = 1.0.sp,
                        color = TitaniumPrimary.copy(alpha = 0.72f)
                    )
                    if (hasElevation) {
                        val elevFormatted = if (currentElevM >= 10000.0) {
                            "↑ ${"%.0f".format(Locale.US, currentElevM / 1000.0)} km"
                        } else {
                            "↑ ${currentElevM.roundToInt()} m"
                        }
                        Text(
                            text = elevFormatted,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = TitaniumPrimary
                        )
                    } else {
                        Text(
                            text = "${(clamped * 100).roundToInt()}%",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = RouteOrange
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))

                // Interactive elevation profile area chart (supports tap & horizontal scrub)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (hasElevation) 78.dp else 28.dp)
                        .pointerInput(route.sequenceKey) {
                            detectTapGestures { offset ->
                                onSeek((offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f))
                            }
                        }
                        .pointerInput(route.sequenceKey) {
                            detectHorizontalDragGestures { change, _ ->
                                change.consume()
                                onSeek((change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f))
                            }
                        }
                        .testTag("route_elevation_scrubber")
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        if (w <= 4f || h <= 4f) return@Canvas

                        if (!hasElevation) {
                            val cy = h * 0.5f
                            drawLine(
                                color = Color.White.copy(alpha = 0.25f),
                                start = Offset(0f, cy),
                                end = Offset(w, cy),
                                strokeWidth = 3.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                            val cx = w * clamped
                            drawLine(
                                color = RouteOrange,
                                start = Offset(0f, cy),
                                end = Offset(cx, cy),
                                strokeWidth = 3.5.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                            drawCircle(
                                color = Color.White,
                                radius = 6.dp.toPx(),
                                center = Offset(cx, cy)
                            )
                            drawCircle(
                                color = RouteOrange,
                                radius = 3.6.dp.toPx(),
                                center = Offset(cx, cy)
                            )
                            return@Canvas
                        }

                        val minE = elevations.min()
                        val span = (elevations.max() - minE).coerceAtLeast(1.0)
                        val padTop = 8.dp.toPx()
                        val usableH = (h - padTop - 4.dp.toPx()).coerceAtLeast(8f)

                        fun pointAt(idx: Int): Offset {
                            val x = (idx.toFloat() / elevations.lastIndex.coerceAtLeast(1)) * w
                            val norm = ((elevations[idx] - minE) / span).toFloat()
                            val y = padTop + usableH * (1f - norm)
                            return Offset(x, y)
                        }

                        val fullLine = Path()
                        val fullArea = Path()
                        val first = pointAt(0)
                        fullLine.moveTo(first.x, first.y)
                        fullArea.moveTo(0f, h)
                        fullArea.lineTo(first.x, first.y)
                        for (i in 1..elevations.lastIndex) {
                            val p = pointAt(i)
                            fullLine.lineTo(p.x, p.y)
                            fullArea.lineTo(p.x, p.y)
                        }
                        fullArea.lineTo(w, h)
                        fullArea.close()

                        // Base silhouette area gradient
                        drawPath(
                            path = fullArea,
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.03f)),
                                startY = padTop,
                                endY = h
                            )
                        )
                        drawPath(
                            path = fullLine,
                            color = Color.White.copy(alpha = 0.85f),
                            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
                        )

                        // Progressively highlighted orange portion up to current scrubber position
                        val activeX = w * clamped
                        val maxIdx = (clamped * elevations.lastIndex).toInt().coerceIn(0, elevations.lastIndex)
                        val progLine = Path()
                        val progArea = Path()
                        progLine.moveTo(first.x, first.y)
                        progArea.moveTo(0f, h)
                        progArea.lineTo(first.x, first.y)
                        for (i in 1..maxIdx) {
                            val p = pointAt(i)
                            progLine.lineTo(p.x, p.y)
                            progArea.lineTo(p.x, p.y)
                        }
                        val nextIdx = (maxIdx + 1).coerceAtMost(elevations.lastIndex)
                        val segFrac = (clamped * elevations.lastIndex) - maxIdx
                        val pLo = pointAt(maxIdx)
                        val pHi = pointAt(nextIdx)
                        val activeY = pLo.y + (pHi.y - pLo.y) * segFrac
                        progLine.lineTo(activeX, activeY)
                        progArea.lineTo(activeX, activeY)
                        progArea.lineTo(activeX, h)
                        progArea.close()

                        drawPath(
                            path = progArea,
                            brush = Brush.verticalGradient(
                                colors = listOf(RouteOrange.copy(alpha = 0.45f), RouteOrange.copy(alpha = 0.06f)),
                                startY = padTop,
                                endY = h
                            )
                        )
                        drawPath(
                            path = progLine,
                            color = RouteOrange,
                            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
                        )

                        // Current vertical marker + glowing dot
                        drawLine(
                            color = RouteOrange.copy(alpha = 0.82f),
                            start = Offset(activeX, activeY),
                            end = Offset(activeX, h),
                            strokeWidth = 1.2.dp.toPx()
                        )
                        drawCircle(color = Color.White, radius = 5.5.dp.toPx(), center = Offset(activeX, activeY))
                        drawCircle(color = RouteOrange, radius = 3.2.dp.toPx(), center = Offset(activeX, activeY))
                    }
                }

                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("0 km", fontFamily = JetBrainsMonoFamily, fontSize = 9.5.sp, color = TitaniumPrimary.copy(alpha = 0.72f))
                    Text(
                        text = if (route.totalDistanceKm < 1.0) {
                            "${(route.totalDistanceKm * 1000).roundToInt()} m"
                        } else {
                            "${"%.1f".format(Locale.US, route.totalDistanceKm)} km"
                        },
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.5.sp,
                        color = TitaniumPrimary.copy(alpha = 0.85f)
                    )
                }

                Spacer(Modifier.height(8.dp))

                // Compact accessible controls (>= 48.dp touch targets)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Surface(
                            shape = CircleShape,
                            color = RouteOrange.copy(alpha = 0.92f)
                        ) {
                            IconButton(
                                onClick = { if (isFinished) onReplay() else onTogglePlay() },
                                modifier = Modifier.testTag("route_play_pause_button")
                            ) {
                                Icon(
                                    imageVector = when {
                                        isFinished -> Icons.Rounded.Replay
                                        isPlaying -> Icons.Rounded.Pause
                                        else -> Icons.Rounded.PlayArrow
                                    },
                                    contentDescription = if (isFinished) "Repetir ruta" else if (isPlaying) "Pausar ruta" else "Reproducir ruta",
                                    tint = ObsidianVoid,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = onToggleFollow,
                            modifier = Modifier.testTag("route_follow_cam_button")
                        ) {
                            Icon(
                                imageVector = if (followCamera) Icons.Rounded.GpsFixed else Icons.Rounded.GpsNotFixed,
                                contentDescription = if (followCamera) "Seguimiento de cámara activo" else "Cámara libre",
                                tint = if (followCamera) RouteBlue else TitaniumPrimary.copy(alpha = 0.65f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Surface(
                        onClick = onExit,
                        shape = RoundedCornerShape(18.dp),
                        color = ObsidianVoid.copy(alpha = 0.72f),
                        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.28f)),
                        modifier = Modifier.testTag("route_exit_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Salir de ruta",
                                tint = TitaniumPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Salir ruta",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                color = TitaniumPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RouteMetricColumn(
    label: String,
    value: String,
    unit: String,
    shadow: Shadow
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFamily,
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 1.1.sp,
            color = TitaniumPrimary.copy(alpha = 0.76f)
        )
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = value,
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
                lineHeight = 29.sp,
                color = TitaniumPrimary,
                style = androidx.compose.ui.text.TextStyle(shadow = shadow, fontFeatureSettings = "tnum")
            )
            if (unit.isNotBlank()) {
                Text(
                    text = unit,
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = TitaniumPrimary.copy(alpha = 0.85f),
                    modifier = Modifier.padding(bottom = 3.dp)
                )
            }
        }
    }
}

/**
 * Tactical 3D briefing HUD frame (matches templateObjectPhisic reference):
 * - Top-left: ESCENARIO label + compact vector telemetry
 * - Top-right: MAP LINK status + exit control
 * - Bottom: crimson/obsidian status bar, compass azimuth ruler, and wireframe focus schematic.
 * Center viewport remains completely open for physical .glb models & A/B/C/D callout cards.
 */
@Composable
fun TacticalScenarioFrameOverlay(
    scenario: TacticalScenarioData,
    onExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("tactical_scenario_frame")
    ) {
        // Subtle corner framing vignette (never obscures models)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to ObsidianVoid.copy(alpha = 0.50f),
                            0.18f to Color.Transparent,
                            0.82f to Color.Transparent,
                            1.0f to ObsidianVoid.copy(alpha = 0.76f)
                        )
                    )
                )
        )

        // Top-left Scenario Header
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .displayCutoutPadding()
                .padding(start = 12.dp, top = 54.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(2.dp),
                color = Color(0xCC0A131C),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.58f))
            ) {
                Text(
                    text = scenario.scenarioLabel,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                    color = TitaniumPrimary,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
            Text(
                text = "ACTORES: ${scenario.actors.size} · ${if (scenario.isMaritime) "MARÍTIMO" else "ESPACIAL"}",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 8.sp,
                letterSpacing = 0.7.sp,
                color = TacticalSteel
            )
            Text(
                text = "OBJ: ${scenario.focusLabel.take(20)}",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 8.sp,
                letterSpacing = 0.6.sp,
                color = Color(0xFFE2E8F0).copy(alpha = 0.85f)
            )
        }

        // Top-right Map Link + Exit pill (positioned cleanly below close button)
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .displayCutoutPadding()
                .padding(end = 12.dp, top = 62.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = scenario.mapLinkLabel,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.9.sp,
                color = TitaniumPrimary.copy(alpha = 0.9f)
            )
            Text(
                text = "TRACKING ${if (scenario.actors.isNotEmpty()) "LOCKED" else "STANDBY"}",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 7.5.sp,
                letterSpacing = 0.8.sp,
                color = if (scenario.actors.isNotEmpty()) TacticalCrimson else TacticalSteel
            )
            Surface(
                onClick = onExit,
                shape = RoundedCornerShape(4.dp),
                color = Color(0xCC0A131C),
                border = BorderStroke(0.8.dp, TacticalCrimson.copy(alpha = 0.85f)),
                modifier = Modifier.testTag("scenario_exit_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Salir de escena 3D",
                        tint = TitaniumPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Salir 3D",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.sp,
                        color = TitaniumPrimary
                    )
                }
            }
        }

        // Bottom tactical bar: schematic badge + segmented red/black status strip + azimuth ruler
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .displayCutoutPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Miniature wireframe schematic box bottom-left
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Surface(
                    shape = RoundedCornerShape(2.dp),
                    color = Color(0xB808121B),
                    border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.35f)),
                    modifier = Modifier.size(width = 96.dp, height = 44.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
                        val w = size.width
                        val h = size.height
                        val col = Color(0xFFE2E8F0).copy(alpha = 0.78f)
                        val cy = h * 0.54f
                        when (scenario.focusModelKey) {
                            "aircraft_jet" -> {
                                val p = Path().apply {
                                    moveTo(w * 0.1f, cy)
                                    lineTo(w * 0.88f, cy)
                                    moveTo(w * 0.52f, h * 0.16f)
                                    lineTo(w * 0.34f, cy)
                                    lineTo(w * 0.52f, h * 0.88f)
                                    moveTo(w * 0.22f, h * 0.32f)
                                    lineTo(w * 0.14f, cy)
                                    lineTo(w * 0.22f, h * 0.72f)
                                }
                                drawPath(p, col, style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round))
                            }
                            "satellite_orbiter" -> {
                                drawLine(col, Offset(w * 0.12f, cy), Offset(w * 0.88f, cy), strokeWidth = 1.4.dp.toPx())
                                drawRect(col, topLeft = Offset(w * 0.22f, h * 0.2f), size = androidx.compose.ui.geometry.Size(w * 0.14f, h * 0.65f), style = Stroke(1.dp.toPx()))
                                drawRect(col, topLeft = Offset(w * 0.64f, h * 0.2f), size = androidx.compose.ui.geometry.Size(w * 0.14f, h * 0.65f), style = Stroke(1.dp.toPx()))
                            }
                            else -> {
                                // Maritime hull profile wireframe
                                val p = Path().apply {
                                    moveTo(w * 0.12f, cy)
                                    lineTo(w * 0.82f, cy)
                                    lineTo(w * 0.90f, h * 0.36f)
                                    lineTo(w * 0.66f, h * 0.36f)
                                    lineTo(w * 0.62f, h * 0.18f)
                                    lineTo(w * 0.44f, h * 0.18f)
                                    lineTo(w * 0.44f, cy)
                                }
                                drawPath(p, col, style = Stroke(width = 1.3.dp.toPx()))
                                drawCircle(TacticalCrimson, radius = 2.5.dp.toPx(), center = Offset(w * 0.56f, h * 0.24f))
                            }
                        }
                    }
                }

                // Segmented tactical crimson/slate indicator strip
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 10.dp)
                        .height(7.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    val activeSlots = scenario.actors.size.coerceIn(0, 4)
                    repeat(8) { idx ->
                        val isCrimson = idx < activeSlots || idx == 6
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(7.dp)
                                .background(
                                    if (isCrimson) TacticalCrimson.copy(alpha = 0.88f)
                                    else Color(0xFF1E293B).copy(alpha = 0.86f)
                                )
                        )
                    }
                }
            }

            // Bottom azimuth bearing ruler (040 ... 200)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    drawLine(
                        color = Color.White.copy(alpha = 0.35f),
                        start = Offset(0f, h * 0.25f),
                        end = Offset(w, h * 0.25f),
                        strokeWidth = 0.9.dp.toPx()
                    )
                    val ticks = 32
                    for (i in 0..ticks) {
                        val x = (i.toFloat() / ticks) * w
                        val major = i % 4 == 0
                        drawLine(
                            color = Color.White.copy(alpha = if (major) 0.72f else 0.30f),
                            start = Offset(x, h * 0.25f),
                            end = Offset(x, if (major) h * 0.78f else h * 0.54f),
                            strokeWidth = (if (major) 1.2f else 0.8f).dp.toPx()
                        )
                    }
                    // Center heading triangle pointer
                    val tri = Path().apply {
                        moveTo(w * 0.5f, h * 0.34f)
                        lineTo(w * 0.5f - 4.dp.toPx(), 0f)
                        lineTo(w * 0.5f + 4.dp.toPx(), 0f)
                        close()
                    }
                    drawPath(tri, Color.White)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val base = scenario.compassCenterDeg.roundToInt()
                    for (off in listOf(-60, -30, 0, 30, 60)) {
                        val deg = ((base + off) % 360 + 360) % 360
                        Text(
                            text = String.format(Locale.US, "%03d", deg),
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 8.sp,
                            color = if (off == 0) TitaniumPrimary else TacticalSteel.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }
    }
}
