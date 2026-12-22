package com.jarvispocket.commands

import android.content.Context
import com.jarvispocket.reminders.JarvisDao
import com.jarvispocket.reminders.Note
import com.jarvispocket.reminders.Reminder
import com.jarvispocket.reminders.ReminderScheduler
import com.jarvispocket.reminders.notesSnapshot
import com.jarvispocket.weather.WeatherRepository
import com.jarvispocket.vision.VisionCoordinator
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class AssistantCommandHandler(context: Context, private val dao: JarvisDao) {
    private val deviceCommands = DeviceCommands(context)
    private val appContext = context.applicationContext
    private val weather = WeatherRepository(context)

    suspend fun handle(raw: String): String? {
        val command = raw.trim()
        val normalized = command.lowercase()
        if (normalized.contains("what am i holding") || normalized.contains("what is in my hand")) {
            return VisionCoordinator(appContext).availabilityMessage()
        }
        if (normalized == "take a note" || normalized == "make a note") {
            return "Of course, Sir. What would you like me to note?"
        }
        val noteText = when {
            normalized.startsWith("take a note ") -> command.substringAfter("take a note ", "")
            normalized.startsWith("make a note ") -> command.substringAfter("make a note ", "")
            normalized.startsWith("note that ") -> command.substringAfter("note that ", "")
            else -> null
        }?.trim()
        if (!noteText.isNullOrBlank()) {
            dao.addNote(Note(text = noteText))
            return "Noted, Sir. I shall keep it safe."
        }
        if (normalized.contains("read my notes") || normalized == "show my notes") {
            val notes = dao.notesSnapshot()
            return if (notes.isEmpty()) "There are no notes yet, Sir."
            else "Your latest notes: ${notes.take(5).joinToString(". ") { it.text }}, Sir."
        }
        if (normalized.contains("daily briefing") || normalized.contains("morning briefing")) {
            val now = LocalDate.now().atStartOfDay(ZoneId.systemDefault())
            val reminders = dao.remindersBetween(
                now.toInstant().toEpochMilli(),
                now.plusDays(1).toInstant().toEpochMilli()
            )
            val notes = dao.notesBetween(now.toInstant().toEpochMilli(), now.plusDays(1).toInstant().toEpochMilli())
            val weatherText = weather.cachedSummary()?.let { " Weather: $it." } ?: ""
            val reminderText = if (reminders.isEmpty()) "No reminders are due today."
                else "Today's reminders: ${reminders.joinToString(". ") { it.text }}."
            val noteText = if (notes.isEmpty()) "No new notes today."
                else "Today's notes: ${notes.take(3).joinToString(". ") { it.text }}."
            return "Good morning, Sir.$weatherText $reminderText $noteText"
        }
        parseReminder(command)?.let { (text, at) ->
            val id = dao.addReminder(Reminder(text = text, triggerAt = at))
            ReminderScheduler.schedule(appContext, id.toInt(), at, text)
            return "Reminder set for ${LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(at), ZoneId.systemDefault())}, Sir."
        }
        if (normalized.startsWith("remind me")) return "Tell me a time and what to remind you about, Sir."
        return deviceCommands.execute(command)
    }

    private fun parseReminder(raw: String): Pair<String, Long>? {
        val relative = Regex("""remind me in (\d+)\s*(minute|minutes|hour|hours)\s+to\s+(.+)""", RegexOption.IGNORE_CASE)
            .find(raw)
        if (relative != null) {
            val amount = relative.groupValues[1].toLong()
            val multiplier = if (relative.groupValues[2].startsWith("hour", true)) 3_600_000L else 60_000L
            return relative.groupValues[3].trim() to (System.currentTimeMillis() + amount * multiplier)
        }
        val atTime = Regex("""remind me at\s+([\w: ]+?)\s+to\s+(.+)""", RegexOption.IGNORE_CASE).find(raw) ?: return null
        val hourText = atTime.groupValues[1].trim().lowercase()
        val hour = hourText.toIntOrNull() ?: WORD_HOURS[hourText] ?: return null
        if (hour !in 0..23) return null
        val time = LocalTime.of(hour, 0)
        var dateTime = LocalDateTime.now().with(time)
        if (!dateTime.isAfter(LocalDateTime.now())) dateTime = dateTime.plusDays(1)
        return atTime.groupValues[2].trim() to dateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    companion object {
        private val WORD_HOURS = mapOf(
            "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6,
            "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12
        )
    }
}
