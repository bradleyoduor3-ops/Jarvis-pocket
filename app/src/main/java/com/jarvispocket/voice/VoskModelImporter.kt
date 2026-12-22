package com.jarvispocket.voice

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.IOException

class VoskModelImporter(private val context: Context) {
    fun import(treeUri: Uri): File {
        val source = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IOException("Android could not open the selected folder.")
        val staging = File(context.filesDir, "vosk-model.importing")
        val target = File(context.filesDir, MODEL_DIRECTORY)
        if (staging.exists() && !staging.deleteRecursively()) {
            throw IOException("Could not clear temporary speech-model storage.")
        }
        if (!staging.mkdirs()) throw IOException("Could not create private speech-model storage.")

        try {
            copyDirectory(source, staging)
            val modelRoot = findModelRoot(staging, depth = 0)
                ?: throw IOException(
                    "No Vosk model found. Choose the folder with am, conf, and graph inside it."
                )
            validateModel(modelRoot)

            if (target.exists() && !target.deleteRecursively()) {
                throw IOException("Could not replace the previous Vosk model.")
            }
            if (modelRoot == staging) {
                if (!staging.renameTo(target)) {
                    throw IOException("Could not move the imported Vosk model into app storage.")
                }
            } else if (!modelRoot.renameTo(target)) {
                copyLocalDirectory(modelRoot, target)
            }
            return target
        } catch (error: Exception) {
            staging.deleteRecursively()
            if (error is IOException) throw error
            throw IOException("Vosk model import failed: ${error.localizedMessage ?: error.javaClass.simpleName}", error)
        } finally {
            if (staging.exists()) staging.deleteRecursively()
        }
    }

    private fun copyDirectory(source: DocumentFile, target: File) {
        val children = source.listFiles()
        for (child in children) {
            val name = child.name ?: throw IOException("The selected folder contains an unnamed item.")
            val output = File(target, name)
            if (child.isDirectory) {
                if (!output.mkdir()) throw IOException("Could not create model subfolder '$name'.")
                copyDirectory(child, output)
            } else if (child.isFile) {
                context.contentResolver.openInputStream(child.uri)?.use { input ->
                    output.outputStream().buffered().use { destination -> input.copyTo(destination) }
                } ?: throw IOException("Could not read model file '$name'. Check storage access and try again.")
            }
        }
    }

    private fun validateModel(directory: File) {
        val requiredFiles = listOf(
            "am/final.mdl",
            "conf/mfcc.conf",
            "conf/model.conf",
            "graph/phones/word_boundary.int"
        )
        val missingFiles = requiredFiles.filterNot { relativePath ->
            File(directory, relativePath).let { it.isFile && it.length() > 0 }
        }
        if (missingFiles.isNotEmpty()) {
            throw IOException("Required Vosk model file(s) are missing or empty: ${missingFiles.joinToString()}.")
        }

        val hasHclg = File(directory, "graph/HCLG.fst").let { it.isFile && it.length() > 0 }
        val hasHclr = File(directory, "graph/HCLr.fst").let { it.isFile && it.length() > 0 }
        val hasGr = File(directory, "graph/Gr.fst").let { it.isFile && it.length() > 0 }
        if (!hasHclg && !(hasHclr && hasGr)) {
            val missingGraphFiles = buildList {
                if (!hasHclr) add("graph/HCLr.fst")
                if (!hasGr) add("graph/Gr.fst")
            }
            throw IOException(
                "Required Vosk graph files are missing or empty: ${missingGraphFiles.joinToString()}. " +
                    "Expected graph/HCLG.fst or both graph/HCLr.fst and graph/Gr.fst."
            )
        }
    }

    private fun findModelRoot(directory: File, depth: Int): File? {
        if (hasModelDirectories(directory)) return directory
        if (depth >= MAX_WRAPPER_DEPTH) return null
        return directory.listFiles()
            ?.asSequence()
            ?.filter { it.isDirectory }
            ?.mapNotNull { findModelRoot(it, depth + 1) }
            ?.firstOrNull()
    }

    private fun hasModelDirectories(directory: File): Boolean =
        File(directory, "am").isDirectory &&
            File(directory, "conf").isDirectory &&
            File(directory, "graph").isDirectory

    private fun copyLocalDirectory(source: File, target: File) {
        if (!target.mkdirs()) throw IOException("Could not prepare the imported Vosk model directory.")
        source.listFiles()?.forEach { child ->
            val destination = File(target, child.name)
            if (child.isDirectory) copyLocalDirectory(child, destination)
            else child.inputStream().buffered().use { input ->
                destination.outputStream().buffered().use { output -> input.copyTo(output) }
            }
        } ?: throw IOException("Could not read the staged Vosk model.")
    }

    companion object {
        private const val MODEL_DIRECTORY = "vosk-model"
        private const val MAX_WRAPPER_DEPTH = 4
    }
}
