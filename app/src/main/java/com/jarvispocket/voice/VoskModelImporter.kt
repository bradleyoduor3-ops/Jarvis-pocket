package com.jarvispocket.voice

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File

class VoskModelImporter(private val context: Context) {
    fun import(treeUri: Uri): File {
        val source = DocumentFile.fromTreeUri(context, treeUri)
            ?: error("The selected Vosk model folder is unavailable.")
        val target = File(context.filesDir, "vosk-model")
        target.deleteRecursively()
        if (!target.mkdirs()) error("Could not create the private Vosk model directory.")
        copyDirectory(source, target)
        return target
    }

    private fun copyDirectory(source: DocumentFile, target: File) {
        source.listFiles().forEach { child ->
            val name = child.name ?: error("The selected model contains an unnamed file.")
            val output = File(target, name)
            if (child.isDirectory) {
                if (!output.mkdir() && !output.isDirectory) error("Could not create model subdirectory.")
                copyDirectory(child, output)
            } else {
                context.contentResolver.openInputStream(child.uri)?.use { input ->
                    output.outputStream().use { targetStream -> input.copyTo(targetStream) }
                } ?: error("Could not read a selected Vosk model file.")
            }
        }
    }
}
