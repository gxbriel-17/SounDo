package com.gxbriel.soundo.backend

import android.app.Notification
import android.app.PendingIntent
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.gxbriel.soundo.MainActivity
import com.gxbriel.soundo.R

class DownloadService : Service() {

    companion object {
        private const val CHANNEL_ID = "soundcloud_download_channel"
        private const val NOTIF_ID = 1001
        private const val ACTION_START = "com.gxbriel.soundo.download.START"
        private const val ACTION_PROGRESS = "com.gxbriel.soundo.download.PROGRESS"
        private const val ACTION_STOP = "com.gxbriel.soundo.download.STOP"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_TEXT = "text"
        private const val EXTRA_PERCENT = "percent"

        fun beginWork(context: Context, title: String) {
            runCatching {
                val intent = Intent(context, DownloadService::class.java).setAction(ACTION_START)
                    .putExtra(EXTRA_TITLE, title).putExtra(EXTRA_TEXT, context.getString(R.string.progress_preparing))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }.onFailure {
                AppLogger.w("DownloadService", "beginWork failed: ${it.message}")
            }
        }

        fun updateWork(context: Context, title: String, text: String, percent: Int? = null) {
            runCatching {
                context.startService(Intent(context, DownloadService::class.java).setAction(ACTION_PROGRESS)
                    .putExtra(EXTRA_TITLE, title).putExtra(EXTRA_TEXT, text)
                    .putExtra(EXTRA_PERCENT, percent ?: Int.MIN_VALUE))
            }.onFailure {
                AppLogger.w("DownloadService", "updateWork failed: ${it.message}")
            }
        }

        fun endWork(context: Context) {
            runCatching {
                context.startService(Intent(context, DownloadService::class.java).setAction(ACTION_STOP))
            }.onFailure {
                AppLogger.w("DownloadService", "endWork failed: ${it.message}")
            }
        }
    }

    private var foregroundStarted = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        runCatching {
            when (intent?.action) {
                ACTION_START -> {
                    val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { getString(R.string.download_tab) }
                    val notification = createNotification(title, intent.getStringExtra(EXTRA_TEXT).orEmpty().ifBlank { getString(R.string.progress_preparing) }, -1)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                    } else {
                        startForeground(NOTIF_ID, notification)
                    }
                    foregroundStarted = true
                    AppLogger.i("DownloadService", "DOWNLOAD_FOREGROUND_START startId=$startId")
                }
                ACTION_PROGRESS -> if (foregroundStarted) {
                    updateProgress(intent.getStringExtra(EXTRA_TITLE).orEmpty(), intent.getStringExtra(EXTRA_TEXT).orEmpty(), intent.getIntExtra(EXTRA_PERCENT, Int.MIN_VALUE).takeUnless { it == Int.MIN_VALUE })
                }
                ACTION_STOP -> shutdownForeground(startId)
            }
        }.onFailure {
            AppLogger.e("DownloadService", "onStartCommand error: ${it.message}", it)
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTimeout(startId: Int, fgsType: Int) {
        AppLogger.w("DownloadService", "DOWNLOAD_FOREGROUND_TIMEOUT startId=$startId type=$fgsType")
        shutdownForeground(startId)
        super.onTimeout(startId, fgsType)
    }

    override fun onDestroy() {
        AppLogger.i("DownloadService", "DOWNLOAD_SERVICE_DESTROYED")
        super.onDestroy()
    }

    fun updateProgress(title: String, text: String, percent: Int? = null) {
        val notifManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notifManager.notify(NOTIF_ID, createNotification(title, text, percent))
    }

    private fun shutdownForeground(startId: Int) {
        if (foregroundStarted) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            foregroundStarted = false
            AppLogger.i("DownloadService", "DOWNLOAD_FOREGROUND_STOP")
        }
        stopSelf(startId)
        AppLogger.i("DownloadService", "DOWNLOAD_SERVICE_STOP_SELF startId=$startId")
    }

    private fun createNotification(title: String, text: String, percent: Int? = null): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            NOTIF_ID,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openApp)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        if (percent != null && percent in 0..100) {
            builder.setProgress(100, percent, false)
        } else if (percent == -1) {
            builder.setProgress(100, 0, true)
        }

        return builder.build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.download_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.download_notification_channel_description)
            }
            val notifManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notifManager.createNotificationChannel(channel)
        }
    }
}
