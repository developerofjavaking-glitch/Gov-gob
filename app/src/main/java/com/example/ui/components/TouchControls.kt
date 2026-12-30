package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ExplorerCyan
import com.example.ui.theme.SpaceGroteskFamily
import kotlin.math.sqrt

/**
 * Multi-touch safe Virtual Joystick ported from VirtualJoystick.cs.
 * Tracks strictly the pointer ID that began inside the joystick pad.
 */
@Composable
fun VirtualJoystick(
    onDirectionChanged: (Float, Float) -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 128.dp,
    deadZone: Float = 0.08f
) {
    val density = LocalDensity.current
    val radiusPx = with(density) { (size * 0.5f).toPx() }
    val handleRangePx = radiusPx * 0.64f

    val currentOnDirectionChanged by rememberUpdatedState(onDirectionChanged)
    var handleOffset by remember { mutableStateOf(Offset.Zero) }
    var isActive by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .size(size)
            .testTag("virtual_joystick")
            .pointerInput(Unit) {
                try {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val pointerId: PointerId = down.id
                        isActive = true

                        fun update(pos: Offset) {
                            val center = Offset(radiusPx, radiusPx)
                            val delta = pos - center
                            val dist = sqrt(delta.x * delta.x + delta.y * delta.y)
                            val normX = if (dist > 0.001f) (delta.x / radiusPx).coerceIn(-1f, 1f) else 0f
                            val normY = if (dist > 0.001f) (delta.y / radiusPx).coerceIn(-1f, 1f) else 0f
                            val mag = sqrt(normX * normX + normY * normY)
                            val clampedX = if (mag > 1f) normX / mag else normX
                            val clampedY = if (mag > 1f) normY / mag else normY

                            handleOffset = Offset(clampedX * handleRangePx, clampedY * handleRangePx)
                            if (mag < deadZone) {
                                currentOnDirectionChanged(0f, 0f)
                            } else {
                                // Invert Y so dragging UP on screen moves forward (+Y)
                                currentOnDirectionChanged(clampedX, -clampedY)
                            }
                        }

                        try {
                            update(down.position)
                            down.consume()

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                                update(change.position)
                                change.consume()
                            }
                        } finally {
                            isActive = false
                            handleOffset = Offset.Zero
                            currentOnDirectionChanged(0f, 0f)
                        }
                    }
                } finally {
                    isActive = false
                    handleOffset = Offset.Zero
                    currentOnDirectionChanged(0f, 0f)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(this.size.width * 0.5f, this.size.height * 0.5f)
            val r = this.size.minDimension * 0.48f

            // Outer translucent disc
            drawCircle(
                color = Color(0x36FFFFFF),
                radius = r,
                center = c
            )
            drawCircle(
                color = if (isActive) ExplorerCyan.copy(alpha = 0.72f) else Color(0x55FFFFFF),
                radius = r,
                center = c,
                style = Stroke(width = 2.dp.toPx())
            )
            // Subtle cardinal ticks
            val tickLen = 7.dp.toPx()
            val tickColor = Color(0x66FFFFFF)
            drawLine(tickColor, Offset(c.x, c.y - r + 4.dp.toPx()), Offset(c.x, c.y - r + 4.dp.toPx() + tickLen), 1.5.dp.toPx())
            drawLine(tickColor, Offset(c.x, c.y + r - 4.dp.toPx()), Offset(c.x, c.y + r - 4.dp.toPx() - tickLen), 1.5.dp.toPx())
            drawLine(tickColor, Offset(c.x - r + 4.dp.toPx(), c.y), Offset(c.x - r + 4.dp.toPx() + tickLen, c.y), 1.5.dp.toPx())
            drawLine(tickColor, Offset(c.x + r - 4.dp.toPx(), c.y), Offset(c.x + r - 4.dp.toPx() - tickLen, c.y), 1.5.dp.toPx())

            // Inner thumb knob
            val knobPos = c + handleOffset
            val knobR = r * 0.40f
            drawCircle(
                color = if (isActive) ExplorerCyan.copy(alpha = 0.92f) else ExplorerCyan.copy(alpha = 0.72f),
                radius = knobR,
                center = knobPos
            )
            drawCircle(
                color = Color(0xCCFFFFFF),
                radius = knobR,
                center = knobPos,
                style = Stroke(width = 1.8.dp.toPx())
            )
        }
    }
}

/**
 * Multi-touch safe full-right-side look pad ported from MobileLookPad.cs.
 */
@Composable
fun TouchLookPad(
    onLookDelta: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentOnLookDelta by rememberUpdatedState(onLookDelta)
    Box(
        modifier = modifier
            .testTag("touch_look_pad")
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val pointerId = down.id
                    var lastPos = down.position

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        if (!change.pressed) break
                        if (!change.isConsumed) {
                            val delta = change.position - lastPos
                            lastPos = change.position
                            currentOnLookDelta(delta.x, delta.y)
                            change.consume()
                        } else {
                            lastPos = change.position
                        }
                    }
                }
            }
    )
}

/**
 * Multi-touch safe circular action button supporting instant press (onDown) & hold-release (onUp).
 */
@Composable
fun ActionCircleButton(
    label: String,
    size: Dp,
    bgColor: Color,
    activeColor: Color,
    isActive: Boolean,
    contentDesc: String,
    testTagName: String,
    onDown: () -> Unit,
    onUp: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val currentOnDown by rememberUpdatedState(onDown)
    val currentOnUp by rememberUpdatedState(onUp)
    var isPressed by remember { mutableStateOf(false) }
    val fill = if (isPressed || isActive) activeColor else bgColor

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(fill)
            .border(
                width = if (isPressed || isActive) 2.2.dp else 1.5.dp,
                color = if (isPressed || isActive) Color.White else Color(0x88FFFFFF),
                shape = CircleShape
            )
            .testTag(testTagName)
            .semantics { contentDescription = contentDesc }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val pointerId = down.id
                    isPressed = true
                    currentOnDown()
                    try {
                        down.consume()
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                        }
                    } finally {
                        isPressed = false
                        currentOnUp?.invoke()
                    }
                }
            }
    ) {
        Text(
            text = label,
            color = Color.White,
            fontFamily = SpaceGroteskFamily,
            fontWeight = FontWeight.Bold,
            fontSize = if (size >= 68.dp) 13.sp else 11.sp,
            letterSpacing = 0.8.sp
        )
    }
}

/**
 * Multi-touch safe holdable rounded button for dedicated driving controls (steer, gas, brake).
 * Always resets pressed state on release, cancellation, or recomposition teardown.
 */
@Composable
fun DriveHoldButton(
    label: String,
    icon: ImageVector? = null,
    width: Dp,
    height: Dp,
    bgColor: Color,
    activeColor: Color,
    borderColor: Color = Color(0x99FFFFFF),
    contentDesc: String,
    testTagName: String,
    onPressChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentOnPressChanged by rememberUpdatedState(onPressChanged)
    var isPressed by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(18.dp)
    val fill = if (isPressed) activeColor else bgColor

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(width = width.coerceAtLeast(48.dp), height = height.coerceAtLeast(48.dp))
            .clip(shape)
            .background(fill)
            .border(
                width = if (isPressed) 2.5.dp else 1.5.dp,
                color = if (isPressed) Color.White else borderColor,
                shape = shape
            )
            .testTag(testTagName)
            .semantics { contentDescription = contentDesc }
            .pointerInput(Unit) {
                try {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val pointerId = down.id
                        isPressed = true
                        currentOnPressChanged(true)
                        try {
                            down.consume()
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                            }
                        } finally {
                            isPressed = false
                            currentOnPressChanged(false)
                        }
                    }
                } finally {
                    isPressed = false
                    currentOnPressChanged(false)
                }
            }
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(if (height >= 76.dp) 30.dp else 26.dp)
                )
            }
            Text(
                text = label,
                color = Color.White,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.Bold,
                fontSize = if (height >= 80.dp) 13.sp else 11.sp,
                letterSpacing = 0.9.sp
            )
        }
    }
}

