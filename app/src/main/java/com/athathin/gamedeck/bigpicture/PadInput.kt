package com.athathin.gamedeck.bigpicture

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Turns Android's key and motion events into Big Picture presses: the D-pad (as keys or as the "hat" axes), the left stick
 * as a D-pad, the right stick as scrolling, the triggers as buttons. A held direction repeats like on the PC (after 0.4 s,
 * then about 9 times a second). The device the last press came from is passed on, so the hints can show its buttons.
 */
class PadInput(
    private val scope: CoroutineScope,
    private val press: (Pad, fromController: Boolean, deviceId: Int) -> Unit,
) {
    private companion object {
        const val StickDeadZone = 0.5f
        const val TriggerOn = 0.6f
        const val TriggerOff = 0.3f
        const val FirstRepeatMs = 400L
        const val RepeatMs = 110L
        const val ScrollMs = 50L
        const val SameAsAxisMs = 120L   // a key and an axis saying the same thing this close together: one press
    }

    private var direction: Pad? = null
    private var directionJob: Job? = null
    private var scroll: Pad? = null
    private var scrollJob: Job? = null
    private var leftTriggerDown = false
    private var rightTriggerDown = false
    private val lastFromAxis = mutableMapOf<Pad, Long>()

    /** True when the key was Big Picture's (both its press and its release are then kept from the rest of Android). */
    fun onKey(event: KeyEvent): Boolean {
        val button = Controllers.buttonFor(event.keyCode) ?: return false
        if (event.action != KeyEvent.ACTION_DOWN) return true

        val fromController = isControllerEvent(event.source)
        if (event.repeatCount > 0) {
            // held: only moving repeats (a held A must not start a game twice)
            if (button !in setOf(Pad.Up, Pad.Down, Pad.Left, Pad.Right, Pad.LeftShoulder, Pad.RightShoulder)) return true
        } else if (SystemClock.uptimeMillis() - (lastFromAxis[button] ?: 0) < SameAsAxisMs) {
            return true   // (the axis already pressed it)
        }
        press(button, fromController, event.deviceId)
        return true
    }

    /** True when the motion was a controller's (sticks, D-pad axes, triggers). */
    fun onMotion(event: MotionEvent): Boolean {
        if (!isControllerEvent(event.source) || event.action != MotionEvent.ACTION_MOVE) return false
        val id = event.deviceId

        // the D-pad's axes win over the left stick
        val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val x = if (abs(hatX) > StickDeadZone) hatX else event.getAxisValue(MotionEvent.AXIS_X)
        val y = if (abs(hatY) > StickDeadZone) hatY else event.getAxisValue(MotionEvent.AXIS_Y)
        val newDirection = when {
            abs(x) < StickDeadZone && abs(y) < StickDeadZone -> null
            abs(x) > abs(y) -> if (x < 0) Pad.Left else Pad.Right
            else -> if (y < 0) Pad.Up else Pad.Down
        }
        if (newDirection != direction) {
            direction = newDirection
            directionJob?.cancel()
            if (newDirection != null) {
                lastFromAxis[newDirection] = SystemClock.uptimeMillis()
                press(newDirection, true, id)
                directionJob = scope.launch {
                    delay(FirstRepeatMs)
                    while (isActive) { press(newDirection, true, id); delay(RepeatMs) }
                }
            }
        }

        // the right stick, up and down: scrolls while held
        val rz = event.getAxisValue(MotionEvent.AXIS_RZ)
        val newScroll = when { rz < -StickDeadZone -> Pad.ScrollUp; rz > StickDeadZone -> Pad.ScrollDown; else -> null }
        if (newScroll != scroll) {
            scroll = newScroll
            scrollJob?.cancel()
            if (newScroll != null) scrollJob = scope.launch { while (isActive) { press(newScroll, true, id); delay(ScrollMs) } }
        }

        // the triggers (some controllers send them as keys too: whichever comes first counts)
        val lt = maxOf(event.getAxisValue(MotionEvent.AXIS_LTRIGGER), event.getAxisValue(MotionEvent.AXIS_BRAKE))
        val rt = maxOf(event.getAxisValue(MotionEvent.AXIS_RTRIGGER), event.getAxisValue(MotionEvent.AXIS_GAS))
        leftTriggerDown = trigger(lt, leftTriggerDown, Pad.LeftTrigger, id)
        rightTriggerDown = trigger(rt, rightTriggerDown, Pad.RightTrigger, id)
        return true
    }

    private fun trigger(value: Float, wasDown: Boolean, button: Pad, id: Int): Boolean = when {
        !wasDown && value > TriggerOn -> {
            lastFromAxis[button] = SystemClock.uptimeMillis()
            press(button, true, id)
            true
        }
        wasDown && value < TriggerOff -> false
        else -> wasDown
    }

    /** Lets go of everything held (Big Picture closed, or the app went to the background). */
    fun reset() {
        directionJob?.cancel(); scrollJob?.cancel()
        direction = null; scroll = null
        leftTriggerDown = false; rightTriggerDown = false
    }

    private fun isControllerEvent(source: Int) =
        source and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
        source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK ||
        source and InputDevice.SOURCE_DPAD == InputDevice.SOURCE_DPAD && source and InputDevice.SOURCE_KEYBOARD != InputDevice.SOURCE_KEYBOARD
}
