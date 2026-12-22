package com.jarvispocket.service

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.jarvispocket.autoreply.NotificationReplyHandler
import java.util.concurrent.Executors

class JarvisNotificationListener : NotificationListenerService() {
    private lateinit var replyHandler: NotificationReplyHandler
    private val worker = Executors.newSingleThreadExecutor()

    override fun onListenerConnected() {
        super.onListenerConnected()
        replyHandler = NotificationReplyHandler(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (::replyHandler.isInitialized) worker.execute { replyHandler.capture(sbn) }
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }
}
