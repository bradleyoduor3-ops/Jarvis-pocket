package com.jarvispocket.autoreply

import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.service.notification.StatusBarNotification
import com.jarvispocket.AppPreferences
import com.jarvispocket.model.LocalAssistant

class NotificationReplyHandler(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = AppPreferences(appContext)
    private val model = LocalAssistant(appContext)

    fun capture(sbn: StatusBarNotification) {
        val extras = sbn.notification.extras
        val title = extras.getCharSequence("android.title")?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence("android.text")?.toString()?.trim().orEmpty()
        if (preferences.readNotifications && title.isNotBlank() && text.isNotBlank()) {
            preferences.lastNotification = "$title says: $text"
        }
        if (!preferences.autoReply || title.isBlank() || text.isBlank()) return
        if (preferences.autoReplyContacts.none { it.equals(title, ignoreCase = true) }) return
        if (preferences.autoReplyConfirmation) return
        val now = System.currentTimeMillis()
        if (preferences.offline || now - preferences.lastAutoReplyAt(title) < RATE_LIMIT_MILLIS || !hasNetwork()) return
        val action = sbn.notification.actions?.firstOrNull { !it.remoteInputs.isNullOrEmpty() } ?: return
        val remoteInputs = action.remoteInputs ?: return
        val input = remoteInputs.firstOrNull { it.allowFreeFormInput } ?: return

        preferences.setAutoReplyAt(title, now)
        val reply = if (model.isReady()) {
            model.respond("Draft one brief, polite reply to this message. Do not invent personal details. Message: $text")
                .take(MAX_REPLY_CHARS)
        } else {
            "Thanks for your message. I'll get back to you soon."
        }
        val fillIn = Intent()
        val results = Bundle().apply { putCharSequence(input.resultKey, reply) }
        RemoteInput.addResultsToIntent(remoteInputs, fillIn, results)
        action.actionIntent.send(appContext, 0, fillIn)
    }

    private fun hasNetwork(): Boolean {
        val manager = appContext.getSystemService(ConnectivityManager::class.java)
        val network = manager.activeNetwork ?: return false
        return manager.getNetworkCapabilities(network)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    companion object {
        private const val RATE_LIMIT_MILLIS = 15 * 60 * 1000L
        private const val MAX_REPLY_CHARS = 180
    }
}
