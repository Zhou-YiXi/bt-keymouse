package com.atharok.btremote.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.atharok.btremote.common.utils.KEYBOARD_REPORT_ID
import com.atharok.btremote.common.utils.GESTURE_HOLD_MILLIS
import com.atharok.btremote.common.utils.MOUSE_REPORT_ID
import com.atharok.btremote.domain.entities.remoteInput.GestureScheme
import com.atharok.btremote.domain.entities.remoteInput.MouseAction
import com.atharok.btremote.domain.entities.remoteInput.keyboard.virtualKeyboard.VirtualKeyboardLayout
import com.atharok.btremote.domain.entities.settings.RemoteSettings
import com.atharok.btremote.domain.usecases.RemoteUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class RemoteViewModel(
    private val useCase: RemoteUseCase
): ViewModel() {

    // ---- Settings ----

    val remoteSettingsFlow: Flow<RemoteSettings> = useCase.remoteSettingsFlow

    // ---- Connection ----

    fun disconnectDevice(): Boolean = useCase.disconnectDevice()

    // ---- Touchpad layout ----

    fun saveGestureScheme(gestureScheme: GestureScheme) {
        viewModelScope.launch {
            useCase.saveGestureScheme(gestureScheme)
        }
    }

    fun saveTouchpadWeight(touchpadWeight: Float) {
        viewModelScope.launch {
            useCase.saveTouchpadWeight(touchpadWeight)
        }
    }

    fun saveTouchpadEnabled(touchpadEnabled: Boolean) {
        viewModelScope.launch {
            useCase.saveTouchpadEnabled(touchpadEnabled)
        }
    }

    // ---- Send ----

    fun sendReport(id: Int, bytes: ByteArray): Boolean {
        return useCase.sendReport(id, bytes)
    }

    // Mouse
    val sendMouseReport: (MouseAction, Float, Float, Float, Float) -> Unit = { input, x, y, wheel, pan ->
        val xInt = x.roundToInt().coerceIn(-127, 127)
        val yInt = y.roundToInt().coerceIn(-127, 127)
        val wheelInt = wheel.roundToInt().coerceIn(-127, 127)
        val panInt = pan.roundToInt().coerceIn(-127, 127)
        val bytes: ByteArray = byteArrayOf(
            input.byte,
            xInt.toByte(),
            yInt.toByte(),
            wheelInt.toByte(),
            panInt.toByte()
        )
        sendReport(MOUSE_REPORT_ID, bytes)
    }

    // Keyboard
    // ---- Input channel ----

    val sendKeyboardReport: (ByteArray) -> Unit = { bytes -> sendReport(KEYBOARD_REPORT_ID, bytes) }

    // Gesture (keyboard chord with a short hold so the OS registers it)
    private var gestureReleaseJob: Job? = null
    val sendGestureReport: (reportId: Int, press: ByteArray, release: ByteArray) -> Unit = { reportId, press, release ->
        android.util.Log.d("KeyMouse", "sending report id=$reportId press=${press.joinToString()}")
        gestureReleaseJob?.cancel()
        sendReport(reportId, press)
        gestureReleaseJob = viewModelScope.launch {
            delay(GESTURE_HOLD_MILLIS)
            sendReport(reportId, release)
        }
    }

    // Text (Keyboard)
    private var sendTextJob: Job? = null
    val sendTextReport: (String, VirtualKeyboardLayout, Boolean) -> Unit = { text, virtualKeyboardLayout, shouldSendEnter ->
        if(sendTextJob?.isActive != true) {
            sendTextJob = viewModelScope.launch(Dispatchers.Default) {
                useCase.sendTextReport(text, virtualKeyboardLayout, shouldSendEnter)
            }
        }
    }
}