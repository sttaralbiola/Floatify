package com.example.shizuku

import android.annotation.SuppressLint
import android.os.IBinder
import android.os.Process
import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyEvent
import android.view.MotionEvent
import java.io.BufferedReader
import java.io.InputStreamReader
import java.lang.reflect.Method
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Privileged UserService spawned by Shizuku (runs as ADB shell UID 2000 or root UID 0).
 * Handles elevated shell commands, freeform/virtual-display app launches, background whitelisting,
 * and low-latency InputEvent injection into VirtualDisplay floating windows.
 */
class ShizukuShellService : IShizukuShellService.Stub() {

    private var iInputManager: Any? = null
    private var injectInputEventMethod: Method? = null
    private var setDisplayIdMethod: Method? = null

    init {
        initInputInjector()
    }

    override fun destroy() {
        exitProcess(0)
    }

    override fun getServerUid(): Int = Process.myUid()

    override fun execCommand(command: String): String {
        val result = runProcess(listOf("sh", "-c", command))
        return result.output
    }

    override fun execCommandWithCode(command: String): String {
        val result = runProcess(listOf("sh", "-c", command))
        return "${result.exitCode}\n${result.output}"
    }

    override fun injectMotionEvent(
        displayId: Int,
        action: Int,
        x: Float,
        y: Float,
        downTime: Long,
        eventTime: Long
    ): Boolean {
        return try {
            val event = MotionEvent.obtain(
                downTime,
                eventTime,
                action,
                x,
                y,
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) 0f else 1f,
                1f,
                0,
                1f,
                1f,
                0,
                0
            )
            val ok = try {
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                injectViaBinder(displayId, event)
            } finally {
                event.recycle()
            }
            if (ok) return true

            // Shell fallback on tap if OEM altered IInputManager signature
            if (action == MotionEvent.ACTION_UP) {
                val res = runProcess(
                    listOf("input", "-d", displayId.toString(), "tap", x.toInt().toString(), y.toInt().toString())
                )
                res.exitCode == 0
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    override fun injectKeyEvent(displayId: Int, keyCode: Int): Boolean {
        return try {
            val now = SystemClock.uptimeMillis()
            val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, 0, -1, 0, 0, InputDevice.SOURCE_KEYBOARD)
            val up = KeyEvent(now, now + 10L, KeyEvent.ACTION_UP, keyCode, 0, 0, -1, 0, 0, InputDevice.SOURCE_KEYBOARD)
            val okDown = injectViaBinder(displayId, down)
            val okUp = injectViaBinder(displayId, up)
            if (okDown && okUp) return true

            val args = if (displayId > 0) {
                listOf("input", "-d", displayId.toString(), "keyevent", keyCode.toString())
            } else {
                listOf("input", "keyevent", keyCode.toString())
            }
            runProcess(args).exitCode == 0
        } catch (_: Throwable) {
            false
        }
    }

    override fun launchApp(
        component: String,
        displayId: Int,
        freeformMode: Boolean,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int
    ): String {
        val safeComponent = component.trim()
        if (!SAFE_COMPONENT_REGEX.matches(safeComponent)) {
            return "ERROR: Invalid component name"
        }

        val cmd = mutableListOf("am", "start")
        if (displayId > 0) {
            cmd.add("--display")
            cmd.add(displayId.toString())
            // Explicitly force fullscreen windowing inside the virtual display so OEMs with
            // global freeform enabled don't open apps in a tiny offset sub-rectangle.
            cmd.add("--windowingMode")
            cmd.add("1")
        } else if (freeformMode) {
            cmd.add("--windowingMode")
            cmd.add("5")
        }
        cmd.add("-a")
        cmd.add("android.intent.action.MAIN")
        cmd.add("-c")
        cmd.add("android.intent.category.LAUNCHER")
        cmd.add("-f")
        cmd.add("0x10000000") // FLAG_ACTIVITY_NEW_TASK
        cmd.add("-n")
        cmd.add(safeComponent)

        var res = runProcess(cmd)
        if (res.exitCode != 0 || res.output.contains("Error", ignoreCase = true) || res.output.contains("Exception")) {
            // Retry via cmd activity start-activity (some OEMs reject --windowingMode on am start)
            val fallbackCmd = mutableListOf("cmd", "activity", "start-activity")
            if (displayId > 0) {
                fallbackCmd.add("--display")
                fallbackCmd.add(displayId.toString())
            } else if (freeformMode) {
                fallbackCmd.add("--windowingMode")
                fallbackCmd.add("5")
            }
            fallbackCmd.add("-n")
            fallbackCmd.add(safeComponent)
            res = runProcess(fallbackCmd)
        }

        // Fallback without --windowingMode flag if am start itself failed on that OEM build
        if (displayId > 0 && (res.exitCode != 0 || res.output.contains("Error", ignoreCase = true))) {
            val plainCmd = listOf(
                "am", "start",
                "--display", displayId.toString(),
                "-a", "android.intent.action.MAIN",
                "-c", "android.intent.category.LAUNCHER",
                "-f", "0x10000000",
                "-n", safeComponent
            )
            res = runProcess(plainCmd)
        }

        // Ensure task fills virtual display or matches requested native freeform bounds
        if (res.exitCode == 0 && right > left && bottom > top) {
            val pkg = safeComponent.substringBefore("/")
            val targetL = if (displayId > 0) 0 else left
            val targetT = if (displayId > 0) 0 else top
            val targetR = if (displayId > 0) (right - left) else right
            val targetB = if (displayId > 0) (bottom - top) else bottom
            val winMode = if (displayId > 0) 1 else 5
            runProcess(
                listOf(
                    "sh", "-c",
                    "TASK=\$(dumpsys activity recents | grep -m1 '$pkg' | sed -n 's/.*id=\\([0-9]*\\).*/\\1/p'); " +
                        "if [ -n \"\$TASK\" ]; then " +
                        "am task set-windowing-mode \$TASK $winMode 2>/dev/null || true; " +
                        "am task resize \$TASK $targetL $targetT $targetR $targetB 2>/dev/null || true; " +
                        "fi"
                )
            )
        }

        return if (res.exitCode == 0) "OK\n${res.output}" else "ERROR(${res.exitCode})\n${res.output}"
    }

    override fun enableFreeformFlags(): String {
        val commands = listOf(
            listOf("settings", "put", "global", "enable_freeform_support", "1"),
            listOf("settings", "put", "global", "force_resizable_activities", "1"),
            listOf("settings", "put", "global", "enable_non_resizable_multi_window", "1"),
            listOf("settings", "put", "global", "development_settings_enabled", "1")
        )
        val out = StringBuilder()
        var allOk = true
        for (c in commands) {
            val res = runProcess(c)
            if (res.exitCode != 0) allOk = false
            out.append(c.drop(3).joinToString("=")).append(": ")
                .append(if (res.exitCode == 0) "OK" else "FAIL(${res.output.trim()})")
                .append("\n")
        }
        return if (allOk) "OK\n$out" else "PARTIAL\n$out"
    }

    override fun getFreeformStatus(): String {
        val freeform = runProcess(listOf("settings", "get", "global", "enable_freeform_support")).output.trim()
        val resizable = runProcess(listOf("settings", "get", "global", "force_resizable_activities")).output.trim()
        val nonResizable = runProcess(listOf("settings", "get", "global", "enable_non_resizable_multi_window")).output.trim()
        return "$freeform|$resizable|$nonResizable"
    }

    override fun whitelistPackage(packageName: String): String {
        val pkg = packageName.trim()
        if (!SAFE_PACKAGE_REGEX.matches(pkg)) {
            return "ERROR: Invalid package"
        }
        val r1 = runProcess(listOf("cmd", "deviceidle", "whitelist", "+$pkg"))
        runProcess(listOf("cmd", "deviceidle", "tempwhitelist", "+$pkg", "86400000"))
        val r2 = runProcess(listOf("appops", "set", pkg, "RUN_ANY_IN_BACKGROUND", "allow"))
        val r3 = runProcess(listOf("appops", "set", pkg, "RUN_IN_BACKGROUND", "allow"))
        runProcess(listOf("appops", "set", pkg, "WAKE_LOCK", "allow"))
        runProcess(listOf("appops", "set", pkg, "START_FOREGROUND", "allow"))
        runProcess(listOf("am", "set-standby-bucket", pkg, "active"))
        runProcess(listOf("cmd", "appops", "set", pkg, "PROJECT_MEDIA", "allow"))
        val ok = r1.exitCode == 0 || r2.exitCode == 0 || r3.exitCode == 0
        return if (ok) "OK: $pkg whitelisted (Doze+AppOps+Standby)" else "ERROR: ${r1.output} ${r2.output}"
    }

    @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
    private fun initInputInjector() {
        try {
            val serviceManagerClass = Class.forName("android.os.ServiceManager")
            val getService = serviceManagerClass.getMethod("getService", String::class.java)
            val inputBinder = getService.invoke(null, "input") as? IBinder ?: return
            val stubClass = Class.forName("android.hardware.input.IInputManager\$Stub")
            val asInterface = stubClass.getMethod("asInterface", IBinder::class.java)
            val mgr = asInterface.invoke(null, inputBinder) ?: return
            iInputManager = mgr

            injectInputEventMethod = try {
                mgr.javaClass.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
            } catch (_: NoSuchMethodException) {
                // Android 13/14+ sometimes adds targetUid parameter or uses InputManagerGlobal
                null
            }

            setDisplayIdMethod = try {
                InputEvent::class.java.getMethod("setDisplayId", Int::class.javaPrimitiveType)
            } catch (_: NoSuchMethodException) {
                null
            }
        } catch (_: Throwable) {
            iInputManager = null
        }
    }

    private fun injectViaBinder(displayId: Int, event: InputEvent): Boolean {
        val mgr = iInputManager ?: return false
        val inject = injectInputEventMethod ?: return false
        return try {
            if (displayId > 0) {
                setDisplayIdMethod?.invoke(event, displayId)
            }
            // INJECT_INPUT_EVENT_MODE_ASYNC = 0
            (inject.invoke(mgr, event, 0) as? Boolean) == true
        } catch (_: Throwable) {
            false
        }
    }

    private data class ProcessResult(val exitCode: Int, val output: String)

    private fun runProcess(args: List<String>): ProcessResult {
        var process: Process? = null
        return try {
            val proc = ProcessBuilder(args).redirectErrorStream(true).start()
            process = proc

            val output = StringBuilder()
            val outputLock = Any()
            // Drain stdout/stderr concurrently. Waiting for EOF before waitFor() made the
            // previous timeout ineffective whenever a shell command stopped responding.
            val readerThread = Thread({
                try {
                    BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                        while (true) {
                            val line = reader.readLine() ?: break
                            synchronized(outputLock) {
                                if (output.length < 8192) {
                                    val remaining = 8192 - output.length
                                    output.append(line.take(remaining))
                                    if (output.length < 8192) output.append('\n')
                                }
                            }
                        }
                    }
                } catch (_: Throwable) {
                    // The process may close its stream while being terminated after a timeout.
                }
            }, "FloatDock-ShellOutput").apply {
                isDaemon = true
                start()
            }

            val finished = proc.waitFor(6, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroy()
                if (!proc.waitFor(250, TimeUnit.MILLISECONDS)) {
                    proc.destroyForcibly()
                }
                readerThread.join(250)
                ProcessResult(-1, "Command timed out after 6 seconds")
            } else {
                readerThread.join(500)
                val captured = synchronized(outputLock) { output.toString().trim() }
                ProcessResult(proc.exitValue(), captured)
            }
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            process?.destroyForcibly()
            ProcessResult(-1, "Command interrupted")
        } catch (t: Throwable) {
            process?.destroyForcibly()
            ProcessResult(-1, t.message ?: "Execution failed")
        }
    }

    companion object {
        private val SAFE_PACKAGE_REGEX = Regex("^[a-zA-Z0-9._]+$")
        private val SAFE_COMPONENT_REGEX = Regex("^[a-zA-Z0-9._]+/[a-zA-Z0-9._\$]+$")
    }
}
