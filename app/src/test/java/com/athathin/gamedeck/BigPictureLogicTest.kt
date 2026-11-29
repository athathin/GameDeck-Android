package com.athathin.gamedeck

import android.view.KeyEvent
import com.athathin.gamedeck.bigpicture.BigPictureState
import com.athathin.gamedeck.bigpicture.ButtonLabels
import com.athathin.gamedeck.bigpicture.ControllerKind
import com.athathin.gamedeck.bigpicture.Controllers
import com.athathin.gamedeck.bigpicture.NavSound
import com.athathin.gamedeck.bigpicture.NavSounds
import com.athathin.gamedeck.bigpicture.Pad
import org.junit.Assert.assertEquals
import org.junit.Test

class BigPictureLogicTest {
    @Test
    fun controllerFamiliesComeFromTheVendor() {
        assertEquals(ControllerKind.PlayStation, Controllers.kindOf(0x054C, "Wireless Controller"))
        assertEquals(ControllerKind.Nintendo, Controllers.kindOf(0x057E, "Pro Controller"))
        assertEquals(ControllerKind.Xbox, Controllers.kindOf(0x045E, "Xbox Wireless Controller"))
        assertEquals(ControllerKind.Xbox, Controllers.kindOf(0x1234, "Some gamepad"))
    }

    @Test
    fun confirmWithBSwapsTheButtonsAndTheirNames() {
        assertEquals(Pad.Confirm, Controllers.buttonFor(KeyEvent.KEYCODE_BUTTON_A, swap = false))
        assertEquals(Pad.Back, Controllers.buttonFor(KeyEvent.KEYCODE_BUTTON_B, swap = false))
        assertEquals(Pad.Back, Controllers.buttonFor(KeyEvent.KEYCODE_BUTTON_A, swap = true))
        assertEquals(Pad.Confirm, Controllers.buttonFor(KeyEvent.KEYCODE_BUTTON_B, swap = true))
        // (Enter and Esc are never swapped)
        assertEquals(Pad.Confirm, Controllers.buttonFor(KeyEvent.KEYCODE_ENTER, swap = true))
        assertEquals(Pad.Back, Controllers.buttonFor(KeyEvent.KEYCODE_ESCAPE, swap = true))

        assertEquals("A", ButtonLabels.forKind(ControllerKind.Xbox, swap = false).confirm)
        assertEquals("B", ButtonLabels.forKind(ControllerKind.Xbox, swap = true).confirm)
        assertEquals("✕", ButtonLabels.forKind(ControllerKind.PlayStation, swap = false).confirm)
        assertEquals("Enter", ButtonLabels.forKind(ControllerKind.None, swap = true).confirm)
    }

    @Test
    fun theSoundsAreThePcsNotes() {
        // 22050 samples a second: Move is one 70 ms note, Launch 110 + 110 + 110 + 260 ms
        assertEquals(22050 * 70 / 1000, NavSounds.samples(NavSound.Move).size)
        assertEquals(22050 * 110 / 1000 * 3 + 22050 * 260 / 1000, NavSounds.samples(NavSound.Launch).size)
        // nothing clips
        val loudest = NavSound.entries.maxOf { s -> NavSounds.samples(s).maxOf { kotlin.math.abs(it.toInt()) } }
        assert(loudest < Short.MAX_VALUE)
    }

    @Test
    fun breakReminderTextMatchesThePc() {
        assertEquals("Off", BigPictureState.breakText(0))
        assertEquals("Every hour", BigPictureState.breakText(60))
        assertEquals("Every 1 h 30 min", BigPictureState.breakText(90))
        assertEquals("Every 3 hours", BigPictureState.breakText(180))
    }
}
