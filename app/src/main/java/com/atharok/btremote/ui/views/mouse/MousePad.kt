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

// Distance (px) two fingers must slide horizontally before the arrow key fires.
private const val TWO_FINGER_SWIPE_TRIGGER_PX = 72f

@Composable
fun MousePad(
    mouseSpeed: Float,
    scrollSpeed: Float,
    gestureScheme: GestureScheme,
    sendMouseAction: (input: MouseAction) -> Unit,
    sendMousePosition: (Float, Float) -> Unit,
    sendMouseScroll: (Float) -> Unit,
    sendGestureReport: (reportId: Int, press: ByteArray, release: ByteArray) -> Unit,
    shape: Shape,
    modifier: Modifier = Modifier
) {
    val tapStartTimestamp = remember { Ref(0L) }
    val tapFingerCount = remember { Ref(0) }
    val tapAccumulatedDrift = remember { Ref(0f) }
    val scrollAccumulator = remember { Ref(0f) }
    val zoomAccumulator = remember { Ref(0f) }
    val gestureState = remember { Ref(TouchpadGestureState()) }
    val twoFingerSwipeState = remember { Ref(TwoFingerSwipeState()) }
    val holdScope = rememberCoroutineScope()

    DefaultElevatedCard(
        modifier = modifier,
        shape = shape
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(gestureScheme) {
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

                                doWheel(
                                    inputChanges = inputChanges,
                                    scrollSpeed = scrollSpeed,
                                    scrollAccumulator = scrollAccumulator,
                                    twoFingerSwipeState = twoFingerSwipeState.value,
                                    sendMouseScroll = sendMouseScroll,
                                    onHorizontalSwipe = { gesture -> fire(gesture) }
                                )

                                doZoom(
                                    inputChanges = inputChanges,
                                    zoomAccumulator = zoomAccumulator,
                                    scrollSpeed = scrollSpeed,
                                    sendMouseScroll = sendMouseScroll
                                )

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

private fun doWheel(
    inputChanges: List<PointerInputChange>,
    scrollSpeed: Float,
    scrollAccumulator: Ref<Float>,
    twoFingerSwipeState: TwoFingerSwipeState,
    sendMouseScroll: (Float) -> Unit,
    onHorizontalSwipe: (TouchpadGesture) -> Unit
) {
    val pressed = inputChanges.filter { it.pressed }
    if (pressed.size != 2) {
        scrollAccumulator.value = 0f
        twoFingerSwipeState.tracking = false
        twoFingerSwipeState.fired = false
        return
    }

    val centroid = pressed.map { it.position }.centroid()

    if (!twoFingerSwipeState.tracking) {
        twoFingerSwipeState.tracking = true
        twoFingerSwipeState.fired = false
        twoFingerSwipeState.startCentroid = centroid
    }

    if (twoFingerSwipeState.fired) return

    val dx = centroid.x - twoFingerSwipeState.startCentroid.x
    val dy = centroid.y - twoFingerSwipeState.startCentroid.y

    // Two-finger horizontal swipe -> Left/Right arrow keys (once per swipe).
    if (kotlin.math.abs(dx) >= TWO_FINGER_SWIPE_TRIGGER_PX &&
        kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.2f
    ) {
        twoFingerSwipeState.fired = true
        scrollAccumulator.value = 0f
        if (dx < 0) {
            onHorizontalSwipe(TouchpadGesture.TWO_FINGER_SWIPE_LEFT)
        } else {
            onHorizontalSwipe(TouchpadGesture.TWO_FINGER_SWIPE_RIGHT)
        }
        return
    }

    // Ignore vertical wheel while the movement is horizontal (prevents jitter
    // during a horizontal swipe).
    if (kotlin.math.abs(dy) <= kotlin.math.abs(dx)) return

    val avgDeltaY = inputChanges
        .map { it.positionChange().y }
        .average()
        .toFloat()

    if (avgDeltaY == 0f) return

    scrollAccumulator.value += avgDeltaY

    val steps = (scrollAccumulator.value / TWO_FINGER_SCROLL_STEP_PX).toInt()
    if (steps != 0) {
        sendMouseScroll(steps * scrollSpeed)
        sendMouseScroll(0f)
        scrollAccumulator.value -= steps * TWO_FINGER_SCROLL_STEP_PX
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

internal class TwoFingerSwipeState {
    var tracking: Boolean = false
    var fired: Boolean = false
    var startCentroid: Offset = Offset.Zero
}

private fun doMultiFingerGesture(
    inputChanges: List<PointerInputChange>,
    gestureState: TouchpadGestureState,
    onGesture: (TouchpadGesture) -> Unit
) {
    val pressedChanges = inputChanges.filter { it.pressed }
    val fingers = pressedChanges.size

    if (fingers < 3) {
        gestureState.activeFingers = 0
        gestureState.fired = false
        return
    }
    if (fingers > 4) return

    if (fingers != gestureState.activeFingers) {
        gestureState.activeFingers = fingers
        gestureState.fired = false
        gestureState.lastCentroid = pressedChanges.map { it.position }.centroid()
        return
    }

    if (gestureState.fired) return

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
