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
import androidx.compose.ui.platform.LocalDensity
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
import kotlin.math.hypot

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

// Double-tap-and-drag: a second single-finger down within this window after a
// tap starts the drag; finger movement is then sent as "left button held".
private const val DOUBLE_TAP_DRAG_WINDOW_MS = 350L
private const val DOUBLE_TAP_DRAG_SLOP_DP = 8f
private const val DOUBLE_TAP_DRAG_RELEASE_SETTLE_MS = 30L

// Single-tap confirmation delay (Precision Touchpad style): a single-finger tap
// is not sent immediately; it waits this long for a possible second tap that
// turns the gesture into a drag.
private const val SINGLE_TAP_CONFIRM_DELAY_MS = 250L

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
    val doubleTapState = remember { Ref(DoubleTapDragState()) }
    val holdScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dragSlopPx = with(density) { DOUBLE_TAP_DRAG_SLOP_DP.dp.toPx() }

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
                    val drag = doubleTapState.value
                    var pendingSingleTapJob: Job? = null

                    fun fire(gesture: TouchpadGesture) {
                        fireGesture(gesture, gestureScheme, sendGestureReport)
                    }

                    fun cancelPendingSingleTap() {
                        pendingSingleTapJob?.cancel()
                        pendingSingleTapJob = null
                    }

                    fun schedulePendingSingleTap() {
                        cancelPendingSingleTap()
                        pendingSingleTapJob = holdScope.launch {
                            delay(SINGLE_TAP_CONFIRM_DELAY_MS)
                            // Confirmed single tap: no second press arrived in time.
                            drag.lastTapUpTimestamp = 0L
                            drag.lastTapWasSingle = false
                            sendMouseAction(MouseAction.MOUSE_CLICK_LEFT)
                            sendMouseAction(MouseAction.NONE)
                        }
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

                    fun finishDrag() {
                        if (drag.active) {
                            drag.active = false
                            sendMouseAction(MouseAction.NONE)
                        }
                        drag.buttonDown = false
                        drag.restJitter = 0f
                    }

                    try {
                        awaitEachGesture {
                            awaitFirstDown()
                            while (true) {
                                val event = awaitPointerEvent()
                                val inputChanges = event.changes
                                val pressedCount = inputChanges.count { it.pressed }

                                // A second finger means this is not a single-finger drag.
                                if (drag.active && pressedCount != 1) {
                                    finishDrag()
                                }

                                val isDragging = drag.active && pressedCount == 1
                                if (isDragging) {
                                    handleDragMove(
                                        inputChanges = inputChanges,
                                        drag = drag,
                                        mouseSpeed = mouseSpeed,
                                        slopPx = dragSlopPx,
                                        sendMouseAction = sendMouseAction,
                                        sendMousePosition = sendMousePosition
                                    )
                                } else {
                                    doMove(
                                        mouseSpeed = mouseSpeed,
                                        inputChanges = inputChanges,
                                        sendMousePosition = sendMousePosition
                                    )

                                    val consumedSingleTap = doTap(
                                        inputChanges = inputChanges,
                                        tapStartTimestamp = tapStartTimestamp.value,
                                        onTapStartTimestampChange = { tapStartTimestamp.value = it },
                                        tapFingerCount = tapFingerCount.value,
                                        onTapFingerCountChange = { tapFingerCount.value = it },
                                        tapAccumulatedDrift = tapAccumulatedDrift.value,
                                        onTapAccumulatedDriftChange = { tapAccumulatedDrift.value = it },
                                        sendMouseAction = { action ->
                                            // Single-finger left click is deferred; other
                                            // actions (right click, NONE) stay immediate.
                                            if (action != MouseAction.MOUSE_CLICK_LEFT) {
                                                sendMouseAction(action)
                                            }
                                        },
                                        onGesture = { gesture -> fire(gesture) }
                                    )

                                    if (consumedSingleTap && pressedCount == 0 && inputChanges.isNotEmpty()) {
                                        // Arm double-tap drag and defer the single click until
                                        // the confirm window elapses.
                                        drag.lastTapWasSingle = true
                                        drag.lastTapUpTimestamp = System.currentTimeMillis()
                                        schedulePendingSingleTap()
                                    }

                                    if (!drag.active) {
                                        val started = doDoubleTapDragStart(
                                            inputChanges = inputChanges,
                                            drag = drag,
                                            consumeTap = {
                                                tapStartTimestamp.value = 0L
                                                tapFingerCount.value = 0
                                                tapAccumulatedDrift.value = 0f
                                            }
                                        )
                                        if (started) {
                                            // Second press arrived in time: the pending
                                            // single click must not be sent.
                                            cancelPendingSingleTap()
                                        }
                                    }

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
                                }

                                // Drag mode: lift -> release left button and leave drag mode.
                                if (drag.active && pressedCount == 0) {
                                    finishDrag()
                                }

                                inputChanges.forEach { it.consume() }
                            }
                        }
                    } finally {
                        pendingUpHoldJob?.cancel()
                        cancelPendingSingleTap()
                        finishDrag()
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

/**
 * Double-tap-and-drag state. The first tap ends normally (left click as usual);
 * if a single finger touches down again within [DOUBLE_TAP_DRAG_WINDOW_MS] of
 * that tap, the second press becomes a held left button, so moving the finger
 * drags on the controlled device.
 */
internal class DoubleTapDragState {
    var lastTapUpTimestamp: Long = 0L
    var lastTapWasSingle: Boolean = false

    var active: Boolean = false
    var buttonDown: Boolean = false
    var restJitter: Float = 0f
    var pressedAt: Long = 0L
}

private fun doDoubleTapDragStart(
    inputChanges: List<PointerInputChange>,
    drag: DoubleTapDragState,
    consumeTap: () -> Unit
): Boolean {
    if (drag.active) return false
    if (drag.lastTapUpTimestamp == 0L || !drag.lastTapWasSingle) return false

    // Only a fresh single-finger down starts the drag.
    val down = inputChanges.singleOrNull { it.changedToDown() } ?: return false
    if (inputChanges.count { it.pressed } != 1) return false

    val now = System.currentTimeMillis()
    if (now - drag.lastTapUpTimestamp > DOUBLE_TAP_DRAG_WINDOW_MS) return false

    drag.lastTapUpTimestamp = 0L
    drag.lastTapWasSingle = false
    drag.active = true
    drag.buttonDown = false
    drag.restJitter = 0f
    drag.pressedAt = now
    consumeTap()
    android.util.Log.d("KeyMouse", "double-tap drag start at ${down.position}")
    return true
}

private fun handleDragMove(
    inputChanges: List<PointerInputChange>,
    drag: DoubleTapDragState,
    mouseSpeed: Float,
    slopPx: Float,
    sendMouseAction: (MouseAction) -> Unit,
    sendMousePosition: (Float, Float) -> Unit
) {
    val change = inputChanges.singleOrNull { it.pressed } ?: return
    val delta = change.positionChange()

    if (!drag.buttonDown) {
        // Require a small move before pressing the left button so accidental
        // double taps do not turn into drags.
        drag.restJitter += hypot(delta.x.toDouble(), delta.y.toDouble()).toFloat()
        if (drag.restJitter < slopPx) return
        drag.buttonDown = true
        android.util.Log.d("KeyMouse", "drag: left button down")
        sendMouseAction(MouseAction.MOUSE_CLICK_LEFT)
    }

    if (delta.x != 0f || delta.y != 0f) {
        sendMousePosition(delta.x * mouseSpeed, delta.y * mouseSpeed)
    }
}

/**
 * Handles tap detection. Returns true when a complete single-finger tap was
 * recognised (the caller is responsible for sending the deferred left click).
 * Right click (two-finger tap) is still emitted immediately.
 */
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
): Boolean {
    // Store the maximum number of fingers that simultaneously touched the pad, used to determine
    // the tap action (1 finger = left click, 2 fingers = right click, 3/4 = scheme gesture).
    if (inputChanges.size > tapFingerCount) {
        onTapFingerCountChange(inputChanges.size)
    }

    // If a first finger touches the pad, store the timestamp of the initial contact.
    val isFingerDown = inputChanges.any { it.changedToDown() }
    if (isFingerDown && tapStartTimestamp == 0L) {
        onTapStartTimestampChange(System.currentTimeMillis())
        return false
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

        var singleTap = false
        if (tapDuration < TAP_DURATION_MAX && tapAccumulatedDrift < TAP_DRIFT_MAX_PX) {
            when (tapFingerCount) {
                1 -> singleTap = true
                2 -> {
                    sendMouseAction(MouseAction.MOUSE_CLICK_RIGHT)
                    sendMouseAction(MouseAction.NONE)
                }
                3 -> onGesture(TouchpadGesture.THREE_FINGER_TAP)
                4 -> onGesture(TouchpadGesture.FOUR_FINGER_TAP)
            }
        }

        // Reset state
        onTapStartTimestampChange(0L)
        onTapFingerCountChange(0)
        onTapAccumulatedDriftChange(0f)
        return singleTap
    }
    return false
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
