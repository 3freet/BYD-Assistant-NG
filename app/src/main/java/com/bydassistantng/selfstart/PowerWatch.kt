package com.bydassistantng.selfstart

import android.os.SystemClock
import androidx.annotation.Keep
import com.bydassistantng.util.AccessibilityList
import com.bydassistantng.vehicle.CarFeatureTable
import com.bydassistantng.vehicle.NativeAnswer
import com.bydassistantng.vehicle.NativeAutoservice
import java.io.File
import kotlin.system.exitProcess

/**
 * Runs as its own process of the ADB shell, started by [SelfStart] while "Start without BYD's switch" is on. The head unit
 * kills the apps each time the car is switched off and Android does not bring the start-up service back after that; a shell
 * process is left running. It reads the car's power level once a second and, when the car is switched on, asks the app to
 * start through its provider, which only the shell may call.
 *
 * It writes nothing to the car. It also asks for the app when it was force-stopped (BYD's app switcher does that to an app that
 * is swiped away): see [QuitWatch]. It asks for nothing at a wake while the app's start-up service is not listed.
 *
 * `@Keep` because nothing references this class by code, only by name from the shell command line.
 */
@Keep
object PowerWatch {
    private const val BODYWORK = 1001
    private const val POWER_LEVEL = "Bodywork.BODYWORK_POWER_LEVEL"
    private const val POWER_LEVEL_VERIFIED = 315621418
    private const val POLL_MS = 1_000L

    /** Arguments: the app's package and the version of this watch (the start command compares it). */
    @JvmStatic
    fun main(args: Array<String>) {
        val packageName = args.getOrNull(0) ?: exitProcess(2)
        val version = args.getOrNull(1) ?: exitProcess(2)
        val car = NativeAutoservice.connect()
        if (car == null) {
            println("no car service to read the power level from; nothing to watch")
            exitProcess(1)
        }
        val feature = CarFeatureTable.read()?.get(POWER_LEVEL) ?: POWER_LEVEL_VERIFIED
        fun level(): Int? = runCatching { NativeAnswer.readValue(car.getInt(BODYWORK, feature)) }.getOrNull()
        println("watching the power level (feature $feature, now ${level() ?: "unreadable"}) for $packageName, version $version")
        System.out.flush()
        File(PowerWatchCommand.versionFile(packageName)).writeText(version)

        val watch = WakeWatch()
        val quit = QuitWatch()
        var askAgain = false
        while (true) {
            val power = level()
            val look = watch.tick(SystemClock.elapsedRealtime(), SystemClock.uptimeMillis(), power)
            // The later looks are only needed if the first ask did not work, or what it started is gone again.
            if (look != null && (look == 0 || askAgain || !isRunning(packageName))) {
                askAgain = !ask(packageName)
                System.out.flush()
            }
            val carOn = power != null && power > WakeWatch.POWER_OFF && power <= WakeWatch.POWER_HIGHEST
            if (quit.tick(SystemClock.elapsedRealtime(), carOn, { isRunning(packageName) }, { isListed(packageName) })) {
                askAfterForceStop(packageName)
                System.out.flush()
            }
            Thread.sleep(POLL_MS)
        }
    }

    /** Asks the app to start. False when it should be asked again. */
    private fun ask(packageName: String): Boolean {
        if (!isListed(packageName)) {
            // Uninstalled: there is nothing left to watch for.
            if (run("pm", "path", packageName).isBlank()) exitProcess(0)
            println("the car is on, but the start-up service is not listed: leaving it to the force-stop look")
            return true
        }
        val answer = callProvider(packageName, null)
        println("the car is on: asked the app to start: $answer")
        return "started=true" in answer
    }

    /** The app is gone and its start-up service is not listed: it was force-stopped. Asks it to start again. */
    private fun askAfterForceStop(packageName: String) {
        if (run("pm", "path", packageName).isBlank()) exitProcess(0)
        println("the app was force-stopped: asked it to start: ${callProvider(packageName, SelfStart.ARG_FORCE_STOP)}")
    }

    private fun callProvider(packageName: String, arg: String?): String {
        val command = mutableListOf(
            "content", "call", "--user", "0",
            "--uri", "content://$packageName${SelfStart.PROVIDER_SUFFIX}",
            "--method", SelfStart.METHOD_START,
        )
        if (arg != null) command += listOf("--arg", arg)
        return run(*command.toTypedArray()).trim()
    }

    private fun isListed(packageName: String): Boolean {
        val listed = run("settings", "get", "secure", "enabled_accessibility_services").trim()
        return AccessibilityList.contains(listed, packageName, SelfStart.SERVICE_CLASS)
    }

    private fun isRunning(packageName: String): Boolean = run("pidof", packageName).isNotBlank()

    private fun run(vararg command: String): String = runCatching {
        val process = ProcessBuilder(*command).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        process.waitFor()
        output
    }.getOrElse { "" }
}
