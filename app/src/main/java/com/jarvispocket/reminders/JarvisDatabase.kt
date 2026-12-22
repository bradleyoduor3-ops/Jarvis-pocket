package com.jarvispocket.reminders

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

@Dao
interface JarvisDao {
    @Query("SELECT * FROM notes ORDER BY createdAt DESC") fun notes(): Flow<List<Note>>
    @Query("SELECT * FROM notes WHERE createdAt BETWEEN :start AND :end ORDER BY createdAt DESC")
    suspend fun notesBetween(start: Long, end: Long): List<Note>
    @Insert suspend fun addNote(note: Note)
    @Query("SELECT * FROM reminders WHERE done = 0 ORDER BY triggerAt") fun reminders(): Flow<List<Reminder>>
    @Query("SELECT * FROM reminders WHERE done = 0 AND triggerAt BETWEEN :start AND :end ORDER BY triggerAt")
    suspend fun remindersBetween(start: Long, end: Long): List<Reminder>
    @Insert suspend fun addReminder(reminder: Reminder): Long
    @Query("UPDATE reminders SET done = 1 WHERE id = :id") suspend fun completeReminder(id: Long)
}

suspend fun JarvisDao.notesSnapshot(): List<Note> = notes().first()

@Database(entities = [Note::class, Reminder::class], version = 1, exportSchema = false)
abstract class JarvisDatabase : RoomDatabase() {
    abstract fun dao(): JarvisDao
    companion object {
        @Volatile private var instance: JarvisDatabase? = null
        fun get(context: Context): JarvisDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context, JarvisDatabase::class.java, "jarvis.db").build()
                .also { instance = it }
        }
    }
}
