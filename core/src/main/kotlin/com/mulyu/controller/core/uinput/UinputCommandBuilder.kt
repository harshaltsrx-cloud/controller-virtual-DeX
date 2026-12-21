package com.mulyu.controller.core.uinput

/**
 * Builds newline-delimited JSON commands for Android's AOSP `uinput` tool.
 *
 * Android's parser accepts symbolic names for many event codes, but its
 * accepted key-label set does not include every Linux alias (notably BTN_A).
 * Emit numeric evdev values for event types and codes so registration and
 * injection use the same unambiguous representation.
 */
object UinputCommandBuilder {

    fun registerCommand(profile: GamepadProfile, id: Int = 1): String {
        val keyCodes = profile.buttonKeyCodes.values.toList().distinct()
        val absCodes = profile.absAxes.map { it.code }

        // UI_SET_EVBIT must be first and include every event type used by
        // subsequent configuration entries. Otherwise the parser/kernel
        // ignores the later KEYBIT/ABSBIT setup.
        val configuration = jArr(
            listOf(
                jObj(
                    "type" to jStr("UI_SET_EVBIT"),
                    "data" to jArr(listOf(jNum(EV_KEY), jNum(EV_ABS))),
                ),
                jObj(
                    "type" to jStr("UI_SET_KEYBIT"),
                    "data" to jArr(keyCodes.map { jNum(evdevKeyCode(it)) }),
                ),
                jObj(
                    "type" to jStr("UI_SET_ABSBIT"),
                    "data" to jArr(absCodes.map { jNum(evdevAbsCode(it)) }),
                ),
            ),
        )

        val absInfo = jArr(
            profile.absAxes.map { axis ->
                jObj(
                    "code" to jNum(evdevAbsCode(axis.code)),
                    "info" to jObj(
                        "value" to jNum(0),
                        "minimum" to jNum(axis.minimum),
                        "maximum" to jNum(axis.maximum),
                        "fuzz" to jNum(axis.fuzz),
                        "flat" to jNum(axis.flat),
                        "resolution" to jNum(axis.resolution),
                    ),
                )
            },
        )

        return jObj(
            "id" to jNum(id),
            "command" to jStr("register"),
            "name" to jStr(profile.name),
            "vid" to jNum(profile.vendorId),
            "pid" to jNum(profile.productId),
            "bus" to jStr(profile.bus),
            "configuration" to configuration,
            "abs_info" to absInfo,
        )
    }

    fun injectCommand(events: List<UinputEvent>, id: Int = 1): String {
        // AOSP's inject schema requires a flat integer array:
        // [event type, event code, value, ...].
        val flat = mutableListOf<String>()
        for (event in events) {
            flat += jNum(evdevTypeCode(event.type))
            flat += jNum(evdevCode(event.type, event.code))
            flat += jNum(event.value)
        }
        return jObj(
            "id" to jNum(id),
            "command" to jStr("inject"),
            "events" to jArr(flat),
        )
    }

    private fun evdevTypeCode(type: String): Int = when (type) {
        EvdevType.EV_SYN -> EV_SYN
        EvdevType.EV_KEY -> EV_KEY
        EvdevType.EV_ABS -> EV_ABS
        else -> error("Unsupported evdev event type: $type")
    }

    private fun evdevCode(type: String, code: String): Int = when (type) {
        EvdevType.EV_KEY -> evdevKeyCode(code)
        EvdevType.EV_ABS -> evdevAbsCode(code)
        EvdevType.EV_SYN -> when (code) {
            EvdevSyn.SYN_REPORT -> SYN_REPORT
            else -> error("Unsupported EV_SYN code: $code")
        }
        else -> error("Unsupported evdev event type: $type")
    }

    private fun evdevKeyCode(code: String): Int = when (code) {
        "BTN_A" -> 0x130 // BTN_SOUTH
        "BTN_B" -> 0x131 // BTN_EAST
        "BTN_X" -> 0x133 // BTN_NORTH
        "BTN_Y" -> 0x134 // BTN_WEST
        "BTN_TL" -> 0x136
        "BTN_TR" -> 0x137
        "BTN_SELECT" -> 0x13a
        "BTN_START" -> 0x13b
        "BTN_THUMBL" -> 0x13d
        "BTN_THUMBR" -> 0x13e
        else -> error("Unsupported EV_KEY code: $code")
    }

    private fun evdevAbsCode(code: String): Int = when (code) {
        "ABS_X" -> 0x00
        "ABS_Y" -> 0x01
        "ABS_Z" -> 0x02
        "ABS_RX" -> 0x03
        "ABS_RY" -> 0x04
        "ABS_RZ" -> 0x05
        "ABS_HAT0X" -> 0x10
        "ABS_HAT0Y" -> 0x11
        else -> error("Unsupported EV_ABS code: $code")
    }

    private const val EV_SYN = 0x00
    private const val EV_KEY = 0x01
    private const val EV_ABS = 0x03
    private const val SYN_REPORT = 0x00
}

// Minimal dependency-free JSON writer used by the :core module.
private fun jStr(value: String): String = buildString {
    append('"')
    for (ch in value) {
        when (ch) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            else -> append(ch)
        }
    }
    append('"')
}

private fun jNum(value: Int): String = value.toString()

private fun jArr(items: List<String>): String =
    items.joinToString(prefix = "[", postfix = "]", separator = ",")

private fun jObj(vararg fields: Pair<String, String>): String =
    fields.joinToString(prefix = "{", postfix = "}", separator = ",") { (key, value) -> "${jStr(key)}:$value" }
