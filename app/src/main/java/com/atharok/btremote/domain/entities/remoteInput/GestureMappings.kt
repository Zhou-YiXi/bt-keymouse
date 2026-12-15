package com.atharok.btremote.domain.entities.remoteInput

import com.atharok.btremote.common.utils.KEYBOARD_REPORT_ID
import com.atharok.btremote.common.utils.REMOTE_INPUT_NONE
import com.atharok.btremote.common.utils.REMOTE_REPORT_ID

/**
 * Gesture scheme: which shortcut table multi-finger gestures translate into,
 * depending on the kind of device being controlled.
 */
enum class GestureScheme {
    /** Windows-optimised: Alt+Tab, Win+Tab, Win+D, virtual desktops, Win+N. */
    WINDOWS,

    /** Android-optimised: Home, Recents, Back, notification shade, lock, screenshot. */
    ANDROID
}

/**
 * Directional multi-finger swipe / tap gesture performed on the touchpad.
 */
enum class TouchpadGesture {
    TWO_FINGER_SWIPE_LEFT,
    TWO_FINGER_SWIPE_RIGHT,
    THREE_FINGER_SWIPE_LEFT,
    THREE_FINGER_SWIPE_RIGHT,
    THREE_FINGER_SWIPE_UP,
    THREE_FINGER_SWIPE_UP_HOLD,
    THREE_FINGER_SWIPE_DOWN,
    THREE_FINGER_TAP,
    FOUR_FINGER_SWIPE_LEFT,
    FOUR_FINGER_SWIPE_RIGHT,
    FOUR_FINGER_SWIPE_UP,
    FOUR_FINGER_SWIPE_DOWN,
    FOUR_FINGER_TAP
}

/**
 * One HID report pair for a gesture. Android actions mostly travel on the
 * consumer-page report (REMOTE_REPORT_ID, 16-bit usage array), Windows
 * shortcuts on the keyboard report ([modifier bitmask, keycode]).
 *
 * Verified chains (HID usage -> Linux keycode -> Android Generic.kl):
 *  - consumer 0x223 AC Home         -> KEY_HOMEPAGE(172)  -> HOME
 *  - consumer 0x224 AC Back         -> KEY_BACK(158)      -> BACK
 *  - consumer 0x2A2 Desktop Show All -> KEY_ALL_APPL.(204) -> NOTIFICATION
 *  - consumer 0x0CF Voice Command   -> KEY_VOICECOMMAND   -> VOICE_ASSIST
 *  - consumer 0x032 Sleep            -> KEY_SLEEP(142)     -> SLEEP (lock screen)
 *  - keyboard  0x46 PrintScreen      -> KEY_SYSRQ(99)      -> SYSRQ (screenshot)
 *  - keyboard  Meta+Tab             -> PhoneWindowManager chord -> Recents
 */
data class GestureReport(
    val reportId: Int,
    val press: ByteArray,
    val release: ByteArray = byteArrayOf(0x00, 0x00)
) {
    companion object {
        fun keyboard(press: ByteArray) = GestureReport(
            reportId = KEYBOARD_REPORT_ID,
            press = press
        )

        fun consumer(usage: Int) = GestureReport(
            reportId = REMOTE_REPORT_ID,
            press = byteArrayOf((usage and 0xFF).toByte(), (usage shr 8).toByte()),
            release = REMOTE_INPUT_NONE
        )
    }
}

object GestureMappings {

    // HID keyboard modifier bits
    private const val MOD_CTRL: Byte = 0x01
    private const val MOD_SHIFT: Byte = 0x02
    private const val MOD_ALT: Byte = 0x04
    private const val MOD_META: Byte = 0x08

    // HID keyboard key codes
    private const val KEY_TAB: Byte = 0x2B
    private const val KEY_D: Byte = 0x07
    private const val KEY_N: Byte = 0x11
    private const val KEY_LEFT: Byte = 0x50
    private const val KEY_RIGHT: Byte = 0x4F
    private const val KEY_PRINT_SCREEN: Byte = 0x46
    private const val KEY_SEARCH: Byte = 0x65 // Linux 217 -> Android SEARCH

    // HID consumer-page usages
    private const val USAGE_AC_HOME = 0x223
    private const val USAGE_AC_BACK = 0x224
    private const val USAGE_ALL_APPLICATIONS = 0x2A2
    private const val USAGE_VOICE_COMMAND = 0x0CF
    private const val USAGE_SLEEP = 0x032

    // Alt+Tab (next app) and Shift+Alt+Tab (previous app)
    private val NEXT_APP = byteArrayOf(MOD_ALT, KEY_TAB)
    private val PREVIOUS_APP = byteArrayOf((MOD_SHIFT.toInt() or MOD_ALT.toInt()).toByte(), KEY_TAB)
    private val NEXT_PAGE = byteArrayOf(0x00, KEY_RIGHT)
    private val PREVIOUS_PAGE = byteArrayOf(0x00, KEY_LEFT)

    fun reportFor(gesture: TouchpadGesture, scheme: GestureScheme): GestureReport? = when (scheme) {
        GestureScheme.WINDOWS -> windowsReport(gesture)
        GestureScheme.ANDROID -> androidReport(gesture)
    }

    private fun windowsReport(gesture: TouchpadGesture): GestureReport? = when (gesture) {
        // Two-finger horizontal swipe -> Left/Right arrow keys
        TouchpadGesture.TWO_FINGER_SWIPE_LEFT ->
            GestureReport.keyboard(press = NEXT_PAGE)
        TouchpadGesture.TWO_FINGER_SWIPE_RIGHT ->
            GestureReport.keyboard(press = PREVIOUS_PAGE)

        // Quick app switch: left = next app, right = previous app
        TouchpadGesture.THREE_FINGER_SWIPE_LEFT ->
            GestureReport.keyboard(press = NEXT_APP)
        TouchpadGesture.THREE_FINGER_SWIPE_RIGHT ->
            GestureReport.keyboard(press = PREVIOUS_APP)

        // Up = show desktop; up and hold = task view; down = notification center
        TouchpadGesture.THREE_FINGER_SWIPE_UP ->
            GestureReport.keyboard(press = byteArrayOf(MOD_META, KEY_D))
        TouchpadGesture.THREE_FINGER_SWIPE_UP_HOLD ->
            GestureReport.keyboard(press = byteArrayOf(MOD_META, KEY_TAB))
        TouchpadGesture.THREE_FINGER_SWIPE_DOWN ->
            GestureReport.keyboard(press = byteArrayOf(MOD_META, KEY_N))

        TouchpadGesture.THREE_FINGER_TAP -> null

        // Virtual desktop switching
        TouchpadGesture.FOUR_FINGER_SWIPE_LEFT ->
            GestureReport.keyboard(press = byteArrayOf(((MOD_CTRL.toInt() or MOD_META.toInt()).toByte()), KEY_LEFT))
        TouchpadGesture.FOUR_FINGER_SWIPE_RIGHT ->
            GestureReport.keyboard(press = byteArrayOf(((MOD_CTRL.toInt() or MOD_META.toInt()).toByte()), KEY_RIGHT))
        TouchpadGesture.FOUR_FINGER_SWIPE_UP ->
            GestureReport.keyboard(press = byteArrayOf(MOD_META, KEY_TAB))
        TouchpadGesture.FOUR_FINGER_SWIPE_DOWN ->
            GestureReport.keyboard(press = byteArrayOf(MOD_META, KEY_D))

        // Notification center
        TouchpadGesture.FOUR_FINGER_TAP ->
            GestureReport.keyboard(press = byteArrayOf(MOD_META, KEY_N))
    }

    private fun androidReport(gesture: TouchpadGesture): GestureReport? = when (gesture) {
        // Two-finger horizontal swipe -> Left/Right arrow keys
        TouchpadGesture.TWO_FINGER_SWIPE_LEFT ->
            GestureReport.keyboard(press = NEXT_PAGE)
        TouchpadGesture.TWO_FINGER_SWIPE_RIGHT ->
            GestureReport.keyboard(press = PREVIOUS_PAGE)

        // Official: swipe left/right with three fingers -> switch between apps
        TouchpadGesture.THREE_FINGER_SWIPE_LEFT ->
            GestureReport.keyboard(press = NEXT_APP)
        TouchpadGesture.THREE_FINGER_SWIPE_RIGHT ->
            GestureReport.keyboard(press = PREVIOUS_APP)

        // Official: swipe up with three fingers -> Home;
        // swipe up with three fingers and pause -> Recents;
        // swipe down with three fingers -> screenshot
        TouchpadGesture.THREE_FINGER_SWIPE_UP ->
            GestureReport.consumer(USAGE_AC_HOME)
        TouchpadGesture.THREE_FINGER_SWIPE_UP_HOLD ->
            GestureReport.keyboard(press = byteArrayOf(MOD_META, KEY_TAB))
        TouchpadGesture.THREE_FINGER_SWIPE_DOWN ->
            GestureReport.keyboard(press = byteArrayOf(0x00, KEY_PRINT_SCREEN))

        // Three-finger tap -> Back
        TouchpadGesture.THREE_FINGER_TAP ->
            GestureReport.consumer(USAGE_AC_BACK)

        // Not part of the official gesture set
        TouchpadGesture.FOUR_FINGER_TAP -> null
        TouchpadGesture.FOUR_FINGER_SWIPE_LEFT,
        TouchpadGesture.FOUR_FINGER_SWIPE_RIGHT,
        TouchpadGesture.FOUR_FINGER_SWIPE_DOWN -> null

        // Bonus: lock the screen with a four-finger swipe up
        TouchpadGesture.FOUR_FINGER_SWIPE_UP ->
            GestureReport.consumer(USAGE_SLEEP)
    }
}
