package com.bydassistantng.selfstart

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.bydassistantng.BuildConfig
import com.bydassistantng.service.BootEntryPoint
import com.bydassistantng.service.StandbyService
import com.bydassistantng.util.AccessibilityList
import com.bydassistantng.util.AdbHelper
import com.bydassistantng.util.AppLogger
import com.bydassistantng.util.WheelKeys
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val TAG = "SelfStart"
private const val PREFS = "self_start"
private const val KEY_ON = "on"
private const val KEY_BOOT_COUNT = "boot_count"
private const val KEY_ALLOWLISTED_HERE = "allowlisted_here"
private const val ADB_TIMEOUT_MS = 20_000L

// Just after a wake the loopback ADB connection can answer with nothing, so the watch is tried a few times.
private val WATCH_TRIES_AFTER_MS = longArrayOf(0, 5_000, 15_000, 45_000)

/** The ADB shell's uid (`Process.SHELL_UID`, which older Android does not name). */
private const val SHELL_UID = 2000

/** A watch seen running this recently is not looked for again. */
private const val WATCH_SEEN_MS = 30_000L

/** What started the standby service. */
enum class StartedBy {
    /** Android bound the start-up service: the head unit started, the app was updated, or it was just switched on. */
    SYSTEM,

    /** The power watch saw the car switched on. */
    CAR_ON,

    /** The power watch saw the app gone with its entries: it was force-stopped. Not a wake, so the greeting is not told. */
    FORCE_STOP,
    ;

    companion object {
        /** What the provider was asked with: [SelfStart.ARG_FORCE_STOP] after a force-stop, otherwise the car being on. */
        fun forArgument(arg: String?): StartedBy = if (arg == SelfStart.ARG_FORCE_STOP) FORCE_STOP else CAR_ON
    }
}

/**
 * "Start without BYD's switch": starts the app although the head unit's auto-start screen ("Disable background Apps") blocks
 * it. Off unless the driver switches it on.
 *
 * - [com.bydassistantng.service.SelfStartService], an accessibility service that does nothing, is put in Android's list, so
 *   Android binds it after a boot and after an update and the app starts with it.
 * - The head unit kills apps when the car is switched off and Android does not bind the service again, so a [PowerWatch]
 *   process of the ADB shell asks [com.bydassistantng.service.SelfStartProvider] to start the app when the car is on again.
 * - BYD's app switcher force-stops an app that is swiped away, which also drops its accessibility entries; the watch sees
 *   the app gone and asks again ([QuitWatch]). The app puts its entries back as it starts.
 */
object SelfStart {
    /** The start-up accessibility service, as its entry in Android's list names it. */
    const val SERVICE_CLASS = "com.bydassistantng.service.SelfStartService"

    /** The provider's authority is the package name with this after it (see the manifest). */
    const val PROVIDER_SUFFIX = ".selfstart"
    const val METHOD_START = "start"

    /** What the watch passes to the provider after a force-stop (nothing at a wake). */
    const val ARG_FORCE_STOP = "force_stop"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val watchLock = Mutex()

    // When the watch was last seen running by this process (elapsedRealtime), 0 before.
    @Volatile private var watchSeenAt = 0L

    fun isOn(context: Context): Boolean = prefs(context).getBoolean(KEY_ON, false)

    /**
     * Switched on and in Android's list. Whether Android has the service bound just now is not asked: the ignition-off kill
     * leaves it unbound, and then the power watch is what starts the app.
     */
    fun isInPlace(context: Context): Boolean = isOn(context) && AccessibilityList.isListed(context, SERVICE_CLASS)

    /**
     * Switches it on: the permission to change secure settings (once, over ADB), the battery-saving allowlist and the power
     * watch, then the service's entry. False when one of them failed, almost always because ADB cannot be reached; nothing
     * is left switched on then.
     */
    suspend fun enable(context: Context): Boolean {
        val permission = Manifest.permission.WRITE_SECURE_SETTINGS
        if (context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) AdbHelper.requestPermission(context, permission)
        if (context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) return false
        // Noted before anything changes, so that switching off takes the app off the allowlist only if it was put there here.
        val ours = !isAllowedInBackground(context)
        prefs(context).edit { putBoolean(KEY_ALLOWLISTED_HERE, ours) }
        // The watch first: without it only a restart of the head unit would start the app, not the car being switched on.
        if (!startWatch(context)) {
            disable(context)
            return false
        }
        // Before the entry: the service asks whether it is on as soon as Android binds it. The boot count is noted so that
        // that first bind is not taken for a restart of the head unit.
        val bootCount = bootCount(context)
        prefs(context).edit { putBoolean(KEY_ON, true).putInt(KEY_BOOT_COUNT, bootCount) }
        if (!AccessibilityList.add(context, SERVICE_CLASS)) {
            disable(context)
            return false
        }
        AppLogger.log(TAG, "Start without BYD's switch: on")
        return true
    }

    /** Switches it off: our entry only, the standby service, the watch and, if it was put there here, the allowlist. */
    suspend fun disable(context: Context) {
        prefs(context).edit { putBoolean(KEY_ON, false) }
        AccessibilityList.remove(context, SERVICE_CLASS)
        context.stopService(Intent(context, StandbyService::class.java))
        var command = PowerWatchCommand.stop(context.packageName)
        if (prefs(context).getBoolean(KEY_ALLOWLISTED_HERE, false)) command += "; ${PowerWatchCommand.stopAllowingInBackground(context.packageName)}"
        val done = AdbHelper.shell(context, command, ADB_TIMEOUT_MS)
        AppLogger.log(TAG, "Start without BYD's switch: off" + if (done) "" else " (ADB not reached: the watch runs on but asks for nothing)")
    }

    /**
     * At each start of the app with it on: puts a dropped entry back (a force-stop removes it) and makes sure the watch runs
     * (a restart of the head unit ends it).
     */
    fun resume(context: Context) {
        if (!isOn(context)) return
        if (!AccessibilityList.isListed(context, SERVICE_CLASS)) {
            val back = AccessibilityList.add(context, SERVICE_CLASS)
            AppLogger.log(TAG, if (back) "The start-up service had dropped out of the list: put back" else "Could not put the start-up service back")
        }
        keepWatch(context.applicationContext)
    }

    /** Starts the standby service; false when Android would not let it start from where the app is. */
    fun startStandby(context: Context, by: StartedBy): Boolean = runCatching {
        ContextCompat.startForegroundService(context, Intent(context, StandbyService::class.java).putExtra(StandbyService.EXTRA_STARTED_BY, by.name))
    }.onFailure { AppLogger.logError(TAG, "Android refused to start the standby service", it) }.isSuccess

    /** What the standby service does each time it is started. [by] is null when Android restarted it by itself. */
    fun onStandby(context: Context, by: StartedBy?) {
        val restarted = headUnitRestarted(context)
        AppLogger.log(TAG, "Standby started (${by ?: "again by Android"}${if (restarted) ", the head unit restarted" else ""})")
        if (by == StartedBy.CAR_ON || restarted) carCameOn(context) else keepWatch(context.applicationContext)
    }

    /** The car was switched on (or the head unit started up): what a wake broadcast does, for when BYD keeps those back. */
    fun carCameOn(context: Context) {
        val app = context.applicationContext
        runCatching { EntryPointAccessors.fromApplication(app, BootEntryPoint::class.java).greeting().onWake() }
            .onFailure { AppLogger.logError(TAG, "Could not tell the greeting that the car is on", it) }
        // Off the main thread: it may wait a few seconds to see whether the wheel button's service binds by itself.
        Thread { WheelKeys.ensureServiceRunning(app, atWake = true) }.start()
        keepWatch(app)
    }

    /** Only the ADB shell may ask the provider to start the app. */
    internal fun isAllowedCaller(uid: Int): Boolean = uid == SHELL_UID

    private fun keepWatch(context: Context) {
        scope.launch {
            watchLock.withLock {
                // The app's start and the standby service's start ask at the same moment: one look is enough.
                if (watchSeenAt != 0L && SystemClock.elapsedRealtime() - watchSeenAt < WATCH_SEEN_MS) return@withLock
                for (wait in WATCH_TRIES_AFTER_MS) {
                    delay(wait)
                    // Not after a refusal of the car's "Allow USB debugging?" prompt: that would put it up again by itself.
                    if (!isOn(context) || AdbHelper.isRefused) return@withLock
                    if (startWatch(context)) {
                        watchSeenAt = SystemClock.elapsedRealtime()
                        return@withLock
                    }
                }
                AppLogger.log(TAG, "The power watch could not be started: the car being switched on will not start the app until it is")
            }
        }
    }

    private suspend fun startWatch(context: Context): Boolean {
        var command = PowerWatchCommand.start(context.applicationInfo.sourceDir, context.packageName, watchVersion(context))
        // Without the allowlist, Android 12 and later refuse the standby service when the watch asks for the app.
        if (!isAllowedInBackground(context)) command = "${PowerWatchCommand.allowInBackground(context.packageName)}; $command"
        val output = AdbHelper.output(context, command, ADB_TIMEOUT_MS) ?: return false
        AppLogger.log(TAG, "Power watch: ${output.trim().replace('\n', ' ')}")
        return PowerWatchCommand.RUNNING in output
    }

    /** Any install or update gives a new one, so that the watch is replaced by the new code. */
    private fun watchVersion(context: Context): String {
        val updated = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime }.getOrDefault(0L)
        return "${BuildConfig.VERSION_CODE}.$updated"
    }

    /** Whether the head unit started since the last time this was asked (by Android's count of its starts). */
    private fun headUnitRestarted(context: Context): Boolean {
        val now = bootCount(context)
        val before = prefs(context).getInt(KEY_BOOT_COUNT, now)
        if (now != before) prefs(context).edit { putInt(KEY_BOOT_COUNT, now) }
        return now != before
    }

    private fun bootCount(context: Context): Int = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)

    private fun isAllowedInBackground(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
