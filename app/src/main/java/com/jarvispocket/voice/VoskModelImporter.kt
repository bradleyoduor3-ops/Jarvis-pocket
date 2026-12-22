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
        val staging = File(context.filesDir, "vosk-model-import")
        if (staging.exists() && !staging.deleteRecursively()) {
            error("Could not clear the temporary Vosk model directory.")
        }
        if (!staging.mkdirs()) error("Could not create the temporary Vosk model directory.")
        try {
            copyDirectory(source, staging)
            validateModel(staging)
            if (target.exists() && !target.deleteRecursively()) {
                error("Could not replace the existing Vosk model.")
            }
            if (!staging.renameTo(target)) error("Could not install the selected Vosk model.")
        } finally {
            if (staging.exists()) staging.deleteRecursively()
        }
        return target
    }

    private fun copyDirectory(source: DocumentFile, target: File) {
        source.listFiles().forEach { child ->
            val name = child.name ?: error("The selected model contains an unnamed file.")
            val output = File(target, name)
            if (child.isDirectory) {
                if (!output.mkdir() && !output.isDirectory) {
                    error("Could not create model subdirectory: $name")
                }
                copyDirectory(child, output)
            } else {
                context.contentResolver.openInputStream(child.uri)?.use { input ->
                    output.outputStream().use { targetStream -> input.copyTo(targetStream) }
                } ?: error("Could not read selected Vosk model file: $name")
            }
        }
    }

    private fun validateModel(root: File) {
        val requiredFiles = listOf(
            "am/final.mdl",
            "conf/mfcc.conf",
            "conf/model.conf",
            "graph/phones/word_boundary.int"
        )
        val missingFiles = requiredFiles.filterNot { relativePath ->
            File(root, relativePath).let { it.isFile && it.length() > 0 }
        }
        if (missingFiles.isNotEmpty()) {
            error("Required Vosk model file(s) are missing or empty: ${missingFiles.joinToString()}.")
        }

        val hasHclg = File(root, "graph/HCLG.fst").let { it.isFile && it.length() > 0 }
        val hasHclr = File(root, "graph/HCLr.fst").let { it.isFile && it.length() > 0 }
        val hasGr = File(root, "graph/Gr.fst").let { it.isFile && it.length() > 0 }
        if (!hasHclg && !(hasHclr && hasGr)) {
            val missingGraphFiles = buildList {
                if (!hasHclr) add("graph/HCLr.fst")
                if (!hasGr) add("graph/Gr.fst")
            }
            error(
                "Required Vosk model graph file(s) are missing or empty: ${missingGraphFiles.joinToString()}. " +
                    "Expected graph/HCLG.fst or both graph/HCLr.fst and graph/Gr.fst."
            )
        }
    }
}
