package dev.tedbin.vetra.feature.passkey

import dev.tedbin.vetra.feature.passkeyhardware.HardwareTransportType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HardwarePasskeyM4Test {

    @Test
    fun `defaultModeFor selects CHANGE_PIN when ClientPIN is already set`() {
        assertEquals(HardwarePinMode.SET_PIN, HardwarePinPolicy.defaultModeFor(null))
        val unset = HardwareKeyDeviceInfo(HardwareTransportType.NFC, "00112233", "5.4.3", hasClientPin = false)
        assertEquals(HardwarePinMode.SET_PIN, HardwarePinPolicy.defaultModeFor(unset))
        val set = unset.copy(hasClientPin = true)
        assertEquals(HardwarePinMode.CHANGE_PIN, HardwarePinPolicy.defaultModeFor(set))
    }

    @Test
    fun `validate enforces min length 4 max 63 UTF-8 bytes confirm match and current PIN`() {
        assertEquals(
            HardwarePinValidationError.NEW_PIN_TOO_SHORT,
            HardwarePinPolicy.validate(HardwarePinMode.SET_PIN, null, "123".toCharArray(), "123".toCharArray()),
        )
        assertEquals(
            HardwarePinValidationError.CONFIRM_MISMATCH,
            HardwarePinPolicy.validate(HardwarePinMode.SET_PIN, null, "1234".toCharArray(), "1235".toCharArray()),
        )
        assertEquals(
            HardwarePinValidationError.CURRENT_PIN_REQUIRED,
            HardwarePinPolicy.validate(HardwarePinMode.CHANGE_PIN, CharArray(0), "5678".toCharArray(), "5678".toCharArray()),
        )
        // 22 CJK characters = 66 UTF-8 bytes (> 63 byte CTAP2 limit)
        val longCjk = "密".repeat(22).toCharArray()
        assertEquals(
            HardwarePinValidationError.NEW_PIN_TOO_LONG_UTF8,
            HardwarePinPolicy.validate(HardwarePinMode.SET_PIN, null, longCjk, longCjk.copyOf()),
        )
        // 21 CJK characters = 63 UTF-8 bytes (exact boundary allowed)
        val exactCjk = "密".repeat(21).toCharArray()
        assertNull(HardwarePinPolicy.validate(HardwarePinMode.SET_PIN, null, exactCjk, exactCjk.copyOf()))
    }

    @Test
    fun `submitValidatedPin wipes all CharArray buffers on success validation failure and exception`() {
        val curOk = "1234".toCharArray()
        val newOk = "5678".toCharArray()
        val confirmOk = "5678".toCharArray()
        var invoked = false
        val err = HardwarePinPolicy.submitValidatedPin(
            mode = HardwarePinMode.CHANGE_PIN,
            currentPin = curOk,
            newPin = newOk,
            confirmPin = confirmOk,
        ) { cur, next ->
            invoked = true
            assertEquals("1234", String(cur!!))
            assertEquals("5678", String(next))
        }
        assertNull(err)
        assertTrue(invoked)
        assertTrue(curOk.all { it == '\u0000' })
        assertTrue(newOk.all { it == '\u0000' })
        assertTrue(confirmOk.all { it == '\u0000' })

        val badNew = "ab".toCharArray()
        val badConfirm = "ab".toCharArray()
        assertEquals(
            HardwarePinValidationError.NEW_PIN_TOO_SHORT,
            HardwarePinPolicy.submitValidatedPin(HardwarePinMode.SET_PIN, null, badNew, badConfirm) { _, _ -> },
        )
        assertTrue(badNew.all { it == '\u0000' })
        assertTrue(badConfirm.all { it == '\u0000' })

        val exCur = "9999".toCharArray()
        val exNew = "8888".toCharArray()
        val exConfirm = "8888".toCharArray()
        var caught = false
        try {
            HardwarePinPolicy.submitValidatedPin(HardwarePinMode.CHANGE_PIN, exCur, exNew, exConfirm) { _, _ ->
                throw IllegalStateException("simulated transport failure")
            }
        } catch (_: IllegalStateException) {
            caught = true
        }
        assertTrue(caught)
        assertTrue(exCur.all { it == '\u0000' })
        assertTrue(exNew.all { it == '\u0000' })
        assertTrue(exConfirm.all { it == '\u0000' })
    }
}
