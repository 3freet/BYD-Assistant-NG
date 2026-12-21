package com.bydassistantng.service

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import com.bydassistantng.selfstart.SelfStart
import com.bydassistantng.selfstart.StartedBy
import com.bydassistantng.util.AppLogger
import com.bydassistantng.util.AppUser

private const val TAG = "SelfStartProvider"

/**
 * Where the power watch asks for the app after the car is switched on or after it was force-stopped (see [SelfStart]). A call
 * on a content provider starts the app even while BYD's switch keeps its broadcasts back. It answers only the ADB shell, and
 * only while "Start without BYD's switch" is on; it holds no data.
 */
class SelfStartProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (!SelfStart.isAllowedCaller(Binder.getCallingUid())) throw SecurityException("shell only")
        val context = context ?: return null
        if (method != SelfStart.METHOD_START || !AppUser.isMain() || !SelfStart.isOn(context)) return null
        val by = StartedBy.forArgument(arg)
        AppLogger.log(TAG, if (by == StartedBy.FORCE_STOP) "The power watch says the app was force-stopped" else "The power watch says the car is on")
        // Starting the app's process has already put its entries back (see AssistantApp); the service keeps the process going.
        if (!SelfStart.startStandby(context, by) && by == StartedBy.CAR_ON) {
            // Android would not let the service start from here: the same work is done without it.
            Handler(Looper.getMainLooper()).post { SelfStart.carCameOn(context) }
        }
        return Bundle().apply { putBoolean("started", true) }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
