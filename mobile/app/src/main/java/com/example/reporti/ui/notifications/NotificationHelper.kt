package com.example.reporti.ui.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import com.example.reporti.MainActivity
import com.example.reporti.R

object NotificationHelper {
    const val CHANNEL_ID = "report_reopen_channel"
    const val CHANNEL_NAME = "Réouverture de signalements"
    const val EXTRA_REPORT_ID = "extra_report_id"
    const val ACTION_OPEN_REPORT = "com.example.reporti.ACTION_OPEN_REPORT"

    fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifications lors de la réouverture ou mise à jour d'un signalement"
            }
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    /**
     * Crée et affiche une notification de réouverture de signalement.
     * Utilise un Intent explicite ciblant MainActivity avec l'ID du signalement transmis en extra.
     */
    fun sendReopenNotification(
        context: Context,
        reportId: Long,
        title: String = "Signalement rouvert",
        message: String = "Le signalement #$reportId a été rouvert suite à votre contestation."
    ) {
        createNotificationChannel(context)

        // Verifier la permission POST_NOTIFICATIONS sur Android 13+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        // Intent explicite ciblant la classe MainActivity
        val intent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_REPORT
            putExtra(EXTRA_REPORT_ID, reportId)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        // PendingIntent encapsulant l'Intent explicite
        val pendingIntent = PendingIntent.getActivity(
            context,
            reportId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notifications)
            .setContentTitle(title)
            .setContentText(message)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(reportId.toInt(), notification)
    }
}
