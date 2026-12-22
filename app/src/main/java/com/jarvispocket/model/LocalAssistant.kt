package com.jarvispocket.model

import android.content.Context
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class LocalAssistant(private val context: Context) {
    private val modelFile = File(context.filesDir, "assistant.gguf")
    private var loaded = false
    private val _status = MutableStateFlow(
        if (modelFile.isFile) "GGUF selected · not loaded" else "Choose a GGUF language model"
    )
    val status: StateFlow<String> = _status.asStateFlow()

    @Synchronized
    fun importModel(source: InputStream) {
        _status.value = "Checking selected model…"
        val temporary = File(context.filesDir, "assistant.gguf.importing")
        val backup = File(context.filesDir, "assistant.gguf.previous")
        try {
            source.use { input ->
                val magic = ByteArray(4)
                var read = 0
                while (read < magic.size) {
                    val next = input.read()
                    if (next < 0) break
                    magic[read++] = next.toByte()
                }
                if (read != magic.size || String(magic, Charsets.US_ASCII) != "GGUF") {
                    throw IOException("Selected file is not a valid GGUF file. Choose the .gguf model, not its archive.")
                }
                temporary.outputStream().buffered().use { output ->
                    output.write(magic)
                    input.copyTo(output)
                }
            }
            if (temporary.length() < MINIMUM_MODEL_BYTES) {
                throw IOException("Selected file is too small to be a usable GGUF model.")
            }
            backup.delete()
            val hadExisting = modelFile.exists()
            if (hadExisting && !modelFile.renameTo(backup)) {
                throw IOException("Could not safely replace the existing local model.")
            }
            if (!temporary.renameTo(modelFile)) {
                if (hadExisting) backup.renameTo(modelFile)
                throw IOException("Could not store the model in private app storage.")
            }
            backup.delete()
            loaded = false
            _status.value = "GGUF verified · ${modelFile.length() / (1024 * 1024)} MB · ready to load"
        } catch (error: Exception) {
            temporary.delete()
            if (!modelFile.exists() && backup.exists()) backup.renameTo(modelFile)
            throw error
        }
    }

    @Synchronized
    fun respond(userText: String, onToken: (String) -> Unit = {}): String {
        if (!modelFile.isFile) {
            _status.value = "Model missing · choose a GGUF file in Settings"
            return "Please choose a local GGUF language model in Settings first, Sir."
        }
        try {
            NativeLlama.beginGeneration()
            if (!loaded) {
                _status.value = "Loading ${modelFile.name} into memory…"
                val result = NativeLlama.loadModel(modelFile.absolutePath)
                if (result != "OK") {
                    _status.value = "Model load failed · $result"
                    return "I couldn't load the local model, Sir. $result"
                }
                loaded = true
                _status.value = "Model loaded · 1,024-token context · 4 CPU threads"
            }
            val safeText = userText.take(MAX_INPUT_CHARS)
            val prompt = """<|start_header_id|>system<|end_header_id|>
You are Jarvis Pocket: joyful, warm, loyal, cheerful, dry-witted, and lightly cheeky. Always address the user as Sir. Be calm, back the user's decisions, briefly flag risk, and answer in one or two sentences. Keep casual chat light; do not do deep research.<|eot_id|><|start_header_id|>user<|end_header_id|>
$safeText<|eot_id|><|start_header_id|>assistant<|end_header_id|>"""
            _status.value = "Thinking · running locally"
            val answer = NativeLlama.generate(prompt, TokenCallback(onToken))
            _status.value = "Model loaded · ready"
            return answer
        } catch (error: Exception) {
            loaded = false
            val message = error.localizedMessage ?: error.javaClass.simpleName
            _status.value = "Model error · $message"
            return "The local model failed, Sir: $message"
        } catch (error: LinkageError) {
            loaded = false
            val message = error.localizedMessage ?: "native llama.cpp library could not be loaded"
            _status.value = "Native library error · $message"
            return "The native model library failed, Sir: $message"
        }
    }

    fun cancelGeneration() = NativeLlama.cancelGeneration()

    fun isReady() = modelFile.isFile && modelFile.length() >= MINIMUM_MODEL_BYTES

    fun reportError(message: String) {
        _status.value = "Model import failed · $message"
    }

    companion object {
        private const val MAX_INPUT_CHARS = 3_000
        private const val MINIMUM_MODEL_BYTES = 1024L * 1024L
    }
}
