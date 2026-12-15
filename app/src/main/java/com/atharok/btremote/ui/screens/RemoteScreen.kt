package com.atharok.btremote.ui.screens

import android.bluetooth.BluetoothHidDevice
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.atharok.btremote.R
import com.atharok.btremote.common.extensions.setFullScreen
import com.atharok.btremote.common.utils.AppIcons
import com.atharok.btremote.common.utils.TOUCHPAD_WEIGHT_MAX
import com.atharok.btremote.common.utils.TOUCHPAD_WEIGHT_MIN
import com.atharok.btremote.common.utils.getKeyboardLayout
import com.atharok.btremote.domain.entities.DeviceHidConnectionState
import com.atharok.btremote.domain.entities.remoteInput.MouseAction
import com.atharok.btremote.domain.entities.remoteInput.keyboard.virtualKeyboard.VirtualKeyboardLayout
import com.atharok.btremote.domain.entities.settings.AppearanceSettings
import com.atharok.btremote.domain.entities.settings.RemoteSettings
import com.atharok.btremote.presentation.services.BluetoothHidService
import com.atharok.btremote.presentation.viewmodel.RemoteViewModel
import com.atharok.btremote.presentation.viewmodel.SettingsViewModel
import com.atharok.btremote.ui.components.BasicIconButton
import com.atharok.btremote.ui.components.LoadingDialog
import com.atharok.btremote.ui.theme.surfaceElevationHigh
import com.atharok.btremote.ui.theme.surfaceElevationMedium
import com.atharok.btremote.ui.views.RemoteScreenHelpModalBottomSheet
import com.atharok.btremote.ui.views.keyboard.AdvancedKeyboard
import com.atharok.btremote.ui.views.keyboard.VirtualKeyboardModalBottomSheet
import com.atharok.btremote.ui.views.mouse.MousePadLayout
import kotlinx.coroutines.delay
import org.koin.androidx.compose.koinViewModel
import kotlin.math.roundToInt

private const val CONTROL_BAR_AUTO_HIDE_MILLIS = 6000L

@Composable
fun RemoteScreen(
    bluetoothDeviceHidConnectionState: DeviceHidConnectionState,
    closeApp: () -> Unit,
    navigateToSettings: () -> Unit,
    modifier: Modifier = Modifier,
    remoteViewModel: RemoteViewModel = koinViewModel(),
    settingsViewModel: SettingsViewModel = koinViewModel(),
    context: Context = LocalContext.current
) {
    val remoteSettings by remoteViewModel
        .remoteSettingsFlow.collectAsStateWithLifecycle(RemoteSettings())

    val appearanceSettings by settingsViewModel
        .appearanceSettingsFlow.collectAsStateWithLifecycle(AppearanceSettings())

    // Keyboard
    var isKeyboardVisible: Boolean by rememberSaveable { mutableStateOf(true) }

    // Touchpad visibility (synced with persisted settings)
    var isTouchpadVisible: Boolean by remember { mutableStateOf(remoteSettings.touchpadEnabled) }
    LaunchedEffect(remoteSettings.touchpadEnabled) {
        isTouchpadVisible = remoteSettings.touchpadEnabled
    }

    // Text input (virtual keyboard)
    var isTextInputVisible: Boolean by rememberSaveable { mutableStateOf(false) }

    // Help
    var isHelpBottomSheetVisible: Boolean by remember { mutableStateOf(false) }

    // Full-screen remote mode: hide the status and navigation bars while this
    // screen is visible, and restore the app's own full-screen preference on exit.
    val restoreFullScreen by rememberUpdatedState(appearanceSettings.useFullScreen)
    DisposableEffect(Unit) {
        context.setFullScreen(true)
        onDispose {
            context.setFullScreen(restoreFullScreen)
        }
    }

    BackHandler(enabled = true, onBack = closeApp)

    // Hidden control bar: revealed from the top edge (tap/drag the small handle
    // or swipe down along the top edge), then auto-hides after a few seconds.
    var isControlBarVisible by remember { mutableStateOf(false) }
    var controlBarInteraction by remember { mutableIntStateOf(0) }

    LaunchedEffect(isControlBarVisible, controlBarInteraction) {
        if (isControlBarVisible) {
            delay(CONTROL_BAR_AUTO_HIDE_MILLIS)
            isControlBarVisible = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // Tap anywhere outside the control bar to dismiss it.
            .pointerInput(isControlBarVisible) {
                if (isControlBarVisible) {
                    detectTapGestures {
                        isControlBarVisible = false
                    }
                }
            }
    ) {
        KeyMouseLayout(
            touchpadWeight = remoteSettings.touchpadWeight,
            onTouchpadWeightChangeFinished = {
                remoteViewModel.saveTouchpadWeight(it)
            },
            isKeyboardVisible = isKeyboardVisible,
            isTouchpadVisible = isTouchpadVisible,
            remoteSettings = remoteSettings,
            sendKeyboardKeyReport = remoteViewModel.sendKeyboardReport,
            sendMouseKeyReport = remoteViewModel.sendMouseReport,
            sendGestureReport = remoteViewModel.sendGestureReport,
            onTestTouchSwipe = remoteViewModel.sendTestTouchSwipe,
            modifier = Modifier.fillMaxSize()
        )

        // Invisible strip along the top edge: swipe down to reveal the control bar.
        TopEdgeDragRevealArea(
            onReveal = {
                isControlBarVisible = !isControlBarVisible
                controlBarInteraction++
            },
            modifier = Modifier.align(Alignment.TopCenter)
        )

        // Small drag handle at the top center: tap or drag down to toggle controls.
        ControlBarHandle(
            onReveal = {
                isControlBarVisible = !isControlBarVisible
                controlBarInteraction++
            },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 2.dp)
        )

        AnimatedVisibility(
            visible = isControlBarVisible,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            RemoteControlBar(
                deviceName = bluetoothDeviceHidConnectionState.deviceName,
                isKeyboardVisible = isKeyboardVisible,
                isTouchpadVisible = isTouchpadVisible,
                onToggleKeyboard = {
                    // Collapse the bar right after a mode switch instead of
                    // restarting the full auto-hide timer.
                    isControlBarVisible = false
                    if (isKeyboardVisible) {
                        isKeyboardVisible = false
                        remoteViewModel.saveTouchpadEnabled(true) // keyboard hidden -> touchpad on
                    } else {
                        isKeyboardVisible = true
                    }
                },
                onToggleTouchpad = {
                    isControlBarVisible = false
                    if (isTouchpadVisible) {
                        remoteViewModel.saveTouchpadEnabled(false)
                        isKeyboardVisible = true // touchpad hidden -> keyboard on
                    } else {
                        remoteViewModel.saveTouchpadEnabled(true)
                    }
                },
                onTextInput = {
                    isControlBarVisible = false
                    isTextInputVisible = true
                },
                onDisconnect = {
                    isControlBarVisible = false
                    remoteViewModel.disconnectDevice()
                },
                onHelp = {
                    isControlBarVisible = false
                    isHelpBottomSheetVisible = true
                },
                onSettings = {
                    isControlBarVisible = false
                    navigateToSettings()
                }
            )
        }

        // Dialog / ModalBottomSheet
        when {
            bluetoothDeviceHidConnectionState.state == BluetoothHidDevice.STATE_DISCONNECTING -> {
                LoadingDialog(
                    title = stringResource(id = R.string.connection),
                    message = stringResource(id = R.string.bluetooth_device_disconnecting_message, bluetoothDeviceHidConnectionState.deviceName),
                    buttonText = stringResource(id = R.string.disconnect),
                    onButtonClick = {
                        remoteViewModel.disconnectDevice()
                        BluetoothHidService.stop(context) // force disconnection
                    }
                )
            }
            isHelpBottomSheetVisible -> {
                RemoteScreenHelpModalBottomSheet(
                    onDismissRequest = { isHelpBottomSheetVisible = false },
                    modifier = Modifier
                )
            }
            isTextInputVisible -> {
                var virtualKeyboardLayout: VirtualKeyboardLayout by remember {
                    mutableStateOf(getKeyboardLayout(remoteSettings.keyboardLanguage))
                }

                LaunchedEffect(remoteSettings.keyboardLanguage) {
                    virtualKeyboardLayout = getKeyboardLayout(remoteSettings.keyboardLanguage)
                }

                VirtualKeyboardModalBottomSheet(
                    mustClearInputField = remoteSettings.mustClearInputField,
                    sendKeyboardKeyReport = remoteViewModel.sendKeyboardReport,
                    sendTextReport = { text: String, shouldSendEnter: Boolean ->
                        remoteViewModel.sendTextReport(text, virtualKeyboardLayout, shouldSendEnter)
                    },
                    onShowKeyboardBottomSheetChanged = { isTextInputVisible = false },
                    virtualKeyboardLayout = virtualKeyboardLayout
                )
            }
        }
    }
}

@Composable
private fun RemoteControlBar(
    deviceName: String,
    isKeyboardVisible: Boolean,
    isTouchpadVisible: Boolean,
    onToggleKeyboard: () -> Unit,
    onToggleTouchpad: () -> Unit,
    onTextInput: () -> Unit,
    onDisconnect: () -> Unit,
    onHelp: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.padding(top = 28.dp),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceColorAtElevation(surfaceElevationHigh()),
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            Text(
                text = deviceName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(start = 8.dp, end = 2.dp)
                    .widthIn(max = 180.dp)
            )

            // Keyboard show/hide (keyboard hidden -> touchpad-only mode)
            BasicIconButton(
                onClick = onToggleKeyboard,
                icon = if (isKeyboardVisible) AppIcons.Mouse else AppIcons.Keyboard,
                contentDescription = stringResource(id = if (isKeyboardVisible) R.string.mouse else R.string.keyboard)
            )

            // Touchpad show/hide
            BasicIconButton(
                onClick = onToggleTouchpad,
                icon = if (isTouchpadVisible) AppIcons.Cancel else AppIcons.Touchpad,
                contentDescription = stringResource(id = if (isTouchpadVisible) R.string.touchpad_hide else R.string.touchpad_show)
            )

            // Text input (virtual keyboard)
            BasicIconButton(
                onClick = onTextInput,
                icon = AppIcons.Key,
                contentDescription = stringResource(id = R.string.text_input)
            )

            // Disconnect
            BasicIconButton(
                onClick = onDisconnect,
                icon = AppIcons.Disconnect,
                contentDescription = stringResource(id = R.string.disconnect)
            )

            // Help
            BasicIconButton(
                onClick = onHelp,
                icon = AppIcons.Help,
                contentDescription = stringResource(id = R.string.help)
            )

            // Settings
            BasicIconButton(
                onClick = onSettings,
                icon = AppIcons.Settings,
                contentDescription = stringResource(id = R.string.settings)
            )
        }
    }
}

@Composable
private fun ControlBarHandle(
    onReveal: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .width(88.dp)
            .height(dimensionResource(id = R.dimen.remote_control_handle_height))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onReveal
            ),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = Modifier
                .padding(top = 4.dp)
                .width(44.dp)
                .height(4.dp)
                .background(
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(2.dp)
                )
        )
    }
}

@Composable
private fun TopEdgeDragRevealArea(
    onReveal: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentOnReveal by rememberUpdatedState(onReveal)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(16.dp)
            .pointerInput(Unit) {
                var accumulated = 0f
                val threshold = 16.dp.toPx()
                detectVerticalDragGestures(
                    onDragStart = { accumulated = 0f },
                    onDragEnd = { accumulated = 0f },
                    onDragCancel = { accumulated = 0f },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        accumulated += dragAmount
                        if (accumulated > threshold) {
                            accumulated = 0f
                            currentOnReveal()
                        }
                    }
                )
            }
    )
}

/**
 * Landscape split view: keyboard on the left, touchpad on the right.
 *
 * The split ratio is adjusted by dragging the divider between the two areas
 * (persisted on drag end). Either area can be hidden from the control bar.
 */
@Composable
private fun KeyMouseLayout(
    touchpadWeight: Float,
    onTouchpadWeightChangeFinished: (Float) -> Unit,
    isKeyboardVisible: Boolean,
    isTouchpadVisible: Boolean,
    remoteSettings: RemoteSettings,
    sendKeyboardKeyReport: (ByteArray) -> Unit,
    sendMouseKeyReport: (input: MouseAction, x: Float, y: Float, wheel: Float) -> Unit,
    sendGestureReport: (reportId: Int, press: ByteArray, release: ByteArray) -> Unit,
    onTestTouchSwipe: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Split ratio held as primitive state and read during the MEASURE phase
    // only (see keyboardPaneWidth): dragging re-measures the panes without
    // recomposing the (heavy) keyboard, which keeps the drag jank-free.
    val weight = remember { mutableFloatStateOf(touchpadWeight) }
    LaunchedEffect(touchpadWeight) {
        weight.floatValue = touchpadWeight
    }

    // Absolute anchor: the divider tracks the finger 1:1 (no touch slop and
    // no delta accumulation) using window-root coordinates, so the divider
    // moving under the finger cannot feed back into the measurement.
    var dragAnchorX: Float by remember { mutableStateOf(0f) }
    var dragAnchorWeight: Float by remember { mutableStateOf(0f) }

    val dividerWidth = dimensionResource(id = R.dimen.remote_divider_width)
    val dividerWidthPx = with(LocalDensity.current) { dividerWidth.roundToPx() }

    BoxWithConstraints(
        modifier = modifier.padding(dimensionResource(id = R.dimen.remote_content_padding))
    ) {
        val totalWidthPx = constraints.maxWidth

        Row(modifier = Modifier.fillMaxSize()) {
            if (isKeyboardVisible) {
                Box(
                    modifier = Modifier
                        .keyboardPaneWidth(weight, dividerWidthPx, isFullWidth = !isTouchpadVisible)
                        .fillMaxHeight()
                ) {
                    AdvancedKeyboard(
                        keyboardLanguage = remoteSettings.keyboardLanguage,
                        sendKeyboardKeyReport = sendKeyboardKeyReport,
                        modifier = Modifier.fillMaxSize(),
                        keyElevation = surfaceElevationMedium()
                    )
                }
            }

            if (isKeyboardVisible && isTouchpadVisible) {
                TouchpadDivider(
                    usableWidth = (totalWidthPx - dividerWidthPx).toFloat(),
                    onDragStarted = { x ->
                        dragAnchorX = x
                        dragAnchorWeight = weight.floatValue
                    },
                    onDragMoved = { x ->
                        weight.floatValue = (dragAnchorWeight + (dragAnchorX - x) / (totalWidthPx - dividerWidthPx))
                            .coerceIn(TOUCHPAD_WEIGHT_MIN, TOUCHPAD_WEIGHT_MAX)
                    },
                    onDragEnded = {
                        onTouchpadWeightChangeFinished(weight.floatValue)
                    },
                    modifier = Modifier.fillMaxHeight()
                )
            }

            if (isTouchpadVisible) {
                TouchpadArea(
                    remoteSettings = remoteSettings,
                    sendMouseKeyReport = sendMouseKeyReport,
                    sendGestureReport = sendGestureReport,
                    onTestTouchSwipe = onTestTouchSwipe,
                    modifier = Modifier.fillMaxSize() // takes the remaining width
                )
            }
        }
    }
}

/**
 * Keyboard pane width driven by the [fraction] state. The state is read
 * during the measure phase only, so drag updates re-measure without
 * recomposing the (heavy) keyboard.
 */
private fun Modifier.keyboardPaneWidth(
    fraction: FloatState,
    dividerWidthPx: Int,
    isFullWidth: Boolean
): Modifier = layout { measurable, constraints ->
    val width = if (isFullWidth) {
        constraints.maxWidth
    } else {
        ((constraints.maxWidth - dividerWidthPx) * (1f - fraction.floatValue))
            .roundToInt()
            .coerceIn(0, constraints.maxWidth)
    }
    val placeable = measurable.measure(
        Constraints(
            minWidth = width,
            maxWidth = width,
            minHeight = 0,
            maxHeight = constraints.maxHeight
        )
    )
    layout(width, constraints.maxHeight) {
        placeable.placeRelative(0, 0)
    }
}

/**
 * Draggable divider between keyboard and touchpad areas. Dragging left
 * enlarges the touchpad, dragging right enlarges the keyboard. The divider
 * tracks the finger 1:1 from the first movement (no touch slop).
 */
@Composable
private fun TouchpadDivider(
    usableWidth: Float,
    onDragStarted: (Float) -> Unit,
    onDragMoved: (Float) -> Unit,
    onDragEnded: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hapticFeedback = LocalHapticFeedback.current
    var isDragging: Boolean by remember { mutableStateOf(false) }

    // The divider node moves while dragging, so the finger position must be
    // reconstructed in window space: node position (last completed layout) +
    // finger offset within the node. Local positions alone would feed the
    // node's own movement back into the drag and cause a rubber-band.
    var dividerRootX: Float by remember { mutableStateOf(0f) }

    Box(
        modifier = modifier
            .width(dimensionResource(id = R.dimen.remote_divider_width))
            .onGloballyPositioned { dividerRootX = it.positionInRoot().x }
            .pointerInput(usableWidth) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    isDragging = true
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onDragStarted(dividerRootX + down.position.x)

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        change.consume()
                        onDragMoved(dividerRootX + change.position.x)
                    }

                    isDragging = false
                    onDragEnded()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(6.dp)
                .height(84.dp)
                .graphicsLayer {
                    scaleX = if (isDragging) 1.5f else 1f
                    alpha = if (isDragging) 1f else 0.55f
                }
                .background(
                    color = if (isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    shape = RoundedCornerShape(3.dp)
                )
        )
    }
}

@Composable
private fun TouchpadArea(
    remoteSettings: RemoteSettings,
    sendMouseKeyReport: (input: MouseAction, x: Float, y: Float, wheel: Float) -> Unit,
    sendGestureReport: (reportId: Int, press: ByteArray, release: ByteArray) -> Unit,
    onTestTouchSwipe: () -> Unit,
    modifier: Modifier = Modifier
) {
    MousePadLayout(
        mouseSpeed = remoteSettings.mouseSpeed,
        scrollSpeed = remoteSettings.mouseScrollSpeed,
        shouldInvertMouseScrollingDirection = remoteSettings.shouldInvertMouseScrollingDirection,
        useGyroscope = remoteSettings.useGyroscope,
        gestureScheme = remoteSettings.gestureScheme,
        sendMouseInput = sendMouseKeyReport,
        sendGestureReport = sendGestureReport,
        onTestTouchSwipe = onTestTouchSwipe,
        modifier = modifier
    )
}
