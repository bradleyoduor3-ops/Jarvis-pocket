package com.jarvispocket.model

object NativeLlama {
    init { System.loadLibrary("jarvis_native") }
    external fun beginGeneration()
    external fun cancelGeneration()
    external fun loadModel(path: String): Boolean
    external fun generate(prompt: String, callback: TokenCallback): String
    external fun unload()
}

fun interface TokenCallback {
    fun onToken(text: String)
}
