package com.atharok.btremote.ui.views.mouse

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp
import com.atharok.btremote.common.utils.Ref
import com.atharok.btremote.common.utils.TAP_DRIFT_MAX_PX
import com.atharok.btremote.common.utils.TAP_DURATION_MAX
import com.atharok.btremote.domain.entities.remoteInput.GestureMappings
import com.atharok.btremote.domain.entities.remoteInput.GestureScheme
import com.atharok.btremote.domain.entities.remoteInput.MouseAction
import com.atharok.btremote.domain.entities.remoteInput.TouchpadGesture
import com.atharok.btremote.ui.components.DefaultElevatedCard
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Distance (px) a multi-finger gesture must travel before the direction is
// locked and the gesture fires.
private const val GESTURE_TRIGGER_DISTANCE_PX = 72f

// Zoom: accumulated pinch distance change per wheel step.
private const val ZOOM_STEP_PX = 48f

// How long a three-finger swipe-up must be held to become the "recents" gesture.
private const val THREE_FINGER_HOLD_DELAY_MS = 350L

// Accumulated two-finger scroll distance (px) per wheel step.
private const val TWO_FINGER_SCROLL_STEP_PX = 20f

// Two-finger swipe inward from the left/right edge of the touchpad -> Back
// (official Xiaomi Pad 8 / 8 Pro focus keyboard gesture).
private const val EDGE_ZONE_FRACTION = 0.09f
private const val EDGE_ZONE_MIN_DP = 32f
private const val EDGE_ZONE_MAX_DP = 64f
private const val EDGE_BACK_TRIGGER_DP = 40f

@Composable
fun MousePad(
    mouseSpeed: Float,
    scrollSpeed: Float,
    gestureScheme: GestureScheme,
    sendMouseAction: (input: MouseAction) -> Unit,
    sendMousePosition: (Float, Float) -> Unit,
    sendMouseScroll: (Float) -> Unit,
    sendMouseHorizontalScroll: (Float) -> Unit,
    sendGestureReport: (reportId: Int, press: ByteArray, release: ByteArray) -> Unit,
    shape: Shape,
    modifier: Modifier = Modifier
) {
    val tapStartTimestamp = remember { Ref(0L) }
    val tapFingerCount = remember { Ref(0) }
    val tapAccumulatedDrift = remember { Ref(0f) }
    val scrollAccumulator = remember { Ref(0f) }
    val horizontalScrollAccumulator = remember { Ref(0f) }
    val zoomAccumulator = remember { Ref(0f) }
    val gestureState = remember { Ref(TouchpadGestureState()) }
    val twoFingerEdgeState = remember { Ref(TwoFingerEdgeBackState()) }
    val holdScope = rememberCoroutineScope()

    DefaultElevatedCard(
        modifier = modifier,
        shape = shape
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(gestureScheme) {
                    val touchpadWidthPx = size.width.toFloat()
                    val edgeZonePx = (touchpadWidthPx * EDGE_ZONE_FRACTION)
                        .coerceIn(EDGE_ZONE_MIN_DP.dp.toPx(), EDGE_ZONE_MAX_DP.dp.toPx())
                    val edgeBackTriggerPx = EDGE_BACK_TRIGGER_DP.dp.toPx()

                    var pendingUpHoldJob: Job? = null
                    var pendingUpActive = false

                    fun fire(gesture: TouchpadGesture) {
                        fireGesture(gesture, gestureScheme, sendGestureReport)
                    }

                    fun handleMultiFingerGesture(gesture: TouchpadGesture) {
                        if (gesture == TouchpadGesture.THREE_FINGER_SWIPE_UP) {
                            // Do not fire immediately: lifting the fingers before the
                            // hold timeout runs the short swipe action (Home / show
                            // desktop); keeping them down runs the hold action
                            // (Recents / task view).
                            pendingUpActive = true
                            pendingUpHoldJob?.cancel()
                            pendingUpHoldJob = holdScope.launch {
                                delay(THREE_FINGER_HOLD_DELAY_MS)
                                if (pendingUpActive) {
                                    pendingUpActive = false
                                    fire(TouchpadGesture.THREE_FINGER_SWIPE_UP_HOLD)
                                }
                            }
                        } else {
                            fire(gesture)
                        }
                    }

                    try {
                        awaitEachGesture {
                            awaitFirstDown()
                            while (true) {
                                val event = awaitPointerEvent()
                                val inputChanges = event.changes

                                doMove(
                                    mouseSpeed = mouseSpeed,
                                    inputChanges = inputChanges,
                                    sendMousePosition = sendMousePosition
                                )

                                doTap(
                                    inputChanges = inputChanges,
                                    tapStartTimestamp = tapStartTimestamp.value,
                                    onTapStartTimestampChange = { tapStartTimestamp.value = it },
                                    tapFingerCount = tapFingerCount.value,
                                    onTapFingerCountChange = { tapFingerCount.value = it },
                                    tapAccumulatedDrift = tapAccumulatedDrift.value,
                                    onTapAccumulatedDriftChange = { tapAccumulatedDrift.value = it },
                                    sendMouseAction = sendMouseAction,
                                    onGesture = { gesture -> fire(gesture) }
                                )

                                val isEdgeBackGesture = doTwoFingerEdgeBack(
                                    inputChanges = inputChanges,
                                    state = twoFingerEdgeState.value,
                                    touchpadWidthPx = touchpadWidthPx,
                                    edgeZonePx = edgeZonePx,
                                    triggerPx = edgeBackTriggerPx,
                                    onBack = { fire(TouchpadGesture.TWO_FINGER_EDGE_BACK) }
                                )

                                if (isEdgeBackGesture) {
                                    // Suppress scrolling/zooming while an edge-back swipe is tracked.
                                    scrollAccumulator.value = 0f
                                    horizontalScrollAccumulator.value = 0f
                                    zoomAccumulator.value = 0f
                                } else {
                                    doWheel(
                                        inputChanges = inputChanges,
                                        scrollSpeed = scrollSpeed,
                                        scrollAccumulator = scrollAccumulator,
                                        horizontalScrollAccumulator = horizontalScrollAccumulator,
                                        sendMouseScroll = sendMouseScroll,
                                        sendMouseHorizontalScroll = sendMouseHorizontalScroll
                                    )

                                    doZoom(
                                        inputChanges = inputChanges,
                                        zoomAccumulator = zoomAccumulator,
                                        scrollSpeed = scrollSpeed,
                                        sendMouseScroll = sendMouseScroll
                                    )
                                }

                                doMultiFingerGesture(
                                    inputChanges = inputChanges,
                                    gestureState = gestureState.value,
                                    onGesture = { gesture -> handleMultiFingerGesture(gesture) }
                                )

                                // All fingers lifted while a three-finger swipe-up is
                                // still pending: fire the short swipe-up action.
                                if (pendingUpActive && inputChanges.none { it.pressed }) {
                                    pendingUpActive = false
                                    pendingUpHoldJob?.cancel()
                                    fire(TouchpadGesture.THREE_FINGER_SWIPE_UP)
                                }

                                inputChanges.forEach { it.consume() }
                            }
                        }
                    } finally {
                        pendingUpHoldJob?.cancel()
                    }
                }
        )
    }
}

// ---- Actions ----

private fun doMove(
    mouseSpeed: Float,
    inputChanges: List<PointerInputChange>,
    sendMousePosition: (Float, Float) -> Unit
) {
    if(inputChanges.size != 1) return
    val delta: Offset = inputChanges.first().positionChange()
    sendMousePosition(delta.x * mouseSpeed, delta.y * mouseSpeed)
}

private fun doTap(
    inputChanges: List<PointerInputChange>,
    tapStartTimestamp: Long,
    onTapStartTimestampChange: (Long) -> Unit,
    tapFingerCount: Int,
    onTapFingerCountChange: (Int) -> Unit,
    tapAccumulatedDrift: Float,
    onTapAccumulatedDriftChange: (Float) -> Unit,
    sendMouseAction: (input: MouseAction) -> Unit,
    onGesture: (TouchpadGesture) -> Unit
) {
    // Store the maximum number of fingers that simultaneously touched the pad, used to determine
    // the tap action (1 finger = left click, 2 fingers = right click, 3/4 = scheme gesture).
    if (inputChanges.size > tapFingerCount) {
        onTapFingerCountChange(inputChanges.size)
    }

    // If a first finger touches the pad, store the timestamp of the initial contact.
    val isFingerDown = inputChanges.any { it.changedToDown() }
    if (isFingerDown && tapStartTimestamp == 0L) {
        onTapStartTimestampChange(System.currentTimeMillis())
        return
    }

    // Track how much the fingers have moved on the pad. If they moved too much, the gesture will
    // not be considered a tap.
    onTapAccumulatedDriftChange(
        tapAccumulatedDrift + inputChanges.maxOf { it.positionChange().getDistance() }
    )

    // If all fingers are lifted, check if the gesture qualifies as a tap
    val isAllFingersUp = inputChanges.none { it.pressed }
    if (isAllFingersUp) {
        val tapDuration = System.currentTimeMillis() - tapStartTimestamp

        if (tapDuration < TAP_DURATION_MAX && tapAccumulatedDrift < TAP_DRIFT_MAX_PX) {
            when (tapFingerCount) {
                1 -> sendMouseAction(MouseAction.MOUSE_CLICK_LEFT)
                2 -> sendMouseAction(MouseAction.MOUSE_CLICK_RIGHT)
                3 -> onGesture(TouchpadGesture.THREE_FINGER_TAP)
                4 -> onGesture(TouchpadGesture.FOUR_FINGER_TAP)
            }
            if (tapFingerCount <= 2) sendMouseAction(MouseAction.NONE)
        }

        // Reset state
        onTapStartTimestampChange(0L)
        onTapFingerCountChange(0)
        onTapAccumulatedDriftChange(0f)
    }
}

/**
 * Two-finger swipe starting near the left/right edge of the touchpad and
 * moving inward -> Back (Xiaomi Pad 8 / 8 Pro focus keyboard official gesture).
 *
 * Returns true while the current two-finger touch is being handled as an
 * edge-back gesture, so scrolling/zooming must be suppressed for it.
 */
internal class TwoFingerEdgeBackState {
    var tracking: Boolean = false
    var edgeMode: Boolean = false
    var edgeLeft: Boolean = false
    var fired: Boolean = false
    var startCentroid: Offset = Offset.Zero
}

private fun doTwoFingerEdgeBack(
    inputChanges: List<PointerInputChange>,
    state: TwoFingerEdgeBackState,
    touchpadWidthPx: Float,
    edgeZonePx: Float,
    triggerPx: Float,
    onBack: () -> Unit
): Boolean {
    val pressed = inputChanges.filter { it.pressed }
    if (pressed.size != 2) {
        state.tracking = false
        state.edgeMode = false
        state.fired = false
        return false
    }

    val centroid = pressed.map { it.position }.centroid()

    if (!state.tracking) {
        state.tracking = true
        state.fired = false
        state.startCentroid = centroid
        val nearLeft = pressed.any { it.position.x <= edgeZonePx }
        val nearRight = pressed.any { it.position.x >= touchpadWidthPx - edgeZonePx }
        state.edgeMode = nearLeft || nearRight
        state.edgeLeft = nearLeft && !nearRight
    }

    if (!state.edgeMode) return false
    if (state.fired) return true

    val dx = centroid.x - state.startCentroid.x
    val dy = centroid.y - state.startCentroid.y

    // A clearly vertical movement near the edge is a scroll, not an edge-back swipe.
    if (kotlin.math.abs(dy) > kotlin.math.abs(dx) * 1.5f && kotlin.math.abs(dy) > 24f) {
        state.edgeMode = false
        return false
    }

    val inward = if (state.edgeLeft) dx else -dx
    if (inward >= triggerPx) {
        state.fired = true
        onBack()
    }
    return true
}

private fun doWheel(
    inputChanges: List<PointerInputChange>,
    scrollSpeed: Float,
    scrollAccumulator: Ref<Float>,
    horizontalScrollAccumulator: Ref<Float>,
    sendMouseScroll: (Float) -> Unit,
    sendMouseHorizontalScroll: (Float) -> Unit
) {
    if (inputChanges.size != 2) {
        scrollAccumulator.value = 0f
        horizontalScrollAccumulator.value = 0f
        return
    }

    // Average the deltas across both fingers for consistency
    val avgDeltaX = inputChanges
        .map { it.positionChange().x }
        .average()
        .toFloat()
    val avgDeltaY = inputChanges
        .map { it.positionChange().y }
        .average()
        .toFloat()

    if (avgDeltaX == 0f && avgDeltaY == 0f) return

    if (kotlin.math.abs(avgDeltaX) > kotlin.math.abs(avgDeltaY)) {
        // Two-finger horizontal swipe -> horizontal scroll / page turn.
        // Natural direction: swipe left -> scroll right (positive pan).
        scrollAccumulator.value = 0f
        horizontalScrollAccumulator.value += avgDeltaX

        val steps = (horizontalScrollAccumulator.value / TWO_FINGER_SCROLL_STEP_PX).toInt()
        if (steps != 0) {
            sendMouseHorizontalScroll(-steps * scrollSpeed)
            sendMouseHorizontalScroll(0f)
            horizontalScrollAccumulator.value -= steps * TWO_FINGER_SCROLL_STEP_PX
        }
    } else {
        // Two-finger vertical swipe -> vertical wheel scroll.
        horizontalScrollAccumulator.value = 0f
        scrollAccumulator.value += avgDeltaY

        val steps = (scrollAccumulator.value / TWO_FINGER_SCROLL_STEP_PX).toInt()
        if (steps != 0) {
            sendMouseScroll(steps * scrollSpeed)
            sendMouseScroll(0f)
            scrollAccumulator.value -= steps * TWO_FINGER_SCROLL_STEP_PX
        }
    }
}

/**
 * Two-finger pinch -> wheel zoom. The inter-finger distance drives the wheel
 * so pinch-out zooms in and pinch-in zooms out, like a precision touchpad.
 *
 * To avoid fighting with two-finger scrolling, zoom only engages once the
 * accumulated pinch distance clearly exceeds what a scroll produces.
 */
private fun doZoom(
    inputChanges: List<PointerInputChange>,
    zoomAccumulator: Ref<Float>,
    scrollSpeed: Float,
    sendMouseScroll: (Float) -> Unit
) {
    if (inputChanges.size != 2) {
        zoomAccumulator.value = 0f
        return
    }
    if (inputChanges.any { !it.pressed }) return

    val a = inputChanges[0]
    val b = inputChanges[1]
    val distanceNow = (a.position - b.position).getDistance()
    val distanceBefore = ((a.position - a.positionChange()) -
            (b.position - b.positionChange())).getDistance()
    zoomAccumulator.value += distanceNow - distanceBefore

    if (kotlin.math.abs(zoomAccumulator.value) >= ZOOM_STEP_PX) {
        val steps = (zoomAccumulator.value / ZOOM_STEP_PX).toInt()
        zoomAccumulator.value -= steps * ZOOM_STEP_PX
        // Pinch out (positive) = zoom in = wheel up
        sendMouseScroll(steps * scrollSpeed)
        sendMouseScroll(0f)
    }
}

/**
 * Directional three/four-finger swipes. The direction locks once the finger
 * centroid travels the trigger distance; the gesture fires once and stays
 * dormant until all fingers are lifted.
 */
internal class TouchpadGestureState {
    var activeFingers: Int = 0
    var fired: Boolean = false
    var lastCentroid: Offset = Offset.Zero
}

private fun doMultiFingerGesture(
    inputChanges: List<PointerInputChange>,
    gestureState: TouchpadGestureState,
    onGesture: (TouchpadGesture) -> Unit
) {
    val fingers = inputChanges.size

    if (fingers < 3) {
        gestureState.activeFingers = 0
        gestureState.fired = false
        return
    }
    if (fingers > 4) return

    if (fingers != gestureState.activeFingers) {
        gestureState.activeFingers = fingers
        gestureState.fired = false
        gestureState.lastCentroid = inputChanges.map { it.position }.centroid()
        return
    }

    if (gestureState.fired) return

    // Only consider pointers that are still down for the centroid.
    val pressedChanges = inputChanges.filter { it.pressed }
    if (pressedChanges.size < 3) return

    val centroid = pressedChanges.map { it.position }.centroid()
    val delta = centroid - gestureState.lastCentroid

    if (delta.getDistance() >= GESTURE_TRIGGER_DISTANCE_PX) {
        gestureState.fired = true
        android.util.Log.d("KeyMouse", "swipe detected: fingers=$fingers dx=${delta.x} dy=${delta.y}")
        val isHorizontal = kotlin.math.abs(delta.x) >= kotlin.math.abs(delta.y)
        val gesture = when {
            fingers == 3 && isHorizontal ->
                if (delta.x > 0) TouchpadGesture.THREE_FINGER_SWIPE_RIGHT else TouchpadGesture.THREE_FINGER_SWIPE_LEFT
            fingers == 3 ->
                if (delta.y > 0) TouchpadGesture.THREE_FINGER_SWIPE_DOWN else TouchpadGesture.THREE_FINGER_SWIPE_UP
            isHorizontal ->
                if (delta.x > 0) TouchpadGesture.FOUR_FINGER_SWIPE_RIGHT else TouchpadGesture.FOUR_FINGER_SWIPE_LEFT
            else ->
                if (delta.y > 0) TouchpadGesture.FOUR_FINGER_SWIPE_DOWN else TouchpadGesture.FOUR_FINGER_SWIPE_UP
        }
        onGesture(gesture)
    }
}

private fun List<Offset>.centroid(): Offset {
    if (isEmpty()) return Offset.Zero
    var sumX = 0f
    var sumY = 0f
    forEach { sumX += it.x; sumY += it.y }
    return Offset(sumX / size, sumY / size)
}

/**
 * Sends a gesture's keyboard sequence: press, short hold (so the OS
 * registers the chord, e.g. Alt+Tab), then release. The hold runs on the
 * pointer input coroutine via the caller-supplied reporter.
 */
private fun fireGesture(
    gesture: TouchpadGesture,
    gestureScheme: GestureScheme,
    sendGestureReport: (reportId: Int, press: ByteArray, release: ByteArray) -> Unit
) {
    val report = GestureMappings.reportFor(gesture, gestureScheme)
    android.util.Log.d("KeyMouse", "gesture=$gesture scheme=$gestureScheme report=${report != null}")
    if (report == null) return
    sendGestureReport(report.reportId, report.press, report.release)
}
