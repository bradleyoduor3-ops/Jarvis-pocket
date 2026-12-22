package com.jarvispocket.model

import android.content.Context
import java.io.File

class LocalAssistant(context: Context) {
    private val modelFile = File(context.filesDir, "assistant.gguf")
    private var loaded = false

    fun importModel(source: File) {
        source.copyTo(modelFile, overwrite = true)
        loaded = false
    }

    fun respond(userText: String, onToken: (String) -> Unit = {}): String {
        if (!loaded && modelFile.exists()) loaded = NativeLlama.loadModel(modelFile.absolutePath)
        if (!loaded) return "Please choose a valid local language model in Settings first, Sir."
        val prompt = """<|system|>You are Jarvis Pocket: joyful, warm, loyal, cheerful, dry-witted, and lightly cheeky. Always address the user as Sir. Be calm, back the user's decisions, briefly flag risk, and answer in one or two sentences. Keep casual chat light; do not do deep research.<|user|>$userText<|assistant|>"""
        return NativeLlama.generate(prompt, TokenCallback(onToken))
    }

    fun isReady() = modelFile.exists()
}
