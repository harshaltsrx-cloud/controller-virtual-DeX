package com.mulyu.controller.core.uinput

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UinputCommandBuilderTest {

    private val profile = Xbox360Profile.profile

    @Test
    fun `register command carries device identity`() {
        val json = UinputCommandBuilder.registerCommand(profile, id = 7)

        assertTrue(json.contains("\"id\":7"))
        assertTrue(json.contains("\"command\":\"register\""))
        assertTrue(json.contains("\"name\":\"Microsoft X-Box 360 pad\""))
        assertTrue(json.contains("\"vid\":${0x045e}"))
        assertTrue(json.contains("\"pid\":${0x028e}"))
        assertTrue(json.contains("\"bus\":\"usb\""))
    }

    @Test
    fun `register command lists every button key code numerically`() {
        val json = UinputCommandBuilder.registerCommand(profile)
        val expectedCodes = listOf(
            0x130, // BTN_A
            0x131, // BTN_B
            0x133, // BTN_X
            0x134, // BTN_Y
            0x136, // BTN_TL
            0x137, // BTN_TR
            0x13d, // BTN_THUMBL
            0x13e, // BTN_THUMBR
            0x13a, // BTN_SELECT
            0x13b, // BTN_START
        )

        for (code in expectedCodes) {
            assertTrue("expected numeric key code $code in $json", json.contains(code.toString()))
        }
    }

    @Test
    fun `register command lists numeric abs_info for every axis with its range`() {
        val json = UinputCommandBuilder.registerCommand(profile)

        assertTrue(json.contains("\"code\":0"))
        assertTrue(json.contains("\"minimum\":-32768"))
        assertTrue(json.contains("\"maximum\":32767"))
        assertTrue(json.contains("\"code\":2"))
        assertTrue(json.contains("\"maximum\":255"))
        assertTrue(json.contains("\"code\":16"))
        assertTrue(json.contains("\"code\":17"))
    }

    @Test
    fun `inject command flattens events into numeric type code value triples`() {
        val events = listOf(
            UinputEvent(EvdevType.EV_KEY, "BTN_A", 1),
            UinputEvent(EvdevType.EV_SYN, EvdevSyn.SYN_REPORT, 0),
        )

        val json = UinputCommandBuilder.injectCommand(events, id = 3)

        assertEquals(
            "{\"id\":3,\"command\":\"inject\",\"events\":[1,304,1,0,0,0]}",
            json,
        )
    }

    @Test
    fun `string values are escaped`() {
        val weirdProfile = profile.copy(name = "pad \"with\" quotes\\slash")
        val json = UinputCommandBuilder.registerCommand(weirdProfile)
        assertTrue(json.contains("\"name\":\"pad \\\"with\\\" quotes\\\\slash\""))
    }
}
