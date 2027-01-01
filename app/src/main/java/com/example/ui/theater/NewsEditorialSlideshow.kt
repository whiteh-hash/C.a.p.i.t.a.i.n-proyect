package com.example.ui.theater

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.ui.state.ReportPanel
import com.example.ui.state.ReportSession
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LibreBaskervilleFamily
import com.example.ui.theme.PlayfairDisplayFamily
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val ParchmentLight = Color(0xFFECE7DE)
private val ParchmentWarm = Color(0xFFE0D9CC)
private val ParchmentEdge = Color(0xFFCBBFAD)
private val InkCharcoal = Color(0xFF1A1816)
private val InkSecondary = Color(0xFF39342F)
private val ArchivalCrimson = Color(0xFF8E1D24)
private val ArchivalCrimsonDark = Color(0xFF6B141A)
private val InkDust = Color(0xFF2B2622)

/**
 * Editorial documentary slideshow reserved for news and current-events briefings
 * ("qué está pasando") with real images, archival parchment grain, oversized serif
 * watermark typography, crimson ribbon labels, and jagged brush-stroke wipe transitions.
 */
@Composable
fun NewsEditorialSlideshow(
    session: ReportSession,
    activeSpokenSegment: String,
    onSelectIndex: (Int) -> Unit,
    onRepeat: () -> Unit,
    onTogglePlainText: () -> Unit,
    onOpenUrlInWindow: (String, String) -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val panels = session.panels
    val activeIdx = session.activeIndex.coerceIn(0, (panels.size - 1).coerceAtLeast(0))
    val activePanel = panels.getOrNull(activeIdx) ?: return

    val brushWipe = remember { Animatable(1f) }
    val contentReveal = remember { Animatable(1f) }

    LaunchedEffect(activePanel.id) {
        brushWipe.snapTo(0f)
        contentReveal.snapTo(0f)
        brushWipe.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 720, easing = FastOutSlowInEasing)
        )
        contentReveal.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 560, easing = FastOutSlowInEasing)
        )
    }

    val filmTransition = rememberInfiniteTransition(label = "editorial_film")
    val kbProgress by filmTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "editorial_ken_burns"
    )
    val dustDrift by filmTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "editorial_dust"
    )

    var dragAccum by remember(activeIdx) { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(ParchmentLight, ParchmentWarm, ParchmentEdge)
                )
            )
            .pointerInput(activeIdx, panels.size) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (dragAccum < -72f && activeIdx < panels.lastIndex) {
                            onSelectIndex(activeIdx + 1)
                        } else if (dragAccum > 72f && activeIdx > 0) {
                            onSelectIndex(activeIdx - 1)
                        }
                        dragAccum = 0f
                    },
                    onDragCancel = { dragAccum = 0f },
                    onHorizontalDrag = { _, delta -> dragAccum += delta }
                )
            }
            .testTag("news_editorial_slideshow")
    ) {
        // 1. Subtle archival photo backdrop + Ken Burns motion + sepia-slate grading
        AnimatedContent(
            targetState = activeIdx to activePanel,
            transitionSpec = {
                fadeIn(animationSpec = tween(420)) togetherWith fadeOut(animationSpec = tween(360))
            },
            label = "editorial_slide_photo",
            modifier = Modifier.fillMaxSize()
        ) { (slideIndex, panel) ->
            EditorialPhotoBackdrop(
                panel = panel,
                slideIndex = slideIndex,
                kbProgress = kbProgress,
                modifier = Modifier.fillMaxSize()
            )
        }

        // 2. Oversized translucent high-contrast serif watermark bleeding across the frame
        val watermarkWord = remember(activePanel.headline, activePanel.eyebrow) {
            NewsEditorialHelpers.extractWatermarkWord(activePanel.headline, activePanel.eyebrow)
        }
        val watermarkShift = if (activeIdx % 2 == 0) {
            (-36f + kbProgress * 44f)
        } else {
            (28f - kbProgress * 44f)
        }
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = if (activeIdx % 3 == 1) Alignment.BottomEnd else Alignment.CenterStart
        ) {
            Text(
                text = watermarkWord,
                fontFamily = PlayfairDisplayFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 122.sp,
                lineHeight = 112.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Visible,
                color = InkCharcoal.copy(alpha = 0.22f),
                modifier = Modifier
                    .padding(bottom = if (activeIdx % 3 == 1) 110.dp else 0.dp)
                    .graphicsLayer {
                        translationX = watermarkShift
                        scaleX = 1.06f
                        scaleY = 1.06f
                    }
            )
        }

        // 3. Soft editorial parchment scrim for effortless text legibility over any news photo
        val layoutSlot = activeIdx % 3
        val scrimBrush = if (layoutSlot == 1) {
            Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to ParchmentLight.copy(alpha = 0.88f),
                    0.38f to ParchmentLight.copy(alpha = 0.66f),
                    0.66f to ParchmentLight.copy(alpha = 0.16f),
                    1.0f to ParchmentWarm.copy(alpha = 0.72f)
                )
            )
        } else {
            Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to ParchmentLight.copy(alpha = 0.64f),
                    0.32f to ParchmentLight.copy(alpha = 0.14f),
                    0.62f to ParchmentLight.copy(alpha = 0.64f),
                    1.0f to ParchmentLight.copy(alpha = 0.94f)
                )
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scrimBrush)
        )

        // 4. Procedural archival paper grain, vertical film scratches, and drifting ink speckles
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawArchivalPaperOverlay(
                seed = activeIdx + 1,
                drift = dustDrift
            )
        }

        // 5. Editorial typography stack (date stamp + crimson ribbon + headline + summary)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .displayCutoutPadding()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 68.dp)
        ) {
            val blockAlignment = when (layoutSlot) {
                1 -> Alignment.TopStart
                2 -> Alignment.CenterStart
                else -> Alignment.BottomStart
            }
            val blockMaxWidth = maxWidth.coerceAtMost(520.dp)
            val isWideEditorial = maxWidth >= 560.dp
            val displayDate = remember(activePanel.publishedAt, session.generatedAt) {
                NewsEditorialHelpers.formatEditorialDate(activePanel.publishedAt, session.generatedAt)
            }
            val ribbonLabel = remember(activePanel.eyebrow, session.title) {
                NewsEditorialHelpers.formatSourceRibbon(activePanel.eyebrow, session.title)
            }
            val domainLabel = remember(activePanel.referenceUrl) {
                NewsEditorialHelpers.extractDomainLabel(activePanel.referenceUrl)
            }
            val reveal = contentReveal.value
            val spokenOrBody = remember(activeSpokenSegment, activePanel.body, session.isPlaying) {
                if (session.isPlaying && activeSpokenSegment.isNotBlank()) activeSpokenSegment else activePanel.body
            }

            Column(
                modifier = Modifier
                    .align(blockAlignment)
                    .widthIn(max = blockMaxWidth)
                    .padding(bottom = if (layoutSlot == 0) 20.dp else 0.dp)
                    .graphicsLayer {
                        alpha = 0.25f + 0.75f * reveal
                        translationY = (1f - reveal) * 20f
                    }
            ) {
                // Fine horizontal editorial date line
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(22.dp)
                            .height(1.5.dp)
                            .background(ArchivalCrimson)
                    )
                    Text(
                        text = displayDate,
                        fontFamily = LibreBaskervilleFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.5.sp,
                        letterSpacing = 0.4.sp,
                        color = InkCharcoal.copy(alpha = 0.88f)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Signature distressed crimson ribbon banner
                EditorialCrimsonRibbon(
                    text = ribbonLabel,
                    revealProgress = reveal
                )

                Spacer(modifier = Modifier.height(12.dp))

                // High-contrast serif headline
                Text(
                    text = activePanel.headline,
                    fontFamily = PlayfairDisplayFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (isWideEditorial) 30.sp else 24.sp,
                    lineHeight = if (isWideEditorial) 36.sp else 30.sp,
                    color = InkCharcoal,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )

                if (spokenOrBody.isNotBlank() && spokenOrBody != activePanel.headline) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = spokenOrBody,
                        fontFamily = LibreBaskervilleFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 13.5.sp,
                        lineHeight = 20.5.sp,
                        color = InkSecondary,
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (activePanel.referenceUrl.startsWith("https://")) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Surface(
                        onClick = { onOpenUrlInWindow(activePanel.referenceUrl, activePanel.headline) },
                        shape = RoundedCornerShape(4.dp),
                        color = ParchmentLight.copy(alpha = 0.9f),
                        border = BorderStroke(1.dp, ArchivalCrimson.copy(alpha = 0.55f)),
                        modifier = Modifier.testTag("editorial_open_source_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = "Abrir noticia original",
                                tint = ArchivalCrimson,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = domainLabel.ifBlank { "Leer fuente" },
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                color = InkCharcoal
                            )
                        }
                    }
                }
            }
        }

        // 6. Jagged diagonal parchment paint-brush transition sweep on slide change
        val wipeVal = brushWipe.value
        if (wipeVal < 0.99f) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawBrushWipeOverlay(progress = wipeVal, seed = activeIdx)
            }
        }

        // 7. Minimal Top Archival Masthead + Close button (>=48dp touch targets)
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .displayCutoutPadding()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(start = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(ArchivalCrimson)
                )
                Text(
                    text = "${(activeIdx + 1).toString().padStart(2, '0')} / ${panels.size.toString().padStart(2, '0')}",
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                    color = InkCharcoal
                )
                Text(
                    text = "· EDICIÓN",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    letterSpacing = 1.1.sp,
                    color = InkSecondary.copy(alpha = 0.85f)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onTogglePlainText,
                    modifier = Modifier.testTag("editorial_plaintext_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Description,
                        contentDescription = "Ver texto plano",
                        tint = InkCharcoal,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onSave,
                    modifier = Modifier.testTag("editorial_save_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BookmarkBorder,
                        contentDescription = "Guardar informe",
                        tint = InkCharcoal,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("editorial_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Cerrar slideshow",
                        tint = InkCharcoal,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        // 8. Minimal Bottom Timeline Scrubber + Navigation Controls (>=48dp touch targets)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            // Segmented crimson editorial progress bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                panels.forEachIndexed { idx, _ ->
                    val filled = idx <= activeIdx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(3.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(if (filled) ArchivalCrimson else InkCharcoal.copy(alpha = 0.2f))
                            .clickable { onSelectIndex(idx) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = { if (activeIdx > 0) onSelectIndex(activeIdx - 1) },
                    enabled = activeIdx > 0,
                    modifier = Modifier.testTag("editorial_prev_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ChevronLeft,
                        contentDescription = "Noticia anterior",
                        tint = if (activeIdx > 0) InkCharcoal else InkCharcoal.copy(alpha = 0.3f),
                        modifier = Modifier.size(26.dp)
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onRepeat,
                        modifier = Modifier.testTag("editorial_replay_button")
                    ) {
                        Icon(
                            imageVector = if (session.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            contentDescription = if (session.isPlaying) "Pausar narración" else "Reproducir narración",
                            tint = ArchivalCrimson,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    IconButton(
                        onClick = { onSelectIndex(0) },
                        modifier = Modifier.testTag("editorial_restart_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Replay,
                            contentDescription = "Volver al inicio",
                            tint = InkCharcoal,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                IconButton(
                    onClick = { if (activeIdx < panels.lastIndex) onSelectIndex(activeIdx + 1) },
                    enabled = activeIdx < panels.lastIndex,
                    modifier = Modifier.testTag("editorial_next_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = "Siguiente noticia",
                        tint = if (activeIdx < panels.lastIndex) InkCharcoal else InkCharcoal.copy(alpha = 0.3f),
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorialCrimsonRibbon(
    text: String,
    revealProgress: Float,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .graphicsLayer {
                scaleX = 0.88f + 0.12f * revealProgress
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
            }
            .drawBehind {
                // Subtle offset stamp shadow mimicking hand-cut archival paper strip
                drawRect(
                    color = InkCharcoal.copy(alpha = 0.22f),
                    topLeft = Offset(3.dp.toPx(), 3.dp.toPx()),
                    size = size
                )
            },
        shape = RoundedCornerShape(1.dp),
        color = ArchivalCrimson,
        border = BorderStroke(0.5.dp, ArchivalCrimsonDark)
    ) {
        Text(
            text = text,
            fontFamily = PlayfairDisplayFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            letterSpacing = 1.6.sp,
            color = Color(0xFFFBF8F3),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun EditorialPhotoBackdrop(
    panel: ReportPanel,
    slideIndex: Int,
    kbProgress: Float,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var failed by remember(panel.imageUrl) { mutableStateOf(false) }
    val hasValidImage = panel.imageUrl.startsWith("https://") && !failed

    val archivalColorFilter = remember {
        // Low saturation + warm sepia archival tone reminiscent of documentary print plates
        val cm = ColorMatrix(
            floatArrayOf(
                0.56f, 0.36f, 0.12f, 0f, -6f,
                0.34f, 0.52f, 0.14f, 0f, -8f,
                0.24f, 0.28f, 0.38f, 0f, -10f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        ColorFilter.colorMatrix(cm)
    }

    val dir = if (slideIndex % 2 == 0) 1f else -1f
    val scale = 1.04f + kbProgress * 0.08f
    val panX = dir * (-18f + kbProgress * 36f)
    val panY = (kbProgress - 0.5f) * 14f

    Box(modifier = modifier) {
        if (hasValidImage) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(panel.imageUrl)
                    .crossfade(400)
                    .build(),
                contentDescription = panel.headline,
                contentScale = ContentScale.Crop,
                colorFilter = archivalColorFilter,
                onError = { failed = true },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = panX
                        translationY = panY
                    }
            )
        } else {
            // Engraved archival print fallback when a news source has no verified photograph
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF45403B), Color(0xFF6B6359), Color(0xFFD6CEC2))
                        )
                    )
            ) {
                drawArchivalFallbackPlate(slideIndex)
            }
        }
    }
}

private fun DrawScope.drawArchivalFallbackPlate(seed: Int) {
    val cx = size.width * (if (seed % 2 == 0) 0.68f else 0.34f)
    val cy = size.height * 0.38f
    val baseR = size.minDimension * 0.34f

    // Faint architectural / printmaker rings & crosshair lines
    val strokeColor = ParchmentLight.copy(alpha = 0.22f)
    for (i in 1..4) {
        drawCircle(
            color = strokeColor,
            radius = baseR * (0.35f + i * 0.25f),
            center = Offset(cx, cy),
            style = Stroke(width = if (i == 2) 2.2f else 1.0f)
        )
    }
    for (a in 0 until 8) {
        val rad = (a * 45.0) * PI / 180.0
        drawLine(
            color = strokeColor.copy(alpha = 0.16f),
            start = Offset(cx + (cos(rad) * baseR * 0.2f).toFloat(), cy + (sin(rad) * baseR * 0.2f).toFloat()),
            end = Offset(cx + (cos(rad) * baseR * 1.45f).toFloat(), cy + (sin(rad) * baseR * 1.45f).toFloat()),
            strokeWidth = 1f
        )
    }
    // Fine diagonal hatching reminiscent of copperplate engravings
    val step = 22f
    var x = -size.height
    while (x < size.width + size.height) {
        drawLine(
            color = InkCharcoal.copy(alpha = 0.06f),
            start = Offset(x, 0f),
            end = Offset(x + size.height * 0.45f, size.height),
            strokeWidth = 1f
        )
        x += step
    }
}

private fun DrawScope.drawArchivalPaperOverlay(seed: Int, drift: Float) {
    val w = size.width
    val h = size.height

    // Subtle vertical film scratches
    for (i in 0..7) {
        val rx = pseudoRand(seed * 17 + i * 31) * w
        val yStart = ((pseudoRand(seed * 11 + i * 23) + drift * 0.18f) % 1f) * h
        val len = 60f + pseudoRand(seed * 5 + i * 19) * 180f
        drawLine(
            color = InkDust.copy(alpha = 0.065f + (i % 3) * 0.025f),
            start = Offset(rx, yStart),
            end = Offset(rx + (if (i % 2 == 0) 0.5f else -0.5f), yStart + len),
            strokeWidth = 1.0f,
            cap = StrokeCap.Round
        )
    }

    // Organic archival ink speckles & dust flecks
    for (j in 0..42) {
        val sx = pseudoRand(seed * 41 + j * 13) * w
        val sy = ((pseudoRand(seed * 29 + j * 7) + drift * 0.03f * ((j % 3) + 1)) % 1f) * h
        val radius = 0.9f + pseudoRand(seed * 13 + j * 37) * 2.4f
        drawCircle(
            color = if (j % 9 == 0) ArchivalCrimson.copy(alpha = 0.24f) else InkDust.copy(alpha = 0.16f + (j % 4) * 0.05f),
            radius = radius,
            center = Offset(sx, sy)
        )
    }

    // Subtle archival border vignette lines
    val pad = 10.dp.toPx()
    drawRect(
        color = InkCharcoal.copy(alpha = 0.09f),
        topLeft = Offset(pad, pad),
        size = androidx.compose.ui.geometry.Size(w - pad * 2, h - pad * 2),
        style = Stroke(width = 1f)
    )
}

private fun DrawScope.drawBrushWipeOverlay(progress: Float, seed: Int) {
    // Sweeps jagged parchment brush strokes off to the right/left as the new slide emerges
    val w = size.width
    val h = size.height
    val dir = if (seed % 2 == 0) 1f else -1f
    val alpha = (1f - progress * 0.9f).coerceIn(0f, 1f)
    val bandCount = 4
    for (b in 0 until bandCount) {
        val y0 = (h / bandCount) * b - 24f
        val y1 = y0 + (h / bandCount) + 48f
        val leadX = if (dir > 0f) {
            w * (progress * 1.38f - 0.12f * b)
        } else {
            w * (1f - progress * 1.38f + 0.12f * b)
        }
        val path = Path().apply {
            if (dir > 0f) {
                moveTo(leadX - w * 0.22f, y0)
                lineTo(leadX + 38f, y0 + (y1 - y0) * 0.2f)
                lineTo(leadX - 24f, y0 + (y1 - y0) * 0.45f)
                lineTo(leadX + 52f, y0 + (y1 - y0) * 0.72f)
                lineTo(leadX - 18f, y1)
                lineTo(w * 1.15f, y1)
                lineTo(w * 1.15f, y0)
            } else {
                moveTo(-w * 0.15f, y0)
                lineTo(leadX - 38f, y0 + (y1 - y0) * 0.22f)
                lineTo(leadX + 26f, y0 + (y1 - y0) * 0.50f)
                lineTo(leadX - 46f, y0 + (y1 - y0) * 0.78f)
                lineTo(leadX + 18f, y1)
                lineTo(-w * 0.15f, y1)
            }
            close()
        }
        drawPath(path, color = ParchmentLight.copy(alpha = alpha))
        drawPath(path, color = InkCharcoal.copy(alpha = alpha * 0.14f), style = Stroke(width = 3f))
    }
}

private fun pseudoRand(n: Int): Float {
    val x = sin(n * 12.9898 + 78.233) * 43758.5453
    return (x - kotlin.math.floor(x)).toFloat()
}
