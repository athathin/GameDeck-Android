package com.athathin.gamedeck.bigpicture

import android.content.Context
import android.hardware.input.InputManager
import android.os.Build
import android.view.InputDevice
import android.view.KeyEvent
import com.athathin.gamedeck.data.AppSettings

/**
 * What Big Picture reacts to: the controller's buttons by their job (Confirm is A, or B with "Confirm with B" on), the same
 * names as on the PC. The keyboard maps onto them too (Enter, Esc, arrows...).
 */
enum class Pad {
    Up, Down, Left, Right, Confirm, Back, X, Y, LeftShoulder, RightShoulder, LeftTrigger, RightTrigger,
    Select, Start, Home, ScrollUp, ScrollDown,
}

/** The controller families, for the names printed on their buttons. None = no controller (touch or a keyboard). */
enum class ControllerKind { None, Xbox, PlayStation, Nintendo }

/**
 * The names Big Picture shows for the buttons, as printed on the controller in use ("A", "✕", "LB", "L1"...), the PC's
 * ButtonLabels. Confirm and Back are swapped when "Confirm with B" is on.
 */
data class ButtonLabels(
    val confirm: String, val back: String, val x: String, val y: String, val left: String, val right: String,
    val leftTrigger: String, val rightTrigger: String, val select: String, val start: String, val home: String,
) {
    companion object {
        private val PlayStation = ButtonLabels("✕", "○", "□", "△", "L1", "R1", "L2", "R2", "Share", "Options", "PS")
        private val Nintendo = ButtonLabels("A", "B", "X", "Y", "L", "R", "ZL", "ZR", "−", "+", "Home")
        private val Xbox = ButtonLabels("A", "B", "X", "Y", "LB", "RB", "LT", "RT", "View", "Menu", "Xbox")
        private val Keyboard = ButtonLabels("Enter", "Esc", "F", "S", "PgUp", "PgDn", "PgUp", "PgDn", "Tab", "M", "P")

        fun forKind(kind: ControllerKind, swap: Boolean = AppSettings.swapConfirmBack): ButtonLabels {
            val labels = when (kind) {
                ControllerKind.PlayStation -> PlayStation
                ControllerKind.Nintendo -> Nintendo
                ControllerKind.Xbox -> Xbox
                ControllerKind.None -> return Keyboard   // (the keyboard is never swapped)
            }
            return if (swap) labels.copy(confirm = labels.back, back = labels.confirm) else labels
        }
    }
}

/**
 * A connected controller: its name, its family, and its battery when it tells (Android 12 and later). [ids] are all of its
 * input devices: a PlayStation controller is three of them on Android (the buttons, the touchpad, the motion sensors).
 */
data class Controller(val id: Int, val name: String, val kind: ControllerKind, val batteryPercent: Int?, val ids: Set<Int> = setOf(id))

object Controllers {
    /** The family from the USB / Bluetooth vendor (Sony, Nintendo); everything else has Xbox-style buttons on Android. */
    fun kindOf(vendorId: Int, name: String): ControllerKind = when {
        vendorId == 0x054C || name.contains("DualSense", true) || name.contains("DualShock", true) -> ControllerKind.PlayStation
        vendorId == 0x057E || name.contains("Pro Controller", true) || name.contains("Joy-Con", true) -> ControllerKind.Nintendo
        else -> ControllerKind.Xbox
    }

    /** True for a controller (not the phone's own buttons, a keyboard or a mouse). */
    fun isController(device: InputDevice): Boolean {
        if (device.isVirtual) return false
        val sources = device.sources
        return sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
               sources and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK
    }

    /** The parts a controller adds next to its buttons ("Wireless Controller Touchpad"): never shown as a controller of their own. */
    private val partSuffix = Regex("""\s+(Touchpad|Motion Sensors)$""", RegexOption.IGNORE_CASE)

    fun connected(context: Context): List<Controller> {
        val input = context.getSystemService(InputManager::class.java)
        val devices = input.inputDeviceIds.toList().mapNotNull { input.getInputDevice(it) }.filter(::isController)
        // a touchpad or motion-sensor part joins the controller with the same vendor, product and name (no such controller: it stays alone)
        val (parts, mains) = devices.partition { partSuffix.containsMatchIn(it.name) }
        val joined = mains.associateWith { mutableListOf(it) }
        val alone = mutableListOf<InputDevice>()
        for (part in parts) {
            val main = mains.firstOrNull { it.vendorId == part.vendorId && it.productId == part.productId && it.name == part.name.replace(partSuffix, "") }
            if (main != null) joined.getValue(main) += part else alone += part
        }
        return joined.values.map(::describe) + alone.map { describe(listOf(it)) }
    }

    fun describe(device: InputDevice): Controller = describe(listOf(device))

    /** One controller from its input devices (the first one is the main one); the battery is whichever part reports it. */
    private fun describe(devices: List<InputDevice>): Controller {
        val main = devices.first()
        val battery = if (Build.VERSION.SDK_INT >= 31) devices.firstNotNullOfOrNull { d ->
            d.batteryState.takeIf { it.isPresent && !it.capacity.isNaN() }?.let { (it.capacity * 100).toInt() }
        } else null
        val name = main.name.replace(partSuffix, "")
        return Controller(main.id, name, kindOf(main.vendorId, name), battery, devices.map { it.id }.toSet())
    }

    /**
     * A key of a controller or a keyboard as a Big Picture button (null: not one of them). A/B follow "Confirm with B";
     * the keyboard keys are the PC's (Enter, Esc, F, S, Tab, M, P, PgUp / PgDn).
     */
    fun buttonFor(keyCode: Int, swap: Boolean = AppSettings.swapConfirmBack): Pad? = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP -> Pad.Up
        KeyEvent.KEYCODE_DPAD_DOWN -> Pad.Down
        KeyEvent.KEYCODE_DPAD_LEFT -> Pad.Left
        KeyEvent.KEYCODE_DPAD_RIGHT -> Pad.Right
        KeyEvent.KEYCODE_BUTTON_A -> if (swap) Pad.Back else Pad.Confirm
        KeyEvent.KEYCODE_BUTTON_B -> if (swap) Pad.Confirm else Pad.Back
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> Pad.Confirm
        KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BACK -> Pad.Back
        KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_F -> Pad.X
        KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_S -> Pad.Y
        KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_PAGE_UP -> Pad.LeftShoulder
        KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_PAGE_DOWN -> Pad.RightShoulder
        KeyEvent.KEYCODE_BUTTON_L2 -> Pad.LeftTrigger
        KeyEvent.KEYCODE_BUTTON_R2 -> Pad.RightTrigger
        KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_TAB -> Pad.Select
        KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_M -> Pad.Start
        KeyEvent.KEYCODE_BUTTON_MODE, KeyEvent.KEYCODE_P -> Pad.Home
        else -> null
    }
}
