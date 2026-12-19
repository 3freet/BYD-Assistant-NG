package com.bydassistantng.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.bydassistantng.R
import com.bydassistantng.selfstart.SelfStart
import com.bydassistantng.selfstart.StartedBy
import com.bydassistantng.ui.MainActivity
import com.bydassistantng.util.AppLanguage
import com.bydassistantng.util.AppLogger
import com.bydassistantng.util.AppUser

private const val TAG = "StandbyService"
private const val CHANNEL = "standby"
private const val NOTIFICATION_ID = 7001

/**
 * Keeps the app's process going while "Start without BYD's switch" is on, so that the wheel button and the greeting are
 * there after a start. `START_STICKY`: Android starts it again if the process dies. It does no listening of its own.
 */
class StandbyService : Service() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // To the foreground first, whatever follows: a service started this way must get there within seconds.
        if (!toForeground() || !AppUser.isMain() || !SelfStart.isOn(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        val by = intent?.getStringExtra(EXTRA_STARTED_BY)?.let { name -> StartedBy.entries.firstOrNull { it.name == name } }
        SelfStart.onStandby(this, by)
        return START_STICKY
    }

    private fun toForeground(): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL, getString(R.string.standby_channel), NotificationManager.IMPORTANCE_LOW)
            channel.setShowBadge(false)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_assistant)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.standby_text))
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }.onFailure { AppLogger.logError(TAG, "Could not go to the foreground", it) }.isSuccess

    companion object {
        const val EXTRA_STARTED_BY = "started_by"
    }
}
