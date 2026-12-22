package com.jarvispocket.ui

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.jarvispocket.AppPreferences
import com.jarvispocket.JarvisApplication
import com.jarvispocket.commands.AssistantCommandHandler
import com.jarvispocket.model.LocalAssistant
import com.jarvispocket.service.WakeWordService
import com.jarvispocket.voice.SpeechOutput
import com.jarvispocket.voice.VoskModelImporter
import com.jarvispocket.weather.WeatherRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

private val chatLineIds = AtomicLong()
private const val MODEL_RESPONSE_TIMEOUT_MILLIS = 60_000L

private data class ChatLine(
    val text: String,
    val fromUser: Boolean,
    val id: Long = chatLineIds.incrementAndGet()
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JarvisApp(darkTheme: Boolean, onThemeChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as JarvisApplication
    val scope = rememberCoroutineScope()
    val assistant = remember { LocalAssistant(context) }
    val commandHandler = remember { AssistantCommandHandler(context, app.database.dao()) }
    val speaker = remember { SpeechOutput(context) }
    val preferences = remember { AppPreferences(context) }
    val modelStatus by assistant.status.collectAsState()
    var input by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Standing by") }
    var settings by remember { mutableStateOf(false) }
    var showNotes by remember { mutableStateOf(false) }
    var onboarding by remember { mutableStateOf(!assistant.isReady()) }
    var offline by remember { mutableStateOf(preferences.offline) }
    var chat by remember {
        mutableStateOf(listOf(ChatLine("Good morning, Sir. All systems are running smoothly.", false)))
    }

    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch(Dispatchers.IO) {
            try {
                val source = context.contentResolver.openInputStream(uri)
                    ?: throw java.io.IOException("Android could not read the selected file.")
                assistant.importModel(source)
                withContext(Dispatchers.Main) {
                    chat = chat + ChatLine("Local GGUF model selected and verified, Sir.", false)
                }
            } catch (error: Exception) {
                val message = error.localizedMessage ?: error.javaClass.simpleName
                assistant.reportError(message)
                withContext(Dispatchers.Main) {
                    chat = chat + ChatLine("I couldn't import that model, Sir: $message", false)
                }
            }
        }
    }
    val voskPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) scope.launch(Dispatchers.IO) {
            runCatching { VoskModelImporter(context).import(uri) }
                .onSuccess { preferences.voskModelPath = it.absolutePath }
                .onFailure { error ->
                    withContext(Dispatchers.Main) {
                        chat = chat + ChatLine("I couldn't import that speech model: ${error.message}", false)
                    }
                }
        }
    }
    val visionPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.getSharedPreferences("jarvis-settings", Context.MODE_PRIVATE)
                .edit().putString("vision_model_uri", uri.toString()).apply()
        }
    }
    val voicePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants[Manifest.permission.RECORD_AUDIO] == true && preferences.voskModelPath != null) {
            ContextCompat.startForegroundService(context, Intent(context, WakeWordService::class.java))
            status = "Listening"
        } else {
            chat = chat + ChatLine("Microphone permission and a Vosk model are needed for voice listening, Sir.", false)
        }
    }

    fun send(text: String) {
        if (text.isBlank() || status == "Thinking") return
        chat = chat + ChatLine(text, true)
        input = ""
        status = "Thinking"
        scope.launch {
            try {
                val commandReply = withContext(Dispatchers.IO) { commandHandler.handle(text) }
                if (commandReply != null) {
                    chat = chat + ChatLine(commandReply, false)
                    status = "Speaking"
                    speaker.speak(commandReply, preferences.voiceSpeed)
                    status = "Listening"
                    return@launch
                }

                if (text.contains("weather", ignoreCase = true)) {
                    val city = preferences.weatherCity
                    if (offline) {
                        val cached = withContext(Dispatchers.IO) { WeatherRepository(context).cachedSummary() }
                        val reply = if (cached != null) "The last weather report I have is $cached, Sir."
                        else "Offline mode is enabled, Sir, and I don't have a cached forecast yet."
                        chat = chat + ChatLine(reply, false)
                        speaker.speak(reply, preferences.voiceSpeed)
                        status = "Listening"
                        return@launch
                    }
                    if (city.isBlank()) {
                        val reply = "Please add your city in Settings before I fetch the weather, Sir."
                        chat = chat + ChatLine(reply, false)
                        speaker.speak(reply, preferences.voiceSpeed)
                        status = "Listening"
                        return@launch
                    }
                    val repository = WeatherRepository(context)
                    val reply = try {
                        withContext(Dispatchers.IO) { repository.fetchForCity(city) }
                    } catch (error: IOException) {
                        val cached = withContext(Dispatchers.IO) { repository.cachedSummary() }
                        if (cached != null) "I couldn't refresh the forecast, Sir. The last report is $cached."
                        else "I couldn't reach the weather service, Sir. Please check your connection."
                    } catch (error: JSONException) {
                        "The weather service returned an unreadable forecast, Sir."
                    } catch (error: IllegalStateException) {
                        error.message ?: "Weather is unavailable at the moment, Sir."
                    } catch (error: IllegalArgumentException) {
                        error.message ?: "I couldn't find that city, Sir."
                    }
                    chat = chat + ChatLine(reply, false)
                    speaker.speak(reply, preferences.voiceSpeed)
                    status = "Listening"
                    return@launch
                }
                val responseLine = ChatLine("Thinking...", false)
                chat = chat + responseLine
                var streamed = ""
                var lastPublishedLength = 0
                var lastPublishedAt = System.currentTimeMillis()
                val timedOut = AtomicBoolean(false)
                val timeoutJob = scope.launch {
                    delay(MODEL_RESPONSE_TIMEOUT_MILLIS)
                    timedOut.set(true)
                    assistant.cancelGeneration()
                }
                val answer = try {
                    withContext(Dispatchers.IO) {
                        assistant.respond(text) { token ->
                            streamed += token
                            val now = System.currentTimeMillis()
                            if (streamed.length - lastPublishedLength >= 24 ||
                                now - lastPublishedAt >= 150
                            ) {
                                lastPublishedLength = streamed.length
                                lastPublishedAt = now
                                val partial = streamed
                                scope.launch(Dispatchers.Main.immediate) {
                                    if (!timedOut.get()) {
                                        chat = chat.map { line ->
                                            if (line.id == responseLine.id) line.copy(text = partial) else line
                                        }
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    timeoutJob.cancel()
                }
                if (timedOut.get()) {
                    chat = chat.map { line ->
                        if (line.id == responseLine.id) {
                            line.copy(text = "The local model timed out. Try a smaller model and send your message again, Sir.")
                        } else line
                    }
                    status = "Error"
                    return@launch
                }
                chat = chat.map { line ->
                    if (line.id == responseLine.id) line.copy(text = answer) else line
                }
                status = "Speaking"
                speaker.speak(answer, preferences.voiceSpeed)
                status = "Listening"
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                val message = error.localizedMessage ?: error.javaClass.simpleName
                chat = chat + ChatLine("I couldn't complete that request, Sir: $message", false)
                status = "Ready · request failed"
            }
        }
    }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    WakeWordService.ACTION_VOICE_COMMAND ->
                        send(intent.getStringExtra(WakeWordService.EXTRA_TEXT).orEmpty())
                    WakeWordService.ACTION_WAKE_HEARD -> status = "Listening"
                    WakeWordService.ACTION_VOICE_ERROR -> {
                        status = "Standing by"
                        chat = chat + ChatLine(
                            intent.getStringExtra(WakeWordService.EXTRA_TEXT) ?: "Voice recognition stopped.",
                            false
                        )
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(WakeWordService.ACTION_VOICE_COMMAND)
            addAction(WakeWordService.ACTION_WAKE_HEARD)
            addAction(WakeWordService.ACTION_VOICE_ERROR)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose {
            context.unregisterReceiver(receiver)
            speaker.shutdown()
        }
    }

    if (settings) {
        SettingsScreen(
            offline = offline,
            onOfflineChange = { offline = it; preferences.offline = it },
            onPickModel = { modelPicker.launch(arrayOf("*/*")) },
            onPickVosk = { voskPicker.launch(null) },
            onPickVision = { visionPicker.launch(arrayOf("*/*")) },
            onWakeChange = { enabled ->
                preferences.wakeWord = enabled
                if (enabled) {
                    val hasMicrophone = ContextCompat.checkSelfPermission(
                        context, Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (hasMicrophone && preferences.voskModelPath != null) {
                        ContextCompat.startForegroundService(context, Intent(context, WakeWordService::class.java))
                    } else {
                        voicePermission.launch(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS))
                    }
                } else {
                    context.stopService(Intent(context, WakeWordService::class.java))
                }
            },
            onCameraChange = { preferences.cameraVision = it },
            onAutoReplyChange = { preferences.autoReply = it },
            darkTheme = darkTheme,
            onThemeChange = onThemeChange,
            onClearHistory = { chat = emptyList() },
            onNotificationAccess = {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            },
            onBack = { settings = false }
        )
    } else if (showNotes) {
        NotesScreen(app.database.dao(), onBack = { showNotes = false })
    } else {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Jarvis Pocket", fontWeight = FontWeight.SemiBold) },
                    actions = {
                        if (offline) AssistChip(onClick = {}, label = { Text("Offline") })
                        IconButton(onClick = { settings = true }) { Icon(Icons.Default.Settings, "Settings") }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                )
            },
            bottomBar = {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("What can I do for you, Sir?") },
                        shape = RoundedCornerShape(24.dp),
                        maxLines = 3
                    )
                    IconButton(onClick = { send(input) }) { Icon(Icons.Default.Send, "Send") }
                    IconButton(onClick = {
                        if (preferences.voskModelPath == null) {
                            chat = chat + ChatLine("Choose a Vosk English model in Settings before voice listening, Sir.", false)
                        } else {
                            val hasMicrophone = ContextCompat.checkSelfPermission(
                                context, Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasMicrophone) {
                                ContextCompat.startForegroundService(context, Intent(context, WakeWordService::class.java))
                                status = "Listening"
                            } else {
                                voicePermission.launch(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS))
                            }
                        }
                    }) { Icon(Icons.Default.Mic, "Listen") }
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                Orb(status, Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp))
                Text(status, Modifier.align(Alignment.CenterHorizontally), color = MaterialTheme.colorScheme.primary)
                Text(modelStatus, Modifier.align(Alignment.CenterHorizontally), style = MaterialTheme.typography.labelSmall)
                TextButton(onClick = { showNotes = true }, modifier = Modifier.align(Alignment.End)) {
                    Text("Notes & reminders")
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                    reverseLayout = true,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(chat.reversed()) { line ->
                        Box(Modifier.fillMaxWidth()) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(0.88f)
                                    .align(if (line.fromUser) Alignment.CenterEnd else Alignment.CenterStart),
                                shape = RoundedCornerShape(18.dp),
                                color = if (line.fromUser) MaterialTheme.colorScheme.primary.copy(alpha = .18f)
                                else MaterialTheme.colorScheme.surface
                            ) { Text(line.text, Modifier.padding(14.dp)) }
                        }
                    }
                }
            }
        }
    }

    if (onboarding && !settings && !showNotes) {
        AlertDialog(
            onDismissRequest = { onboarding = false },
            title = { Text("Good morning, Sir.") },
            text = { Text("Choose a local GGUF language model to enable offline conversation. Model files stay on this device.") },
            confirmButton = {
                TextButton(onClick = { onboarding = false; modelPicker.launch(arrayOf("*/*")) }) {
                    Text("Choose model")
                }
            },
            dismissButton = { TextButton(onClick = { onboarding = false }) { Text("Later") } }
        )
    }
}

@Composable
private fun Orb(status: String, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "orb")
    val size by transition.animateFloat(
        initialValue = .94f,
        targetValue = if (status == "Thinking") 1.08f else 1.03f,
        animationSpec = infiniteRepeatable(
            tween(if (status == "Speaking") 550 else 1400),
            RepeatMode.Reverse
        ),
        label = "orb-scale"
    )
    Box(
        modifier.size(106.dp).scale(size).background(
            Brush.radialGradient(listOf(MaterialTheme.colorScheme.primary, Color(0xFF09617C), Color.Transparent)),
            CircleShape
        )
    )
}

@Composable
private fun SettingsScreen(
    offline: Boolean,
    onOfflineChange: (Boolean) -> Unit,
    onPickModel: () -> Unit,
    onPickVosk: () -> Unit,
    onPickVision: () -> Unit,
    onWakeChange: (Boolean) -> Unit,
    onCameraChange: (Boolean) -> Unit,
    onAutoReplyChange: (Boolean) -> Unit,
    darkTheme: Boolean,
    onThemeChange: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
    onNotificationAccess: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val preferences = remember { AppPreferences(context) }
    var wake by remember { mutableStateOf(preferences.wakeWord) }
    var vision by remember { mutableStateOf(preferences.cameraVision) }
    var autoReply by remember { mutableStateOf(preferences.autoReply) }
    var readNotifications by remember { mutableStateOf(preferences.readNotifications) }
    var speed by remember { mutableFloatStateOf(preferences.voiceSpeed) }
    var contacts by remember { mutableStateOf(preferences.autoReplyContacts.joinToString(", ")) }
    var city by remember { mutableStateOf(preferences.weatherCity) }
    val voicePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.getSharedPreferences("jarvis-settings", Context.MODE_PRIVATE)
                .edit().putString("piper_voice_uri", uri.toString()).apply()
        }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        TextButton(onClick = onBack) { Text("‹ Back") }
        Text("Settings", style = MaterialTheme.typography.headlineMedium)
        SettingSwitch("Dark theme", darkTheme, onThemeChange)
        SettingSwitch("Offline mode", offline, onOfflineChange)
        SettingSwitch("Wake word (Hey Jarvis)", wake) { wake = it; onWakeChange(it) }
        SettingSwitch("Camera vision (off by default)", vision) { vision = it; onCameraChange(it) }
        SettingSwitch("Auto reply (off by default)", autoReply) { autoReply = it; onAutoReplyChange(it) }
        SettingSwitch("Read notifications aloud", readNotifications) {
            readNotifications = it
            preferences.readNotifications = it
        }
        OutlinedTextField(
            value = contacts,
            onValueChange = { contacts = it },
            label = { Text("Auto-reply allow-list (contact names, comma separated)") },
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = {
                preferences.autoReplyContacts = contacts.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Save allow-list") }
        Text("Auto replies require a network connection, only target allow-listed notification titles, and are limited to one per contact every 15 minutes.")
        Button(onClick = onPickModel, modifier = Modifier.fillMaxWidth()) { Text("Choose language model") }
        Button(onClick = onPickVosk, modifier = Modifier.fillMaxWidth()) { Text("Choose Vosk speech model folder") }
        Button(onClick = onPickVision, modifier = Modifier.fillMaxWidth()) { Text("Choose vision model") }
        Button(
            onClick = { voicePicker.launch(arrayOf("application/octet-stream", "application/onnx", "*/*")) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Choose Piper voice model") }
        Button(onClick = onNotificationAccess, modifier = Modifier.fillMaxWidth()) { Text("Notification access") }
        OutlinedTextField(
            value = city,
            onValueChange = { city = it; preferences.weatherCity = it },
            label = { Text("City for weather and briefing") },
            modifier = Modifier.fillMaxWidth()
        )
        Text("Voice speed")
        Slider(
            value = speed,
            onValueChange = { speed = it; preferences.voiceSpeed = it },
            valueRange = .7f..1.3f
        )
        Text("Permissions checklist")
        Text("• Microphone: required for Hey Jarvis and Vosk")
        Text("• Camera: requested only when camera features are enabled")
        Text("• Notifications: needed for reminders and standby status")
        Text("• Notification access: needed for reading and replying to messages")
        OutlinedButton(onClick = onClearHistory, modifier = Modifier.fillMaxWidth()) { Text("Clear chat history") }
    }
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onCheckedChange)
    }
}

@Composable
private fun NotesScreen(dao: com.jarvispocket.reminders.JarvisDao, onBack: () -> Unit) {
    val notes by dao.notes().collectAsState(initial = emptyList())
    val reminders by dao.reminders().collectAsState(initial = emptyList())
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        TextButton(onClick = onBack) { Text("‹ Back") }
        Text("Notes & reminders", style = MaterialTheme.typography.headlineMedium)
        LazyColumn(Modifier.weight(1f)) {
            item { Text("Notes", style = MaterialTheme.typography.titleLarge) }
            items(notes) { note -> Text("• ${note.text}", Modifier.padding(vertical = 6.dp)) }
            item { Text("Reminders", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 14.dp)) }
            items(reminders) { reminder -> Text("• ${reminder.text}", Modifier.padding(vertical = 6.dp)) }
        }
    }
}
