package com.example.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.domain.DeadlineStatus
import com.example.domain.LedgerCalculator
import com.example.domain.SectionLedgerSummary

object ReminderNotificationHelper {

    private const val CHANNEL_ID = "flatsplit_bill_deadlines"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Bill Deadlines & Reminders",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Alerts for upcoming and overdue flat bill due dates."
            }
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun notifyUpcomingOrOverdueBills(
        context: Context,
        sectionSummaries: List<SectionLedgerSummary>,
    ): Int {
        ensureChannel(context)
        val urgent = sectionSummaries.filter {
            !it.section.archived && (it.deadlineStatus == DeadlineStatus.OVERDUE || it.deadlineStatus == DeadlineStatus.DUE_SOON)
        }
        if (urgent.isEmpty()) return 0
        if (!hasNotificationPermission(context)) return urgent.size

        val names = urgent.joinToString(", ") { "${it.section.name} (${it.deadlineStatus.label})" }
        val totalStr = LedgerCalculator.formatInr(urgent.sumOf { it.totalSpentPaise })
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("${urgent.size} Flat Bill Reminder${if (urgent.size > 1) "s" else ""}")
            .setContentText("$names • Tracked spend $totalStr")
            .setStyle(NotificationCompat.BigTextStyle().bigText("$names\nOpen FlatSplit Sections to record payment or update due dates."))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(context).notify(1001, notification)
        return urgent.size
    }
}
