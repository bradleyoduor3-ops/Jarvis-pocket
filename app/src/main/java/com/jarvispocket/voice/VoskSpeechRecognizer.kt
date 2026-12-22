package com.jarvispocket.voice

import org.vosk.Model
import org.vosk.Recognizer
import org.json.JSONObject
import java.io.File

class VoskSpeechRecognizer {
    private var model: Model? = null
    fun load(modelDirectory: File) {
        model?.close()
        model = Model(modelDirectory.absolutePath)
    }
    fun recognizePcm16(samples: ByteArray): String? {
        val activeModel = model ?: return null
        val recognizer = Recognizer(activeModel, 16_000f)
        return try {
            val complete = recognizer.acceptWaveForm(samples, samples.size)
            val result = if (complete) recognizer.result else recognizer.finalResult
            JSONObject(result).optString("text").takeIf(String::isNotBlank)
        } finally {
            recognizer.close()
        }
    }
    fun close() { model?.close(); model = null }
}
