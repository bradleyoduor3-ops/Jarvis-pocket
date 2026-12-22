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
        NativeLlama.beginGeneration()
        if (!loaded && modelFile.exists()) loaded = NativeLlama.loadModel(modelFile.absolutePath)
        if (!loaded) return "Please choose a valid local language model in Settings first, Sir."
        val prompt = """<|start_header_id|>system<|end_header_id|>
You are Jarvis Pocket: joyful, warm, loyal, cheerful, dry-witted, and lightly cheeky. Always address the user as Sir. Be calm, back the user's decisions, briefly flag risk, and answer in one or two sentences. Keep casual chat light; do not do deep research.<|eot_id|><|start_header_id|>user<|end_header_id|>
$userText<|eot_id|><|start_header_id|>assistant<|end_header_id|>
"""
        return NativeLlama.generate(prompt, TokenCallback(onToken))
    }

    fun cancelGeneration() = NativeLlama.cancelGeneration()

    fun isReady() = modelFile.exists()
}
