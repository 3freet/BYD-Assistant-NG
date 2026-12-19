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
 * It does nothing else: it writes nothing to the car, and asks for nothing while the app's start-up service is not listed
 * (the option is off, or the app was force-stopped).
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
        var askAgain = false
        while (true) {
            val look = watch.tick(SystemClock.elapsedRealtime(), SystemClock.uptimeMillis(), level())
            // The later looks are only needed if the first ask did not work, or what it started is gone again.
            if (look != null && (look == 0 || askAgain || !isRunning(packageName))) {
                askAgain = !ask(packageName)
                System.out.flush()
            }
            Thread.sleep(POLL_MS)
        }
    }

    /** Asks the app to start. False when it should be asked again. */
    private fun ask(packageName: String): Boolean {
        val listed = run("settings", "get", "secure", "enabled_accessibility_services").trim()
        if (!AccessibilityList.contains(listed, packageName, SelfStart.SERVICE_CLASS)) {
            // Uninstalled: there is nothing left to watch for.
            if (run("pm", "path", packageName).isBlank()) exitProcess(0)
            println("the car is on, but the start-up service is not listed: not starting the app")
            return true
        }
        val answer = run(
            "content", "call", "--user", "0",
            "--uri", "content://$packageName${SelfStart.PROVIDER_SUFFIX}",
            "--method", SelfStart.METHOD_START,
        ).trim()
        println("the car is on: asked the app to start: $answer")
        return "started=true" in answer
    }

    private fun isRunning(packageName: String): Boolean = run("pidof", packageName).isNotBlank()

    private fun run(vararg command: String): String = runCatching {
        val process = ProcessBuilder(*command).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        process.waitFor()
        output
    }.getOrElse { "" }
}
