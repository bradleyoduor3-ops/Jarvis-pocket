package com.jarvispocket.commands

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.Settings
import android.os.BatteryManager
import android.os.StatFs
import com.jarvispocket.AppPreferences
import java.text.DateFormat
import java.util.Date

class DeviceCommands(private val context: Context) {
    private var torchOn = false

    fun execute(raw: String): String? {
        val text = raw.trim().lowercase()
        return when {
            text.contains("read notifications") || text.contains("read my notifications") ->
                AppPreferences(context).lastNotification?.let { "$it, Sir." }
                    ?: "I don't have a recent notification to read, Sir."
            text.contains("what time") || text == "time" -> "It is ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())}, Sir."
            text.contains("what date") || text.contains("today's date") -> "Today is ${DateFormat.getDateInstance(DateFormat.FULL).format(Date())}, Sir."
            text.contains("battery") -> {
                val battery = context.getSystemService(BatteryManager::class.java)
                    .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                "Battery is at $battery percent, Sir."
            }
            text.contains("storage") -> {
                val stat = StatFs(context.filesDir.path)
                val free = stat.availableBytes / (1024L * 1024L * 1024L)
                "There are about $free gigabytes free on this storage volume, Sir."
            }
            text.contains("wifi") || text.contains("wi-fi") -> open(Settings.Panel.ACTION_WIFI)
            text.contains("bluetooth") -> open(Settings.ACTION_BLUETOOTH_SETTINGS)
            text.contains("brightness") -> open(Settings.ACTION_DISPLAY_SETTINGS)
            text.contains("flashlight") || text.contains("torch") -> toggleTorch()
            text.startsWith("open ") -> openAppOrUrl(raw.substringAfter("open ").trim())
            text.startsWith("set an alarm") || text.startsWith("wake me") -> {
                val match = Regex("""(?:at\s+)?(\d{1,2})(?::(\d{2}))?\s*(am|pm)?""", RegexOption.IGNORE_CASE)
                    .find(raw.substringAfter("alarm", raw).trim())
                if (match == null) {
                    context.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    "I've opened your alarms, Sir. I couldn't make out a time."
                } else {
                    var hour = match.groupValues[1].toIntOrNull() ?: 8
                    val minute = match.groupValues[2].toIntOrNull() ?: 0
                    when (match.groupValues[3].lowercase()) {
                        "pm" -> if (hour < 12) hour += 12
                        "am" -> if (hour == 12) hour = 0
                    }
                    context.startActivity(Intent(AlarmClock.ACTION_SET_ALARM)
                        .putExtra(AlarmClock.EXTRA_HOUR, hour)
                        .putExtra(AlarmClock.EXTRA_MINUTES, minute)
                        .putExtra(AlarmClock.EXTRA_MESSAGE, "Jarvis Pocket alarm")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    "I've prepared an alarm for ${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}, Sir."
                }
            }
            text.startsWith("set a timer") -> {
                val seconds = Regex("""(\d+)\s*(second|minute|hour)""").find(text)?.let { match ->
                    val amount = match.groupValues[1].toInt()
                    amount * when (match.groupValues[2]) { "hour" -> 3600; "minute" -> 60; else -> 1 }
                }
                if (seconds == null) {
                    context.startActivity(Intent(AlarmClock.ACTION_SET_TIMER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    "I've opened the timer, Sir."
                } else {
                    context.startActivity(Intent(AlarmClock.ACTION_SET_TIMER)
                        .putExtra(AlarmClock.EXTRA_LENGTH, seconds.coerceIn(1, 86_400))
                        .putExtra(AlarmClock.EXTRA_MESSAGE, "Jarvis Pocket timer")
                        .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    "Timer set for $seconds seconds, Sir."
                }
            }
            else -> null
        }
    }

    private fun open(action: String): String {
        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return "Done, Sir."
    }

    private fun openAppOrUrl(target: String): String {
        val url = if (target.contains('.') && !target.contains(' ')) {
            if (target.startsWith("http")) target else "https://$target"
        } else null
        val intent = if (url != null) {
            Intent(Intent.ACTION_VIEW, Uri.parse(url))
        } else {
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            context.packageManager.queryIntentActivities(launcher, 0)
                .firstOrNull { it.loadLabel(context.packageManager).toString().equals(target, ignoreCase = true) }
                ?.activityInfo?.let { Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setClassName(it.packageName, it.name) }
        }
        if (intent != null) {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return "Opening $target, Sir."
        }
        return "I couldn't find an app or website called $target, Sir."
    }

    private fun toggleTorch(): String {
        return try {
            val cameraManager = context.getSystemService(CameraManager::class.java)
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return "This device doesn't report a flashlight, Sir."
            torchOn = !torchOn
            cameraManager.setTorchMode(cameraId, torchOn)
            if (torchOn) "Flashlight on, Sir." else "Flashlight off, Sir."
        } catch (_: SecurityException) {
            "Please grant camera permission before using the flashlight, Sir."
        } catch (_: CameraAccessException) {
            "I couldn't access the flashlight just now, Sir."
        }
    }
}
