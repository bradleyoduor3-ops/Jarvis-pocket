package com.jarvispocket

import android.content.Context

class AppPreferences(context: Context) {
    private val values = context.getSharedPreferences("jarvis-settings", Context.MODE_PRIVATE)
    var offline: Boolean
        get() = values.getBoolean("offline", false)
        set(value) { values.edit().putBoolean("offline", value).apply() }
    var wakeWord: Boolean
        get() = values.getBoolean("wake_word", false)
        set(value) { values.edit().putBoolean("wake_word", value).apply() }
    var cameraVision: Boolean
        get() = values.getBoolean("camera_vision", false)
        set(value) { values.edit().putBoolean("camera_vision", value).apply() }
    var autoReply: Boolean
        get() = values.getBoolean("auto_reply", false)
        set(value) { values.edit().putBoolean("auto_reply", value).apply() }
    var autoReplyContacts: Set<String>
        get() = values.getStringSet("auto_reply_contacts", emptySet()).orEmpty()
        set(value) { values.edit().putStringSet("auto_reply_contacts", value.toSet()).apply() }
    var readNotifications: Boolean
        get() = values.getBoolean("read_notifications", false)
        set(value) { values.edit().putBoolean("read_notifications", value).apply() }
    var autoReplyConfirmation: Boolean
        get() = values.getBoolean("auto_reply_confirmation", false)
        set(value) { values.edit().putBoolean("auto_reply_confirmation", value).apply() }
    var lastNotification: String?
        get() = values.getString("last_notification", null)
        set(value) { values.edit().putString("last_notification", value).apply() }
    fun lastAutoReplyAt(contact: String): Long = values.getLong("reply_at_${contact.lowercase().hashCode()}", 0L)
    fun setAutoReplyAt(contact: String, at: Long) {
        values.edit().putLong("reply_at_${contact.lowercase().hashCode()}", at).apply()
    }
    var voiceSpeed: Float
        get() = values.getFloat("voice_speed", 1f)
        set(value) { values.edit().putFloat("voice_speed", value).apply() }
    var voskModelPath: String?
        get() = values.getString("vosk_model_path", null)
        set(value) { values.edit().putString("vosk_model_path", value).apply() }
    var weatherCity: String
        get() = values.getString("weather_city", "").orEmpty()
        set(value) { values.edit().putString("weather_city", value.trim()).apply() }
}
