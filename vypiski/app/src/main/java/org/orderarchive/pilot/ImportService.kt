package org.orderarchive.pilot

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ImportService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observer: Job? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val importer = (application as ArchiveApplication).runtime.importer
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(importer.progress.value),
                fgsType
            )
        } catch (_: IllegalStateException) {
            stopSelf(startId)
            return START_NOT_STICKY
        } catch (_: SecurityException) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_CANCEL) {
            importer.cancel()
        }

        observer?.cancel()
        observer = scope.launch {
            importer.initialized.first { it }
            importer.progress.collect { progress ->
                if (!progress.active) {
                    stopSelf(startId)
                } else if (canPostNotifications()) {
                    val manager = getSystemService(NotificationManager::class.java)
                    manager?.notify(NOTIFICATION_ID, buildNotification(progress))
                }
            }
        }
        return START_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        (application as ArchiveApplication).runtime.importer.cancel()
        stopSelf(startId)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Импорт документов",
            NotificationManager.IMPORTANCE_LOW
        )
        manager.createNotificationChannel(channel)
    }

    private fun canPostNotifications(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }

    private fun buildNotification(progress: ImportProgress): Notification {
        val contentText = when {
            progress.status == "inventory" ->
                if (progress.discovered > 0) "Поиск файлов (${progress.discovered})…"
                else "Поиск документов в папке…"
            progress.total > 0 -> buildString {
                append("Обработано ${progress.done} из ${progress.total}")
                if (progress.currentFile.isNotBlank()) {
                    append(" · ")
                    append(progress.currentFile)
                }
            }
            else -> "Добавление и индексация документов"
        }

        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, ArchiveActivity::class.java),
            pendingFlags
        )
        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, ImportService::class.java).setAction(ACTION_CANCEL),
            pendingFlags
        )

        val indeterminate = progress.total <= 0
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(contentText)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(if (indeterminate) 0 else 100, if (indeterminate) 0 else progress.percent, indeterminate)
            .setContentIntent(openIntent)
            .addAction(
                Notification.Action.Builder(
                    null as Icon?,
                    "Остановить",
                    cancelIntent
                ).build()
            )
        return builder.build()
    }

    companion object {
        const val ACTION_CANCEL = "org.orderarchive.pilot.CANCEL_IMPORT"
        const val CHANNEL_ID = "archive-import"
        const val NOTIFICATION_ID = 31
    }
}
