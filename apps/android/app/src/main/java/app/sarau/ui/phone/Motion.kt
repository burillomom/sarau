package app.sarau.ui.phone

import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sarau.ui.theme.LocalSarauColors
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

object SarauMotion {
    val PressSpring = spring<Float>(dampingRatio = 0.72f, stiffness = 950f)
    val PillSlideSpring = spring<Float>(dampingRatio = 0.76f, stiffness = 460f)
    val TvFocusSpring = spring<Float>(dampingRatio = 0.78f, stiffness = 460f)
    val HeartPopSpring = spring<Float>(dampingRatio = 0.42f, stiffness = 520f)
    val CoverScaleSpring = spring<Float>(dampingRatio = 0.74f, stiffness = 340f)
    val SheetEnterSpring = spring<IntOffset>(dampingRatio = 0.86f, stiffness = 400f)
    val MorphCornerSpring = spring<Dp>(dampingRatio = 0.72f, stiffness = 480f)
    val RerollSpring = spring<Float>(dampingRatio = 0.74f, stiffness = 300f)
}

@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
}

fun Modifier.bounceClickable(
    pressedScale: Float = 0.96f,
    enabled: Boolean = true,
    haptic: Boolean = false,
    onClick: () -> Unit,
): Modifier = composed {
    val reducedMotion = rememberReducedMotion()
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !reducedMotion) pressedScale else 1f,
        animationSpec = SarauMotion.PressSpring,
        label = "bounceScale",
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = LocalIndication.current,
            enabled = enabled,
            onClick = {
                if (haptic) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onClick()
            },
        )
}

@Composable
fun EqualizerBars(
    isPlaying: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = rememberReducedMotion()
    if (!isPlaying || reducedMotion) {
        Canvas(modifier = modifier.size(14.dp)) {
            val barWidth = size.width * 0.22f
            val gap = (size.width - barWidth * 3f) / 2f
            val radius = CornerRadius(barWidth / 2f, barWidth / 2f)
            val heights = if (isPlaying) floatArrayOf(0.55f, 0.90f, 0.65f) else floatArrayOf(0.32f, 0.50f, 0.28f)
            for (i in 0..2) {
                val h = size.height * heights[i]
                drawRoundRect(
                    color = color,
                    topLeft = Offset(i * (barWidth + gap), size.height - h),
                    size = Size(barWidth, h),
                    cornerRadius = radius,
                )
            }
        }
        return
    }

    val transition = rememberInfiniteTransition(label = "eq")
    val bar1 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 460, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "eq1",
    )
    val bar2 by transition.animateFloat(
        initialValue = 0.85f,
        targetValue = 0.30f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 380, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "eq2",
    )
    val bar3 by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.90f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 540, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "eq3",
    )

    Canvas(modifier = modifier.size(14.dp)) {
        val barWidth = size.width * 0.22f
        val gap = (size.width - barWidth * 3f) / 2f
        val radius = CornerRadius(barWidth / 2f, barWidth / 2f)
        val heights = floatArrayOf(bar1, bar2, bar3)
        for (i in 0..2) {
            val h = (size.height * heights[i]).coerceAtLeast(barWidth)
            drawRoundRect(
                color = color,
                topLeft = Offset(i * (barWidth + gap), size.height - h),
                size = Size(barWidth, h),
                cornerRadius = radius,
            )
        }
    }
}

@Immutable
data class DockItem(
    val key: Any,
    val label: String,
    val icon: ImageVector,
)

@Composable
internal fun SlidingFloatingDock(
    items: List<DockItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    dimmed: Boolean = false,
) {
    if (items.isEmpty()) return
    val colors = LocalSarauColors.current
    val reducedMotion = rememberReducedMotion()
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val clampedSelected = selectedIndex.coerceIn(0, items.lastIndex)
    val pillPos = remember { Animatable(clampedSelected.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    var lastDragSlot by remember { mutableIntStateOf(clampedSelected) }

    val pillAlpha by animateFloatAsState(
        targetValue = if (dimmed) 0.55f else 1f,
        animationSpec = tween(200),
        label = "dockPillAlpha",
    )

    LaunchedEffect(clampedSelected, isDragging, reducedMotion) {
        if (!isDragging) {
            lastDragSlot = clampedSelected
            if (reducedMotion) {
                pillPos.snapTo(clampedSelected.toFloat())
            } else {
                pillPos.animateTo(clampedSelected.toFloat(), SarauMotion.PillSlideSpring)
            }
        }
    }

    val dockShape = RoundedCornerShape(28.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(14.dp, dockShape)
            .clip(dockShape)
            .background(colors.surfaceElevated.copy(alpha = 0.96f))
            .border(1.dp, colors.border.copy(alpha = 0.65f), dockShape)
            .pointerInput(items.size) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        val slot = ((offset.x / size.width.coerceAtLeast(1)) * items.size - 0.5f)
                            .coerceIn(0f, items.lastIndex.toFloat())
                        lastDragSlot = slot.roundToInt().coerceIn(0, items.lastIndex)
                        scope.launch { pillPos.snapTo(slot) }
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val slot = ((change.position.x / size.width.coerceAtLeast(1)) * items.size - 0.5f)
                            .coerceIn(0f, items.lastIndex.toFloat())
                        val rounded = slot.roundToInt().coerceIn(0, items.lastIndex)
                        if (rounded != lastDragSlot) {
                            lastDragSlot = rounded
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        scope.launch { pillPos.snapTo(slot) }
                    },
                    onDragEnd = {
                        val target = lastDragSlot
                        isDragging = false
                        onSelect(target)
                        scope.launch {
                            if (reducedMotion) {
                                pillPos.snapTo(target.toFloat())
                            } else {
                                pillPos.animateTo(target.toFloat(), SarauMotion.PillSlideSpring)
                            }
                        }
                    },
                    onDragCancel = {
                        val target = clampedSelected
                        isDragging = false
                        scope.launch {
                            if (reducedMotion) {
                                pillPos.snapTo(target.toFloat())
                            } else {
                                pillPos.animateTo(target.toFloat(), SarauMotion.PillSlideSpring)
                            }
                        }
                    },
                )
            }
            .padding(horizontal = 6.dp, vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val slotWidth = size.width / items.size.coerceAtLeast(1)
                    val stretch = if (reducedMotion) {
                        0f
                    } else {
                        (abs(pillPos.velocity) * 0.016f).coerceIn(0f, 0.28f)
                    }
                    val centerX = (pillPos.value + 0.5f) * slotWidth
                    val insetH = 2.dp.toPx()
                    val pillWidth = ((slotWidth - insetH * 2f) * (1f + stretch)).coerceAtMost(size.width)
                    val pillHeight = size.height * (1f - stretch * 0.12f)
                    val left = (centerX - pillWidth / 2f).coerceIn(0f, (size.width - pillWidth).coerceAtLeast(0f))
                    val top = (size.height - pillHeight) / 2f
                    val corner = CornerRadius(22.dp.toPx(), 22.dp.toPx())

                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to colors.accent.copy(alpha = 0.28f * pillAlpha),
                                1f to colors.accent.copy(alpha = 0.14f * pillAlpha),
                            ),
                            startY = top,
                            endY = top + pillHeight,
                        ),
                        topLeft = Offset(left, top),
                        size = Size(pillWidth, pillHeight),
                        cornerRadius = corner,
                    )
                    drawRoundRect(
                        color = colors.accentStrong.copy(alpha = 0.36f * pillAlpha),
                        topLeft = Offset(left, top),
                        size = Size(pillWidth, pillHeight),
                        cornerRadius = corner,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                    val barW = 22.dp.toPx().coerceAtMost(pillWidth * 0.5f)
                    val barH = 2.5.dp.toPx()
                    drawRoundRect(
                        color = colors.accentStrong.copy(alpha = 0.90f * pillAlpha),
                        topLeft = Offset(left + (pillWidth - barW) / 2f, top + 3.dp.toPx()),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                    )
                },
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { idx, item ->
                val isSelected = idx == clampedSelected
                val itemTint by animateColorAsState(
                    targetValue = if (isSelected) colors.accentStrong else colors.inkMuted,
                    animationSpec = tween(180),
                    label = "dockItemTint",
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(22.dp))
                        .bounceClickable(pressedScale = 0.92f, haptic = true) { onSelect(idx) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Icon(
                        item.icon,
                        contentDescription = item.label,
                        tint = itemTint,
                        modifier = Modifier
                            .size(21.dp)
                            .graphicsLayer {
                                if (!reducedMotion) {
                                    val prox = (1f - abs(pillPos.value - idx)).coerceIn(0f, 1f)
                                    val s = 1f + 0.10f * prox
                                    scaleX = s
                                    scaleY = s
                                    translationY = -1.5.dp.toPx() * prox
                                }
                            },
                    )
                    Text(
                        item.label,
                        color = itemTint,
                        fontSize = 10.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun SlidingSegmentedPill(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    containerColor: Color,
    pillColor: Color,
    activeTextColor: Color,
    inactiveTextColor: Color,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return
    val reducedMotion = rememberReducedMotion()
    val clamped = selectedIndex.coerceIn(0, options.lastIndex)
    val pillPos = remember { Animatable(clamped.toFloat()) }

    LaunchedEffect(clamped, reducedMotion) {
        if (reducedMotion) {
            pillPos.snapTo(clamped.toFloat())
        } else {
            pillPos.animateTo(clamped.toFloat(), SarauMotion.PillSlideSpring)
        }
    }

    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(containerColor)
            .padding(3.dp)
            .drawBehind {
                val slotWidth = size.width / options.size.coerceAtLeast(1)
                val stretch = if (reducedMotion) {
                    0f
                } else {
                    (abs(pillPos.velocity) * 0.012f).coerceIn(0f, 0.18f)
                }
                val centerX = (pillPos.value + 0.5f) * slotWidth
                val pillWidth = (slotWidth * (1f + stretch)).coerceAtMost(size.width)
                val left = (centerX - pillWidth / 2f).coerceIn(0f, (size.width - pillWidth).coerceAtLeast(0f))
                val corner = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(
                    color = pillColor,
                    topLeft = Offset(left, 0f),
                    size = Size(pillWidth, size.height),
                    cornerRadius = corner,
                )
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { idx, label ->
            val active = idx == clamped
            val textColor by animateColorAsState(
                targetValue = if (active) activeTextColor else inactiveTextColor,
                animationSpec = tween(180),
                label = "segPillText",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .bounceClickable(pressedScale = 0.94f, haptic = true) { onSelect(idx) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = textColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

fun Modifier.slidingVerticalRailBackground(
    itemCount: Int,
    activeIndex: Int,
    itemSpacingDp: Dp = 6.dp,
    accentColor: Color,
    accentStrong: Color,
    pillCornerDp: Dp = 12.dp,
    pillAlpha: Float = 1f,
    barWidthDp: Dp = 3.5.dp,
    useFocusSpring: Boolean = false,
): Modifier = composed {
    if (itemCount <= 0) return@composed this
    val reducedMotion = rememberReducedMotion()
    val clamped = activeIndex.coerceIn(0, itemCount - 1)
    val animPos = remember { Animatable(clamped.toFloat()) }

    LaunchedEffect(clamped, reducedMotion, useFocusSpring) {
        if (reducedMotion) {
            animPos.snapTo(clamped.toFloat())
        } else {
            val spec = if (useFocusSpring) SarauMotion.TvFocusSpring else SarauMotion.PillSlideSpring
            animPos.animateTo(clamped.toFloat(), spec)
        }
    }

    drawBehind {
        val spacingPx = itemSpacingDp.toPx()
        val totalSpacing = spacingPx * (itemCount - 1).coerceAtLeast(0)
        val slotHeight = ((size.height - totalSpacing) / itemCount).coerceAtLeast(1f)
        val top = (slotHeight + spacingPx) * animPos.value
        val corner = CornerRadius(pillCornerDp.toPx(), pillCornerDp.toPx())

        drawRoundRect(
            brush = Brush.horizontalGradient(
                colorStops = arrayOf(
                    0f to accentColor.copy(alpha = 0.26f * pillAlpha),
                    1f to accentColor.copy(alpha = 0.12f * pillAlpha),
                ),
            ),
            topLeft = Offset(0f, top),
            size = Size(size.width, slotHeight),
            cornerRadius = corner,
        )
        drawRoundRect(
            color = accentStrong.copy(alpha = 0.34f * pillAlpha),
            topLeft = Offset(0f, top),
            size = Size(size.width, slotHeight),
            cornerRadius = corner,
            style = Stroke(width = 1.dp.toPx()),
        )
        val barW = barWidthDp.toPx()
        val barH = (slotHeight * 0.50f).coerceAtLeast(14.dp.toPx())
        drawRoundRect(
            color = accentStrong.copy(alpha = 0.95f * pillAlpha),
            topLeft = Offset(2.dp.toPx(), top + (slotHeight - barH) / 2f),
            size = Size(barW, barH),
            cornerRadius = CornerRadius(barW / 2f, barW / 2f),
        )
    }
}

@Composable
internal fun AnimatedHeartIcon(
    starred: Boolean,
    contentDescription: String?,
    activeTint: Color,
    inactiveTint: Color,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = rememberReducedMotion()
    val tint by animateColorAsState(
        targetValue = if (starred) activeTint else inactiveTint,
        animationSpec = tween(180),
        label = "heartTint",
    )
    val scale = remember { Animatable(1f) }
    var wasInitialized by remember { mutableStateOf(false) }

    LaunchedEffect(starred, reducedMotion) {
        if (!wasInitialized) {
            wasInitialized = true
            return@LaunchedEffect
        }
        if (starred && !reducedMotion) {
            scale.snapTo(1.26f)
            scale.animateTo(1f, SarauMotion.HeartPopSpring)
        } else {
            scale.snapTo(1f)
        }
    }

    Icon(
        if (starred) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        },
    )
}
