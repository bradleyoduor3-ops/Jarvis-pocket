package com.jarvispocket.vision

import android.app.ActivityManager
import android.content.Context
import com.jarvispocket.AppPreferences

class VisionCoordinator(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = AppPreferences(appContext)

    fun availabilityMessage(): String? {
        if (!preferences.cameraVision) return "Camera vision is turned off in Settings, Sir."
        if (appContext.getSharedPreferences("jarvis-settings", Context.MODE_PRIVATE)
                .getString("vision_model_uri", null).isNullOrBlank()
        ) {
            return "Please choose a vision model in Settings first, Sir."
        }
        val memory = ActivityManager.MemoryInfo()
        appContext.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        if (memory.availMem < MIN_FREE_MEMORY_BYTES) {
            return "Memory is a little tight for vision right now, Sir. Close a few apps and try again."
        }
        return "The selected vision model cannot be run yet because image inference is not enabled in this build, Sir."
    }

    companion object {
        private const val MIN_FREE_MEMORY_BYTES = 256L * 1024L * 1024L
    }
}
