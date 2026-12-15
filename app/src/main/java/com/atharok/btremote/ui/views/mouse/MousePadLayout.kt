package com.atharok.btremote.ui.views.mouse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.atharok.btremote.R
import com.atharok.btremote.common.utils.AppIcons
import com.atharok.btremote.common.utils.Ref
import com.atharok.btremote.domain.entities.remoteInput.GestureScheme
import com.atharok.btremote.domain.entities.remoteInput.MouseAction
import com.atharok.btremote.ui.components.customButtons.IconHoldButton
import com.atharok.btremote.ui.components.customButtons.SurfaceButton

@Composable
fun MousePadLayout(
    mouseSpeed: Float,
    scrollSpeed: Float,
    shouldInvertMouseScrollingDirection: Boolean,
    useGyroscope: Boolean,
    gestureScheme: GestureScheme,
    sendMouseInput: (MouseAction, Float, Float, Float) -> Unit,
    sendGestureReport: (reportId: Int, press: ByteArray, release: ByteArray) -> Unit,
    onTestTouchSwipe: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val mouseAction: Ref<MouseAction> = remember { Ref(MouseAction.NONE) }

    if(useGyroscope) {
        MouseGyroscope(
            mouseSpeed = mouseSpeed,
            onMousePositionChange = { x: Float, y: Float ->
                sendMouseInput(mouseAction.value, x, y, 0f)
            }
        )
    }

    val gap = dimensionResource(id = R.dimen.padding_min)
    val cornerShape = RoundedCornerShape(dimensionResource(id = R.dimen.card_corner_radius))

    val minButtonHeight = dimensionResource(id = R.dimen.mouse_button_height_min)
    val maxButtonHeight = dimensionResource(id = R.dimen.mouse_button_height_max)
    val minScrollRailWidth = dimensionResource(id = R.dimen.scroll_rail_width_min)
    val maxScrollRailWidth = dimensionResource(id = R.dimen.scroll_rail_width_max)

    BoxWithConstraints(modifier = modifier) {
        // Fixed-ish sizes instead of percentage weights: on large tablet screens
        // 20% of the height for the blank button strip and 15% of the width for
        // the scroll rail wasted the majority of the usable touchpad area.
        val buttonHeight = (maxHeight.value * 0.14f)
            .coerceIn(minButtonHeight.value, maxButtonHeight.value).dp
        val scrollRailWidth = (maxWidth.value * 0.09f)
            .coerceIn(minScrollRailWidth.value, maxScrollRailWidth.value).dp

        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(bottom = gap)
            ) {
                MousePad(
                    mouseSpeed = mouseSpeed,
                    scrollSpeed = scrollSpeed,
                    gestureScheme = gestureScheme,
                    sendMouseAction = {
                        mouseAction.value = it
                        sendMouseInput(mouseAction.value, 0f, 0f, 0f)
                    },
                    sendGestureReport = sendGestureReport,
                    sendMousePosition = { x: Float, y: Float ->
                        sendMouseInput(mouseAction.value, x, y, 0f)
                    },
                    sendMouseScroll = { wheel: Float ->
                        val mouseWheel = wheel * if(shouldInvertMouseScrollingDirection) -1f else 1f
                        sendMouseInput(mouseAction.value, 0f, 0f, mouseWheel)
                    },
                    shape = cornerShape,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(end = gap)
                )

                ScrollMouseButtonsLayout(
                    scrollSpeed = scrollSpeed,
                    sendMouseScroll = {
                        sendMouseInput(mouseAction.value, 0f, 0f, it)
                    },
                    onTestTouchSwipe = onTestTouchSwipe,
                    modifier = Modifier
                        .width(scrollRailWidth)
                        .fillMaxHeight()
                )
            }

            MouseButtonsLayout(
                sendMouseAction = {
                    mouseAction.value = it
                    sendMouseInput(mouseAction.value, 0f, 0f, 0f)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(buttonHeight)
            )
        }
    }
}

// ---- Mouse buttons ----

@Composable
private fun MouseButtonsLayout(
    sendMouseAction: (MouseAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val gap = dimensionResource(id = R.dimen.padding_min)
    val shape = RoundedCornerShape(dimensionResource(id = R.dimen.card_corner_radius))

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(gap)
    ) {
        // Left click
        MouseClickButton(
            text = stringResource(id = R.string.mouse_button_left),
            touchDown = { sendMouseAction(MouseAction.MOUSE_CLICK_LEFT) },
            touchUp = { sendMouseAction(MouseAction.NONE) },
            shape = shape,
            modifier = Modifier
                .weight(0.42f)
                .fillMaxHeight()
        )

        // Middle click
        MouseClickButton(
            text = stringResource(id = R.string.mouse_button_middle),
            touchDown = { sendMouseAction(MouseAction.MOUSE_CLICK_MIDDLE) },
            touchUp = { sendMouseAction(MouseAction.NONE) },
            shape = shape,
            modifier = Modifier
                .weight(0.16f)
                .fillMaxHeight()
        )

        // Right click
        MouseClickButton(
            text = stringResource(id = R.string.mouse_button_right),
            touchDown = { sendMouseAction(MouseAction.MOUSE_CLICK_RIGHT) },
            touchUp = { sendMouseAction(MouseAction.NONE) },
            shape = shape,
            modifier = Modifier
                .weight(0.42f)
                .fillMaxHeight()
        )
    }
}

@Composable
private fun MouseClickButton(
    text: String,
    touchDown: () -> Unit,
    touchUp: () -> Unit,
    shape: Shape,
    modifier: Modifier = Modifier
) {
    SurfaceButton(
        touchDown = touchDown,
        touchUp = touchUp,
        modifier = modifier,
        shape = shape
    ) {
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
    }
}

// ---- Scroll Up/Down buttons ----

@Composable
private fun ScrollMouseButtonsLayout(
    scrollSpeed: Float,
    sendMouseScroll: (Float) -> Unit,
    onTestTouchSwipe: () -> Unit,
    modifier: Modifier = Modifier
) {
    val gap = dimensionResource(id = R.dimen.padding_min)
    val shape = RoundedCornerShape(dimensionResource(id = R.dimen.card_corner_radius))

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        IconHoldButton(
            image = AppIcons.MouseScrollUp,
            contentDescription = stringResource(id = R.string.mouse_wheel_up),
            onHold = {
                sendMouseScroll(1f)
            },
            onRelease = {
                sendMouseScroll(0f)
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.5f),
            durationBetweenRepeatsInMillis = getScrollDurationBetweenRepeats(scrollSpeed),
            shape = shape,
            iconFillFraction = 0.4f
        )

        IconHoldButton(
            image = AppIcons.MouseScrollDown,
            contentDescription = stringResource(id = R.string.mouse_wheel_down),
            onHold = {
                sendMouseScroll(-1f)
            },
            onRelease = {
                sendMouseScroll(0f)
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.5f),
            durationBetweenRepeatsInMillis = getScrollDurationBetweenRepeats(scrollSpeed),
            shape = shape,
            iconFillFraction = 0.4f
        )

        // TEMP: minimal HID touchscreen test - sends a synthetic single-finger swipe
        MouseClickButton(
            text = "T",
            touchDown = { onTestTouchSwipe() },
            touchUp = {},
            shape = shape,
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.5f)
        )
    }
}

private fun getScrollDurationBetweenRepeats(speed: Float): Long = speed.takeIf { it > 0f }?.let { (100f / it).toLong().coerceIn(16L, 200L) } ?: 100L
