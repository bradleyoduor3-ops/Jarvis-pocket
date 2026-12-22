package com.jarvispocket.reminders

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.jarvispocket.R

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("reminders", "Reminders", NotificationManager.IMPORTANCE_HIGH))
        val text = intent.getStringExtra("text") ?: "Your reminder has arrived."
        manager.notify(intent.getIntExtra("id", 1), NotificationCompat.Builder(context, "reminders")
            .setSmallIcon(R.drawable.ic_jarvis).setContentTitle("A note from Jarvis").setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).build())
    }
}
