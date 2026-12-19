package com.bydassistantng.util

import android.content.Context
import android.provider.Settings

/**
 * The colon-separated list of accessibility services Android keeps in `enabled_accessibility_services`. The head unit has no
 * screen for it, so the app edits it itself (it needs WRITE_SECURE_SETTINGS for that). Other apps' entries are left exactly as
 * they are written, and every writer in this app holds this object's lock, so that one change cannot undo another.
 */
internal object AccessibilityList {

    /** Whether [list] names the service, in the long or the short form of its class name. */
    fun contains(list: String, packageName: String, className: String): Boolean =
        entries(list).any { names(it, packageName, className) }

    /** [list] with the service named once, at the end. */
    fun with(list: String, packageName: String, className: String): String =
        (entries(list).filterNot { names(it, packageName, className) } + "$packageName/$className").joinToString(":")

    /** [list] without the service, the other entries in their order. */
    fun without(list: String, packageName: String, className: String): String =
        entries(list).filterNot { names(it, packageName, className) }.joinToString(":")

    private fun entries(list: String): List<String> = list.split(':').filter { it.isNotBlank() }

    /** As Android reads an entry (`ComponentName.unflattenFromString`): `pkg/.Name` means `pkg/pkg.Name`. */
    private fun names(entry: String, packageName: String, className: String): Boolean {
        val slash = entry.indexOf('/')
        if (slash < 0 || slash + 1 >= entry.length) return false
        val entryPackage = entry.substring(0, slash)
        val entryClass = entry.substring(slash + 1).let { if (it.startsWith(".")) entryPackage + it else it }
        return entryPackage == packageName && entryClass == className
    }

    @Synchronized
    fun isListed(context: Context, className: String): Boolean = contains(read(context), context.packageName, className)

    /** Adds our service if it is not there, and switches accessibility on (never off). False when it could not be written. */
    @Synchronized
    fun add(context: Context, className: String): Boolean = runCatching {
        val current = read(context)
        val ok = contains(current, context.packageName, className) || write(context, with(current, context.packageName, className))
        ok && Settings.Secure.putInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
    }.onFailure { AppLogger.logError("AccessibilityList", "Could not add a service to the enabled list", it) }.getOrDefault(false)

    /** Takes our service out, leaving the others as they are. False when it could not be written. */
    @Synchronized
    fun remove(context: Context, className: String): Boolean = runCatching {
        val current = read(context)
        !contains(current, context.packageName, className) || write(context, without(current, context.packageName, className))
    }.onFailure { AppLogger.logError("AccessibilityList", "Could not take a service out of the enabled list", it) }.getOrDefault(false)

    private fun read(context: Context): String =
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()

    private fun write(context: Context, list: String): Boolean =
        Settings.Secure.putString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, list)
}
