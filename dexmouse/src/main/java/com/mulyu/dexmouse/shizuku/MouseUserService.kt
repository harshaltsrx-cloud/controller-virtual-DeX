package com.mulyu.dexmouse.shizuku

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import android.util.Log
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Shell-UID helper. It creates a genuine evdev mouse with AOSP uinput and
 * reads the selected physical controller through getevent. Events enter
 * Android's global input stack, so the cursor can belong to the DeX display.
 */
class MouseUserService : IMouseService.Stub() {
    private var mouseProcess: Process? = null
    private var mouseWriter: BufferedWriter? = null
    private var monitorProcess: Process? = null
    @Volatile private var running = false
    @Volatile private var mouseMode = true
    @Volatile private var stickX = 0
    @Volatile private var stickY = 0
    @Volatile private var lastMoveAt = 0L
    private var movementThread: Thread? = null
    private var previousToggle = false
    private var l3PressedAtNanos = 0L
    private var leftDown = false
    private var rightDown = false

    override fun startMouse(registerJson: String): Boolean = try {
        destroyMouse()
        val process = ProcessBuilder("uinput", "-").redirectErrorStream(true).start()
        mouseProcess = process
        mouseWriter = BufferedWriter(OutputStreamWriter(process.outputStream))
        Thread {
            try {
                BufferedReader(InputStreamReader(process.inputStream)).useLines { lines ->
                    lines.forEach { Log.d("DeXMouse-uinput", it) }
                }
            } catch (error: Throwable) {
                Log.e("DeXMouse-uinput", "Output reader failed", error)
            }
            Log.w("DeXMouse-uinput", "uinput process output closed; alive=${process.isAlive}")
        }.apply { name = "dexmouse-uinput-output"; isDaemon = true; start() }
        write(registerJson)
        process.isAlive
    } catch (_: Throwable) {
        destroyMouse()
        false
    }

    override fun inject(commandJson: String) { write(commandJson) }

    override fun startMonitor(eventNode: String): Boolean {
        stopMonitor()
        if (!eventNode.matches(Regex("/dev/input/event[0-9]+"))) return false
        return try {
            val process = ProcessBuilder("getevent", "-lt", eventNode)
                .redirectErrorStream(true).start()
            monitorProcess = process
            Log.d("DeXMouse-input", "Started getevent for $eventNode; alive=${process.isAlive}")
            running = true
            mouseMode = true
            movementThread = Thread {
                while (running) {
                    val x = stickX
                    val y = stickY
                    if (mouseMode && (abs(x) > 3500 || abs(y) > 3500)) {
                        val now = System.nanoTime()
                        val dt = if (lastMoveAt == 0L) 0.016f else ((now - lastMoveAt) / 1_000_000_000f).coerceIn(0.005f, 0.04f)
                        lastMoveAt = now
                        val dx = (x / 32767f * 120f * dt).roundToInt()
                        val dy = (y / 32767f * 120f * dt).roundToInt()
                        if (dx != 0 || dy != 0) {
                            Log.d("DeXMouse-input", "Motion from stick x=$x y=$y -> dx=$dx dy=$dy")
                            sendRel(dx, dy)
                        }
                    } else {
                        lastMoveAt = 0L
                    }
                    try { Thread.sleep(16) } catch (_: InterruptedException) { break }
                }
            }.apply { name = "dexmouse-motion"; isDaemon = true; start() }

            Thread {
                try {
                    BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                        while (true) {
                            val line = reader.readLine() ?: break
                            Log.e("DeXMouse-input", "getevent output: $line")
                            if (running) handleEventLine(line)
                        }
                    }
                    val exitCode = runCatching { process.waitFor() }.getOrNull()
                    Log.e("DeXMouse-input", "getevent stream ended; exitCode=$exitCode alive=${process.isAlive}")
                } catch (error: Throwable) {
                    Log.e("DeXMouse-input", "getevent reader failed", error)
                }
            }.apply { name = "dexmouse-getevent"; isDaemon = true; start() }
            true
        } catch (_: Throwable) {
            running = false
            false
        }
    }

    private fun handleEventLine(line: String) {
        // Parse getevent output by fields; Samsung pads the columns variably.
        val match = Regex("""\]\s*(EV_KEY|EV_ABS)\s+(\S+)\s+(\S+)""").find(line)
        if (match == null) {
            Log.w("DeXMouse-input", "Unparsed getevent line: $line")
            return
        }
        val type = match.groupValues[1]
        val code = match.groupValues[2]
        val raw = match.groupValues[3].removePrefix("0x")
        val value = when {
            type == "EV_KEY" && raw.equals("DOWN", true) -> 1
            type == "EV_KEY" && raw.equals("UP", true) -> 0
            type == "EV_KEY" && raw.equals("REPEAT", true) -> 2
            else -> raw.toLongOrNull(16)?.toInt()
        }
        if (value == null) {
            Log.w("DeXMouse-input", "Unparsed event value: $line")
            return
        }
        Log.i("DeXMouse-input", "Parsed $type $code value=$value mouseMode=$mouseMode")
        when (type) {
            "EV_ABS" -> when (code) {
                "ABS_X" -> stickX = value
                "ABS_Y" -> stickY = value
                "ABS_Z", "ABS_RZ" -> if (mouseMode && value > 0) sendWheel(if (code == "ABS_Z") 1 else -1)
            }
            "EV_KEY" -> when (code) {
                "BTN_GAMEPAD", "BTN_SOUTH", "BTN_A" -> setButton(value != 0, true)
                "BTN_EAST", "BTN_B", "BTN_TR" -> setButton(value != 0, false)
                "BTN_TL" -> setButton(value != 0, true)
                "BTN_THUMBL" -> {
                    val down = value != 0
                    if (down && !previousToggle) {
                        l3PressedAtNanos = System.nanoTime()
                    } else if (!down && previousToggle) {
                        val heldNanos = if (l3PressedAtNanos == 0L) 0L else System.nanoTime() - l3PressedAtNanos
                        l3PressedAtNanos = 0L
                        if (heldNanos >= 700_000_000L) {
                            setMouseMode(!mouseMode)
                        }
                    }
                    previousToggle = down
                }
            }
        }
    }

    private fun setButton(down: Boolean, left: Boolean) {
        if (!mouseMode) return
        if (left) {
            if (leftDown != down) { leftDown = down; sendKey(0x110, down) }
        } else if (rightDown != down) {
            rightDown = down
            sendKey(0x111, down)
        }
    }

    private fun releaseButtons() {
        if (leftDown) sendKey(0x110, false)
        if (rightDown) sendKey(0x111, false)
        leftDown = false
        rightDown = false
    }

    private fun sendRel(dx: Int, dy: Int) {
        val events = mutableListOf<Int>()
        if (dx != 0) events += listOf(2, 0, dx)
        if (dy != 0) events += listOf(2, 1, dy)
        events += listOf(0, 0, 0)
        injectJson(events)
    }

    private fun sendWheel(direction: Int) = injectJson(listOf(2, 8, direction, 0, 0, 0))
    private fun sendKey(code: Int, down: Boolean) {
        Log.i("DeXMouse-uinput", "Sending mouse key code=$code down=$down")
        injectJson(listOf(1, code, if (down) 1 else 0, 0, 0, 0))
    }

    private fun injectJson(events: List<Int>) {
        val json = """{"id":1,"command":"inject","events":[${events.joinToString(",")}]}"""
        write(json)
    }

    private fun write(value: String) {
        val writer = mouseWriter ?: return
        try {
            writer.write(value)
            writer.newLine()
            writer.flush()
            Log.d("DeXMouse-uinput", "Wrote command: $value")
        } catch (error: Throwable) {
            Log.e("DeXMouse-uinput", "Failed to write command: $value", error)
        }
    }

    override fun stopMonitor() {
        running = false
        movementThread?.interrupt()
        movementThread = null
        runCatching { monitorProcess?.destroy() }
        monitorProcess = null
        setMouseMode(false)
        stickX = 0
        stickY = 0
    }

    override fun setMouseMode(enabled: Boolean) {
        mouseMode = enabled
        if (!enabled) releaseButtons()
        Log.i("DeXMouse-input", "Mouse mode set: $mouseMode")
    }

    override fun isMouseMode(): Boolean = mouseMode

    override fun isAlive(): Boolean = mouseProcess?.isAlive == true

    private fun destroyMouse() {
        runCatching { mouseWriter?.close() }
        runCatching { mouseProcess?.destroy() }
        mouseWriter = null
        mouseProcess = null
    }

    override fun destroy() {
        stopMonitor()
        destroyMouse()
    }
}
