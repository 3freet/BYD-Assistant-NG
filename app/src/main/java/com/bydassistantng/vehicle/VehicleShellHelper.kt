package com.bydassistantng.vehicle

import android.content.Context
import android.os.Build
import android.os.Looper
import androidx.annotation.Keep
import com.bydassistantng.BuildConfig
import com.bydassistantng.cluster.ClusterScreenCommand
import com.bydassistantng.passenger.PassengerScreenCommand
import kotlinx.coroutines.runBlocking

/**
 * Entry point of a helper *process* that makes the actual HAL call, launched by
 * [ShellHelperVehicleController] through the app's loopback ADB connection:
 *
 *     CLASSPATH=<this app's APK> app_process /system/bin com.bydassistantng.vehicle.VehicleShellHelper <commandId> <value>
 *
 * Why a separate process: the car's HAL guards every device call with `BYDAUTO_*_GET/SET`
 * permissions that are signature-level, so an ordinary app process is refused ("[getInt] permission
 * deny!") however many times it asks, and `pm grant` won't hand them out. The ADB shell identity
 * (uid 2000) *is* accepted — checked on a DiLink head unit with the same read from both identities — which
 * is also how other third-party tools on these head units drive the car without root.
 *
 * Because it's a separate process reachable by anything holding ADB, it re-checks everything itself
 * rather than trusting the app: the command must be in the denylist-filtered registry, its value
 * must be one the registry allows, and the dispatch-time safety gate still runs.
 *
 * `@Keep` because nothing references this class by code, only by name from the shell command line,
 * so a minified build would otherwise strip it.
 */
@Keep
object VehicleShellHelper {
    /** `--serve` keeps the process alive and reads one `<commandId> <value>` per stdin line, so the
     * ~1s JVM + system-context start-up is paid once, not on every command. Without it: one command
     * from the arguments, then exit. */
    @JvmStatic
    fun main(args: Array<String>) {
        if (args.firstOrNull() == "--serve") serve() else runOnce(args)
        // The system context starts non-daemon threads that would otherwise keep this process alive.
        System.exit(0)
    }

    private fun runOnce(args: Array<String>) {
        val result = try {
            detectPlatform()
            execute(args.toList()) { newController() }
        } catch (t: Throwable) {
            VehicleDispatchResult.Failure(VehicleDispatchError.UNKNOWN, t.toString())
        }
        emit(HelperProtocol.encode(result))
    }

    private fun serve() {
        try {
            val controller = newController()
            val seen = detectPlatform()
            // What the helper saw is for the log: it must never be the reason the helper does not start.
            val permissions = runCatching { controller.permissionReport(BuildConfig.APPLICATION_ID) }.getOrNull()
            val native = runCatching { controller.nativeReport() }.getOrNull()
            val peek = runCatching { controller.peekReport(seen.table) }.getOrNull()
            val speed = runCatching { controller.speedReport() }.getOrNull()
            val details = runCatching { CarDiagnostics.describe(seen.readings, seen.properties, seen.table, seen.acRoute, permissions, native, peek, speed) }
                .getOrElse { "diagnostics unavailable: $it" }
            emit(HelperProtocol.ready(seen.platform, VehicleCommandRegistry.unavailable.keys, details))
            val input = System.`in`.bufferedReader()
            // Ends when the app closes its end of the ADB stream (or dies).
            while (true) {
                val line = input.readLine() ?: break
                if (line.isBlank()) continue
                val result = try {
                    execute(line.trim().split(' ')) { controller }
                } catch (t: Throwable) {
                    VehicleDispatchResult.Failure(VehicleDispatchError.UNKNOWN, t.toString())
                }
                emit(HelperProtocol.encode(result))
            }
        } catch (t: Throwable) {
            emit(HelperProtocol.encode(VehicleDispatchResult.Failure(VehicleDispatchError.UNKNOWN, "helper failed: $t")))
        }
    }

    /** What the helper read of the head unit: which platform it is, the car's own table of features and how its climate system is reached. */
    private class Seen(
        val platform: DiLinkPlatform,
        val readings: List<Int?>,
        val properties: Map<String, String>,
        val table: Map<String, Int>?,
        val acRoute: AcRoute,
    )

    /**
     * Reads which platform the car runs, the car's own table of features and how its climate system is reached (this process can
     * always read them), and makes the registry follow them, so that every command here is the one for this car: the car's
     * numbers by name, the A/C through the service or the device the car has, or not offered at all where the car lacks what it
     * needs. The platform only decides how careful to be, and the head unit's properties are read for the log only.
     */
    private fun detectPlatform(): Seen {
        // A car whose numbers cannot be read is a platform that is not recognised, which is how the app has always run.
        val readings = runCatching { PlatformSignature.read() }.getOrElse { PlatformSignature.canaries.map { null } }
        val properties = runCatching { HeadUnitProperties.readAll() }.getOrElse { emptyMap() }
        val platform = PlatformDetector.classify(Build.VERSION.SDK_INT, readings)
        val table = runCatching { CarFeatureTable.read() }.getOrNull()
        // A car whose services cannot be asked keeps the route the A/C commands were verified on.
        val acRoute = runCatching { AcRoute.detect() }.getOrDefault(AcRoute.SERVICE)
        VehicleCommandRegistry.platform = platform
        VehicleCommandRegistry.useAcRoute(acRoute)
        VehicleCommandRegistry.useCarTable(table)
        return Seen(platform, readings, properties, table, acRoute)
    }

    private fun emit(line: String) {
        println(line)
        System.out.flush()
    }

    private fun newController(): ReflectionVehicleController {
        Looper.prepareMainLooper()
        return ReflectionVehicleController(systemContext())
    }

    private fun execute(args: List<String>, controller: () -> ReflectionVehicleController): VehicleDispatchResult {
        // Clears the window, sunroof and sunshade targets left in the car (see [TargetRelease]); it takes no arguments.
        if (args.firstOrNull() == TargetRelease.HELPER_COMMAND) return runBlocking { controller().releaseTargets() }
        // The drive mode command is not a registry entry (the registry's denylist stays as it is): it is answered here.
        if (args.firstOrNull() == DriveModeCommand.NAME) return DriveModeCommand.run(args.drop(1))
        // The passenger screen: "fse <action> ...". Its own command set (see PassengerScreenCommand), not the registry.
        if (args.firstOrNull() == PassengerScreenCommand.NAME) return PassengerScreenCommand.run(args.drop(1))
        // The instrument cluster: "cluster <action> ...", an experimental feature (it turns BYD Maps on and off), and
        // likewise not a registry entry.
        if (args.firstOrNull() == ClusterScreenCommand.NAME) return ClusterScreenCommand.run(args.drop(1))
        // Read-only questions: "query <id>". Only the queries in VehicleQuery exist; nothing else is readable this way.
        if (args.firstOrNull() == "query") {
            val query = args.getOrNull(1)?.let { VehicleQuery.byId(it) } ?: return invalid("unknown query '${args.getOrNull(1)}'")
            return runBlocking { controller().query(query) }
        }
        if (args.size != 2) return invalid("expected <commandId> <value>")
        val command = VehicleCommandRegistry.byId(args[0]) ?: return unavailable(args[0])
        val value = args[1].toIntOrNull() ?: return invalid("value '${args[1]}' is not an integer")
        if (!isAllowedValue(command, value)) return invalid("value $value is not allowed for ${command.id}")

        return try {
            runBlocking { controller().dispatch(command, value) }
        } catch (e: IllegalStateException) {
            // VehicleSafety.assertDispatchAllowed rejecting a blocked domain.
            VehicleDispatchResult.Blocked(e.message ?: "blocked")
        }
    }

    private fun invalid(detail: String) = VehicleDispatchResult.Failure(VehicleDispatchError.INVALID_ARGUMENT, detail)

    /** A command the registry does not have: one this car cannot do (its table lacks a name the command needs), or none at all. */
    private fun unavailable(id: String): VehicleDispatchResult =
        if (VehicleCommandRegistry.isCommand(id)) {
            // The names the car lacks are in the log line (`absent=`, `withheld=`); the user hears no feature names.
            VehicleDispatchResult.Failure(
                VehicleDispatchError.NOT_AVAILABLE_ON_THIS_CAR,
                "This car's software does not have a control for that. Nothing was sent.",
            )
        } else {
            invalid("unknown or blocked command '$id'")
        }

    private fun isAllowedValue(command: VehicleCommand, value: Int): Boolean = when (val parameter = command.parameter) {
        is VehicleParameter.FixedEnum -> value in parameter.options.values
        is VehicleParameter.Range -> value in parameter.min..parameter.max
    }

    /** The HAL classes want a Context; a bare `app_process` has none, so borrow the system one. */
    private fun systemContext(): Context {
        val activityThread = Class.forName("android.app.ActivityThread")
        val thread = activityThread.getMethod("systemMain").invoke(null)
        return activityThread.getMethod("getSystemContext").invoke(thread) as Context
    }
}
