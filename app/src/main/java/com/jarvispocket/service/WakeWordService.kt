package com.jarvispocket.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.media.AudioManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.jarvispocket.R
import com.jarvispocket.AppPreferences
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer

class WakeWordService : Service() {
    @Volatile private var running = false
    private var recorder: AudioRecord? = null
    private var worker: Thread? = null
    private var toneGenerator: ToneGenerator? = null

    override fun onCreate() {
        super.onCreate()
        toneGenerator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 35)
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("wake", "Jarvis standby", NotificationManager.IMPORTANCE_LOW))
        startForeground(40, NotificationCompat.Builder(this, "wake").setSmallIcon(R.drawable.ic_jarvis)
            .setContentTitle(getString(R.string.wake_notification_title))
            .setContentText(getString(R.string.wake_notification_text)).setOngoing(true).build())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val modelPath = AppPreferences(this).voskModelPath
        if (modelPath.isNullOrBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!running) startRecognition(modelPath)
        return START_STICKY
    }

    private fun startRecognition(modelPath: String) {
        running = true
        worker = Thread {
            var model: Model? = null
            var recognizer: Recognizer? = null
            try {
                model = Model(modelPath)
                recognizer = Recognizer(model, 16_000f)
                val minimum = AudioRecord.getMinBufferSize(
                    16_000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
                )
                check(minimum > 0) { "This device cannot capture mono 16 kHz audio." }
                val audio = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION, 16_000,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minimum.coerceAtLeast(4096)
                )
                if (audio.state != AudioRecord.STATE_INITIALIZED) {
                    audio.release()
                    throw IllegalStateException("Android could not initialize the microphone recorder.")
                }
                recorder = audio
                audio.startRecording()
                val buffer = ByteArray(4096)
                var awaitingCommand = false
                while (running) {
                    val read = audio.read(buffer, 0, buffer.size)
                    if (read <= 0) continue
                    val complete = recognizer.acceptWaveForm(buffer, read)
                    val partial = JSONObject(recognizer.partialResult).optString("partial")
                    if (!awaitingCommand && partial.contains("hey jarvis", ignoreCase = true)) {
                        awaitingCommand = true
                        toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP, 140)
                        sendBroadcast(Intent(ACTION_WAKE_HEARD).setPackage(packageName))
                    }
                    if (complete) {
                        val text = JSONObject(recognizer.result).optString("text").trim()
                        if (awaitingCommand && text.isNotBlank()) {
                            val command = text.replace(Regex("hey jarvis", RegexOption.IGNORE_CASE), "").trim()
                            if (command.isNotBlank()) {
                                sendBroadcast(Intent(ACTION_VOICE_COMMAND).setPackage(packageName).putExtra(EXTRA_TEXT, command))
                                awaitingCommand = false
                            }
                        }
                    }
                }
            } catch (error: SecurityException) {
                sendBroadcast(Intent(ACTION_VOICE_ERROR).setPackage(packageName)
                    .putExtra(EXTRA_TEXT, error.localizedMessage ?: "Microphone permission is required."))
                stopSelf()
            } catch (error: Exception) {
                sendBroadcast(Intent(ACTION_VOICE_ERROR).setPackage(packageName)
                    .putExtra(EXTRA_TEXT, "Vosk could not start: ${error.localizedMessage ?: error.javaClass.simpleName}"))
                stopSelf()
            } catch (error: LinkageError) {
                sendBroadcast(Intent(ACTION_VOICE_ERROR).setPackage(packageName)
                    .putExtra(EXTRA_TEXT, "Vosk native library failed to load: ${error.localizedMessage ?: error.javaClass.simpleName}"))
                stopSelf()
            } finally {
                recognizer?.close()
                model?.close()
                recorder?.let { active ->
                    if (active.recordingState == AudioRecord.RECORDSTATE_RECORDING) active.stop()
                    active.release()
                }
                recorder = null
                running = false
            }
        }.apply { name = "Jarvis-Vosk"; start() }
    }

    override fun onDestroy() {
        running = false
        try {
            if (recorder?.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder?.stop()
        } catch (_: IllegalStateException) {
            // The recognition worker may have released the recorder concurrently.
        }
        worker?.join(500)
        toneGenerator?.release()
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_VOICE_COMMAND = "com.jarvispocket.VOICE_COMMAND"
        const val ACTION_WAKE_HEARD = "com.jarvispocket.WAKE_HEARD"
        const val ACTION_VOICE_ERROR = "com.jarvispocket.VOICE_ERROR"
        const val EXTRA_TEXT = "text"
    }
}
