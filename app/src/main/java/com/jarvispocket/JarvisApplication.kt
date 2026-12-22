package com.jarvispocket

import android.app.Application
import com.jarvispocket.reminders.JarvisDatabase

class JarvisApplication : Application() {
    val database by lazy { JarvisDatabase.get(this) }
}
