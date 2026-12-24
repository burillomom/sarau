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
import androidx.compose.ui.graphics.Color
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
    val PressSpring = spring<Float>(dampingRatio = 0.88f, stiffness = 950f)
    val PillSlideSpring = spring<Float>(dampingRatio = 0.86f, stiffness = 520f)
    val TvFocusSpring = spring<Float>(dampingRatio = 0.78f, stiffness = 460f)
    val HeartPopSpring = spring<Float>(dampingRatio = 0.42f, stiffness = 520f)
    val CoverScaleSpring = spring<Float>(dampingRatio = 0.74f, stiffness = 340f)
    val SheetEnterSpring = spring<IntOffset>(dampingRatio = 0.86f, stiffness = 400f)
    val MorphCornerSpring = spring<Dp>(dampingRatio = 0.86f, stiffness = 500f)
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
            val radius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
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
        val radius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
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

    // Strictly concentric architectural console dock: 14dp outer - 6dp padding = 8dp inner
    val dockShape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(10.dp, dockShape)
            .clip(dockShape)
            .background(colors.surface.copy(alpha = 0.97f))
            .border(1.dp, colors.border.copy(alpha = 0.62f), dockShape)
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
            .padding(6.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val slotWidth = size.width / items.size.coerceAtLeast(1)
                    val stretch = if (reducedMotion) {
                        0f
                    } else {
                        (abs(pillPos.velocity) * 0.012f).coerceIn(0f, 0.18f)
                    }
                    val centerX = (pillPos.value + 0.5f) * slotWidth
                    val pillWidth = (slotWidth * (1f + stretch)).coerceAtMost(size.width)
                    val left = (centerX - pillWidth / 2f).coerceIn(0f, (size.width - pillWidth).coerceAtLeast(0f))
                    val corner = CornerRadius(8.dp.toPx(), 8.dp.toPx())

                    drawRoundRect(
                        color = colors.surfaceActive.copy(alpha = 0.96f * pillAlpha),
                        topLeft = Offset(left, 0f),
                        size = Size(pillWidth, size.height),
                        cornerRadius = corner,
                    )
                    // Logo-derived square brass accent period at top of active slot
                    val sq = 4.dp.toPx()
                    drawRect(
                        color = colors.accent.copy(alpha = pillAlpha),
                        topLeft = Offset(left + (pillWidth - sq) / 2f, 3.dp.toPx()),
                        size = Size(sq, sq),
                    )
                },
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { idx, item ->
                val isSelected = idx == clampedSelected
                val iconTint by animateColorAsState(
                    targetValue = if (isSelected) colors.accentStrong else colors.inkMuted,
                    animationSpec = tween(180),
                    label = "dockItemTint",
                )
                val labelTint by animateColorAsState(
                    targetValue = if (isSelected) colors.ink else colors.inkMuted,
                    animationSpec = tween(180),
                    label = "dockLabelTint",
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .bounceClickable(pressedScale = 0.94f, haptic = true) { onSelect(idx) }
                        .padding(top = 10.dp, bottom = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Icon(
                        item.icon,
                        contentDescription = item.label,
                        tint = iconTint,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        item.label,
                        color = labelTint,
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
    val colors = LocalSarauColors.current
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

    // Concentric architectural switch: 8dp outer - 3dp padding = 5dp inner
    val outerShape = RoundedCornerShape(8.dp)
    Row(
        modifier = modifier
            .clip(outerShape)
            .background(containerColor)
            .border(1.dp, colors.border.copy(alpha = 0.55f), outerShape)
            .padding(3.dp)
            .drawBehind {
                val slotWidth = size.width / options.size.coerceAtLeast(1)
                val stretch = if (reducedMotion) {
                    0f
                } else {
                    (abs(pillPos.velocity) * 0.010f).coerceIn(0f, 0.14f)
                }
                val centerX = (pillPos.value + 0.5f) * slotWidth
                val pillWidth = (slotWidth * (1f + stretch)).coerceAtMost(size.width)
                val left = (centerX - pillWidth / 2f).coerceIn(0f, (size.width - pillWidth).coerceAtLeast(0f))
                val corner = CornerRadius(5.dp.toPx(), 5.dp.toPx())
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
                    .clip(RoundedCornerShape(5.dp))
                    .bounceClickable(pressedScale = 0.95f, haptic = true) { onSelect(idx) }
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
    pillCornerDp: Dp = 8.dp,
    pillAlpha: Float = 1f,
    barWidthDp: Dp = 3.dp,
    useFocusSpring: Boolean = false,
): Modifier = composed {
    if (itemCount <= 0) return@composed this
    val colors = LocalSarauColors.current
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
            color = colors.surfaceActive.copy(alpha = 0.92f * pillAlpha),
            topLeft = Offset(0f, top),
            size = Size(size.width, slotHeight),
            cornerRadius = corner,
        )
        val sq = 5.dp.toPx()
        drawRect(
            color = accentColor.copy(alpha = pillAlpha),
            topLeft = Offset(size.width - sq - 10.dp.toPx(), top + (slotHeight - sq) / 2f),
            size = Size(sq, sq),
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
