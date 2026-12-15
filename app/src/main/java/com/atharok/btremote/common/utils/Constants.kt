package com.atharok.btremote.common.utils

import com.atharok.btremote.domain.entities.RemoteNavigationEntity
import com.atharok.btremote.domain.entities.remoteInput.keyboard.KeyboardLanguage
import com.atharok.btremote.domain.entities.settings.ThemeEntity

const val NOTIFICATION_ID = 1
const val NOTIFICATION_CHANNEL_ID = "notificationChannelId"

const val SOURCE_CODE_LINK = "https://github.com/jqssun/android-bt-remote"
const val WEB_SITE_LINK = "https://github.com/jqssun/android-bt-remote"

const val DATA_STORE_PREFERENCES_SETTINGS_NAME = "dataStoreSettings"

// ---- Settings default value ----

// ---- Appearance ----
val DEFAULT_THEME = ThemeEntity.SYSTEM
const val DEFAULT_USE_BLACK_COLOR_FOR_DARK_THEME: Boolean = false
const val DEFAULT_USE_FULL_SCREEN: Boolean = false

// ---- Mouse ----
const val DEFAULT_MOUSE_SPEED: Float = 1f
const val DEFAULT_MOUSE_SCROLL_SPEED: Float = 1f
const val DEFAULT_SHOULD_INVERT_MOUSE_SCROLLING_DIRECTION: Boolean = false
const val DEFAULT_USE_GYROSCOPE: Boolean = false

// ---- Gesture scheme ----
val DEFAULT_GESTURE_SCHEME = com.atharok.btremote.domain.entities.remoteInput.GestureScheme.WINDOWS

// ---- Input channel ----
const val DEFAULT_USE_USB: Boolean = false

// ---- Touchpad layout ----
const val DEFAULT_TOUCHPAD_WEIGHT: Float = 0.38f
const val DEFAULT_TOUCHPAD_ENABLED: Boolean = true
const val TOUCHPAD_WEIGHT_MIN: Float = 0.15f
const val TOUCHPAD_WEIGHT_MAX: Float = 0.85f
const val TAP_DURATION_MAX: Long = 200L
const val TAP_DRIFT_MAX_PX: Float = 5f

// ---- Keyboard ----
val DEFAULT_KEYBOARD_LANGUAGE: KeyboardLanguage = KeyboardLanguage.ENGLISH_US
const val DEFAULT_MUST_CLEAR_INPUT_FIELD: Boolean = true
const val DEFAULT_USE_ADVANCED_KEYBOARD: Boolean = false
const val DEFAULT_USE_ADVANCED_KEYBOARD_INTEGRATED: Boolean = false

// ---- Remote ----
val DEFAULT_REMOTE_NAVIGATION: RemoteNavigationEntity = RemoteNavigationEntity.D_PAD
const val DEFAULT_USE_MINIMALIST_REMOTE: Boolean = false
const val DEFAULT_USE_ENTER_FOR_SELECTION: Boolean = false

const val DELAY_BETWEEN_KEY_PRESSES_IN_MILLIS = 25L
const val GESTURE_HOLD_MILLIS = 120L

const val USE_MOUSE_NAVIGATION_BY_DEFAULT = true

// ---- HID Descriptor ----

const val KEYBOARD_REPORT_ID = 0x01
const val MOUSE_REPORT_ID = 0x02
const val REMOTE_REPORT_ID = 0x03
const val TOUCHSCREEN_REPORT_ID = 0x04

val REMOTE_INPUT_NONE = byteArrayOf(0x00, 0x00)

val bluetoothHidDescriptor = byteArrayOf(
    // Remote Control
    0x05.toByte(), 0x0C.toByte(),                    // Usage Page (Consumer Devices)
    0x09.toByte(), 0x01.toByte(),                    // Usage (Consumer Control)
    0xA1.toByte(), 0x01.toByte(),                    // Collection (Application)
    0x85.toByte(), REMOTE_REPORT_ID.toByte(),        //   Report ID (2)
    0x19.toByte(), 0x00.toByte(),                    //   Usage Minimum (Unassigned)
    0x2A.toByte(), 0xFF.toByte(), 0x03.toByte(),     //   Usage Maximum (1023)
    0x75.toByte(), 0x10.toByte(),                    //   Report Size (16)
    0x95.toByte(), 0x01.toByte(),                    //   Report Count (1)
    0x15.toByte(), 0x00.toByte(),                    //   Logical Minimum (0)
    0x26.toByte(), 0xFF.toByte(), 0x03.toByte(),     //   Logical Maximum (1023)
    0x81.toByte(), 0x00.toByte(),                    //   Input (Data,Array,Absolute)
    0xC0.toByte(),                                   // End Collection

    // Keyboard
    0x05.toByte(), 0x01.toByte(),                    // Usage Page (Generic Desktop)
    0x09.toByte(), 0x06.toByte(),                    // Usage (Keyboard)
    0xA1.toByte(), 0x01.toByte(),                    // Collection (Application)
    0x85.toByte(), KEYBOARD_REPORT_ID.toByte(),      //   Report ID (1)
    0x05.toByte(), 0x07.toByte(),                    //   Usage Page (Keyboard Key Codes)
    0x19.toByte(), 0xE0.toByte(),                    //   Usage Minimum (224)
    0x29.toByte(), 0xE7.toByte(),                    //   Usage Maximum (231)
    0x15.toByte(), 0x00.toByte(),                    //   Logical Minimum (0)
    0x25.toByte(), 0x01.toByte(),                    //   Logical Maximum (1)
    0x75.toByte(), 0x01.toByte(),                    //   Report Size (1)
    0x95.toByte(), 0x08.toByte(),                    //   Report Count (8)
    0x81.toByte(), 0x02.toByte(),                    //   Input (Data,Variable,Absolute)
    0x75.toByte(), 0x08.toByte(),                    //    Report Size (8)
    0x95.toByte(), 0x01.toByte(),                    //    Report Count (1)
    0x15.toByte(), 0x00.toByte(),                    //    Logical Minimum (0)
    0x26.toByte(), 0xFF.toByte(), 0x00.toByte(),     //    Logical Maximum (255)
    0x05.toByte(), 0x07.toByte(),                    //    Usage Page (Keyboard Key Codes)
    0x19.toByte(), 0x00.toByte(),                    //    Usage Minimum (0)
    0x29.toByte(), 0xFF.toByte(),                    //    Usage Maximum (255)
    0x81.toByte(), 0x00.toByte(),                    //    Input (Data,Array,Absolute)
    0xC0.toByte(),                                   // End Collection

    // Mouse
    0x05.toByte(), 0x01.toByte(),                    // Usage Page (Generic Desktop)
    0x09.toByte(), 0x02.toByte(),                    // Usage (Mouse)
    0xA1.toByte(), 0x01.toByte(),                    // Collection (Application)
    0x85.toByte(), MOUSE_REPORT_ID.toByte(),         //   Report ID (3)
    0x09.toByte(), 0x01.toByte(),                    //   Usage (Pointer)
    0xA1.toByte(), 0x00.toByte(),                    //   Collection (Physical)
    0x05.toByte(), 0x09.toByte(),                    //     Usage Page (Button)
    0x19.toByte(), 0x01.toByte(),                    //     Usage Minimum (1)
    0x29.toByte(), 0x03.toByte(),                    //     Usage Maximum (3)
    0x15.toByte(), 0x00.toByte(),                    //     Logical Minimum (0)
    0x25.toByte(), 0x01.toByte(),                    //     Logical Maximum (1)
    0x75.toByte(), 0x01.toByte(),                    //     Report Size (1)
    0x95.toByte(), 0x03.toByte(),                    //     Report Count (3)
    0x81.toByte(), 0x02.toByte(),                    //     Input (Data,Variable,Absolute)
    0x75.toByte(), 0x05.toByte(),                    //     Report Size (5)
    0x95.toByte(), 0x01.toByte(),                    //     Report Count (1)
    0x81.toByte(), 0x01.toByte(),                    //     Input (Constant,Array,Absolute)
    0x05.toByte(), 0x01.toByte(),                    //     Usage Page (Generic Desktop)
    0x09.toByte(), 0x30.toByte(),                    //     Usage (X)
    0x09.toByte(), 0x31.toByte(),                    //     Usage (Y)
    0x09.toByte(), 0x38.toByte(),                    //     Usage (Wheel)
    0x15.toByte(), 0x81.toByte(),                    //     Logical Minimum (-127)
    0x25.toByte(), 0x7F.toByte(),                    //     Logical Maximum (127)
    0x75.toByte(), 0x08.toByte(),                    //     Report Size (8)
    0x95.toByte(), 0x03.toByte(),                    //     Report Count (3)
    0x81.toByte(), 0x06.toByte(),                    //     Input (Data,Variable,Relative)
    0xC0.toByte(),                                   //   End Collection
    0xC0.toByte(),                                   // End Collection

    // Touchscreen (HID Digitizer, single contact) - used for multi-finger gestures
    0x05.toByte(), 0x0D.toByte(),                    // Usage Page (Digitizers)
    0x09.toByte(), 0x04.toByte(),                    // Usage (Touch Screen)
    0xA1.toByte(), 0x01.toByte(),                    // Collection (Application)
    0x85.toByte(), TOUCHSCREEN_REPORT_ID.toByte(),   //   Report ID (4)
    0x09.toByte(), 0x20.toByte(),                    //   Usage (Finger)
    0xA1.toByte(), 0x00.toByte(),                    //   Collection (Physical)
    0x09.toByte(), 0x42.toByte(),                    //     Usage (Tip Switch)
    0x15.toByte(), 0x00.toByte(),                    //     Logical Minimum (0)
    0x25.toByte(), 0x01.toByte(),                    //     Logical Maximum (1)
    0x75.toByte(), 0x01.toByte(),                    //     Report Size (1)
    0x95.toByte(), 0x01.toByte(),                    //     Report Count (1)
    0x81.toByte(), 0x02.toByte(),                    //     Input (Data,Variable,Absolute)
    0x75.toByte(), 0x07.toByte(),                    //     Report Size (7)
    0x95.toByte(), 0x01.toByte(),                    //     Report Count (1)
    0x81.toByte(), 0x03.toByte(),                    //     Input (Constant,Variable,Absolute)
    0x05.toByte(), 0x01.toByte(),                    //     Usage Page (Generic Desktop)
    0x09.toByte(), 0x30.toByte(),                    //     Usage (X)
    0x09.toByte(), 0x31.toByte(),                    //     Usage (Y)
    0x26.toByte(), 0xFF.toByte(), 0x7F.toByte(),     //     Logical Maximum (32767)
    0x75.toByte(), 0x10.toByte(),                    //     Report Size (16)
    0x95.toByte(), 0x02.toByte(),                    //     Report Count (2)
    0x81.toByte(), 0x02.toByte(),                    //     Input (Data,Variable,Absolute)
    0xC0.toByte(),                                   //   End Collection
    0xC0.toByte()                                    // End Collection
)