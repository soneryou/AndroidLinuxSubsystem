// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.core.runtime

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

/**
 * Foreground Service keeping active VM lifecycle sessions and verified image downloads alive.
 * Releases WakeLocks deterministically on stop/destroy.
 */
class VmForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                releaseWakeLock()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START_DOWNLOAD -> {
                val label = intent.getStringExtra(EXTRA_LABEL) ?: "Linux image"
                startForeground(NOTIFICATION_ID, buildNotification("Downloading $label", "Verifying over HTTPS"))
                acquireWakeLock(timeoutMs = 30 * 60 * 1000L)
            }
            ACTION_START_VM -> {
                val label = intent.getStringExtra(EXTRA_LABEL) ?: "Linux Environment"
                startForeground(NOTIFICATION_ID, buildNotification("Running: $label", "PRoot userspace on shared Android kernel"))
                acquireWakeLock(timeoutMs = 60 * 60 * 1000L)
            }
            else -> {
                startForeground(NOTIFICATION_ID, buildNotification("Android Linux Subsystem", "Ready"))
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        releaseWakeLock()
        super.onDestroy()
    }

    private fun acquireWakeLock(timeoutMs: Long) {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(PowerManager::class.java) ?: return
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AndroidLinuxSubsystem:VmLifecycle").apply {
            setReferenceCounted(false)
            acquire(timeoutMs)
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    private fun buildNotification(title: String, content: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_VM)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(content)
            .setOngoing(true)
            .setContentIntent(pi)
            .build()
    }

    companion object {
        const val CHANNEL_VM = "als_vm_lifecycle"
        const val CHANNEL_DOWNLOADS = "als_downloads"
        const val NOTIFICATION_ID = 4102

        const val ACTION_START_VM = "org.androidlinux.subsystem.START_VM"
        const val ACTION_START_DOWNLOAD = "org.androidlinux.subsystem.START_DOWNLOAD"
        const val ACTION_STOP = "org.androidlinux.subsystem.STOP"
        const val EXTRA_LABEL = "extra_label"

        fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_VM,
                    context.getString(R.string.notification_channel_vm_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = context.getString(R.string.notification_channel_vm_desc)
                },
            )
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_DOWNLOADS,
                    context.getString(R.string.notification_channel_download_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = context.getString(R.string.notification_channel_download_desc)
                },
            )
        }

        fun startForEnvironment(context: Context, label: String) {
            val intent = Intent(context, VmForegroundService::class.java).apply {
                action = ACTION_START_VM
                putExtra(EXTRA_LABEL, label)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun startForDownload(context: Context, label: String) {
            val intent = Intent(context, VmForegroundService::class.java).apply {
                action = ACTION_START_DOWNLOAD
                putExtra(EXTRA_LABEL, label)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, VmForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}
