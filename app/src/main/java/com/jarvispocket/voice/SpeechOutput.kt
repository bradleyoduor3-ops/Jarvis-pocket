package com.jarvispocket.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

class SpeechOutput(context: Context) : TextToSpeech.OnInitListener {
    private val tts = TextToSpeech(context.applicationContext, this)
    @Volatile private var ready = false
    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (ready) tts.language = Locale.UK
    }
    fun speak(text: String, speed: Float = 1f) {
        if (!ready) return
        tts.setSpeechRate(speed.coerceIn(0.7f, 1.3f))
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis-${System.nanoTime()}")
    }
    fun shutdown() = tts.shutdown()
}
