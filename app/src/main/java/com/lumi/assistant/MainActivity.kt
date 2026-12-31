package com.lumi.assistant

import android.content.Intent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arm.aichat.AiChat
import com.arm.aichat.InferenceEngine
import com.lumi.assistant.core.ChatMessage
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withTimeout
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Night = Color(0xFF000000)
private val Panel = Color(0xFF171717)
private val Muted = Color(0xFF8A8A8A)
private val White = Color(0xFFF4F4F4)
private val Line = Color(0xFF292929)

private data class LumiChat(val id: String, val title: String, val messages: List<ChatMessage>, val updated: Long)
private data class LumiAttachment(val name: String, val path: String, val mime: String, val extractedText: String = "")

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sharedText = if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") intent.getStringExtra(Intent.EXTRA_TEXT) else null
        val sharedUris = when (intent?.action) {
            Intent.ACTION_SEND -> listOfNotNull(intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE -> intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.toList().orEmpty()
            else -> emptyList()
        }.ifEmpty {
            intent?.clipData?.let { clip -> (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri } }.orEmpty()
        }
        setContent { LumiApp(sharedText, sharedUris) }
    }
}

@Composable
private fun LumiApp(sharedText: String? = null, sharedUris: List<Uri> = emptyList()) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("lumi_local", 0) }
    val engine = remember { AiChat.getInferenceEngine(context.applicationContext) }
    val scope = rememberCoroutineScope()

    var chats by remember { mutableStateOf(loadChats(prefs)) }
    var activeId by remember { mutableStateOf(chats.firstOrNull()?.id ?: UUID.randomUUID().toString()) }
    val messages = remember { mutableStateListOf<ChatMessage>().apply {
        addAll(chats.firstOrNull { it.id == activeId }?.messages ?: emptyList())
    } }
    var draft by remember { mutableStateOf(sharedText ?: "") }
    var modelName by remember { mutableStateOf(prefs.getString("model_name", null)) }
    var modelPath by remember { mutableStateOf(prefs.getString("model_path", null)) }
    var modelLoaded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Выбери GGUF-модель, чтобы начать.") }
    var error by remember { mutableStateOf<String?>(null) }
    var showHistory by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var personaName by remember { mutableStateOf(prefs.getString("persona_name", "LUMI") ?: "LUMI") }
    var personaStyle by remember { mutableStateOf(prefs.getString("persona_style", "Умный, спокойный, прямой и дружелюбный помощник. Не выдумывай факты.") ?: "") }
    var personaRules by remember { mutableStateOf(prefs.getString("persona_rules", "") ?: "") }
    var memoryFacts by remember { mutableStateOf(loadMemory(prefs)) }
    var memoryDraft by remember { mutableStateOf("") }
    val attachments = remember { mutableStateListOf<LumiAttachment>() }
    LaunchedEffect(sharedUris) {
        for (sharedUri in sharedUris) {
            try {
                val name = withContext(Dispatchers.IO) { queryName(context, sharedUri) } ?: "shared-file"
                val mime = context.contentResolver.getType(sharedUri) ?: "application/octet-stream"
                val dir = File(context.filesDir, "attachments").apply { mkdirs() }
                val target = File(dir, UUID.randomUUID().toString() + "_" + name.take(120).replace(Regex("[^A-Za-z0-9._-]"), "_"))
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(sharedUri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    } ?: throw IllegalStateException("Не удалось открыть переданный файл.")
                }
                val extracted = withContext(Dispatchers.IO) {
                    if (mime.startsWith("text/") || name.endsWith(".md", true) || name.endsWith(".csv", true) || name.endsWith(".json", true)) {
                        readTextLimited(target, 24000)
                    } else ""
                }
                attachments.add(LumiAttachment(name, target.absolutePath, mime, extracted))
            } catch (e: Exception) {
                error = "Не удалось принять вложение: ${e.message}"
            }
        }
    }
    LaunchedEffect(Unit) {
        val savedPath = modelPath
        if (!savedPath.isNullOrBlank() && File(savedPath).exists()) {
            busy = true
            try {
                status = "Восстанавливаю локальную модель…"
                val ready = withTimeout(120_000) {
                    engine.state.first { it is InferenceEngine.State.Initialized || it is InferenceEngine.State.Error }
                }
                if (ready is InferenceEngine.State.Error) throw ready.exception
                engine.loadModel(savedPath)
                engine.setSystemPrompt(buildSystemPrompt(personaName, personaStyle, personaRules, memoryFacts, messages.toList()))
                modelLoaded = true
                status = "Модель восстановлена. Работаю офлайн."
            } catch (e: Exception) {
                modelLoaded = false
                status = "Не удалось восстановить модель."
                error = e.message ?: "Ошибка загрузки сохранённой модели."
            } finally {
                busy = false
            }
        }
    }
    var attachedInfo by remember { mutableStateOf("") }

    fun persistCurrent() {
        val title = messages.firstOrNull { it.role == "user" }?.content?.take(42) ?: "Новый чат"
        val updated = chats.filterNot { it.id == activeId } + LumiChat(activeId, title, messages.toList(), System.currentTimeMillis())
        chats = updated.sortedByDescending { it.updated }
        saveChats(prefs, chats)
    }

    fun makeNewChat() {
        persistCurrent()
        activeId = UUID.randomUUID().toString()
        messages.clear()
        attachments.clear()
        error = null
        showHistory = false
        showSettings = false
        if (modelLoaded && modelPath != null) {
            busy = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { engine.cleanUp() }
                    engine.loadModel(modelPath!!)
                    engine.setSystemPrompt(buildSystemPrompt(personaName, personaStyle, personaRules, memoryFacts, emptyList()))
                } catch (e: Exception) {
                    modelLoaded = false
                    error = "Не удалось начать новый контекст: ${e.message}"
                } finally {
                    busy = false
                }
            }
        }
    }

    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            error = null
            status = "Копирую GGUF-модель в память LUMI…"
            try {
                val modelDir = File(context.filesDir, "models").apply { mkdirs() }
                val name = withContext(Dispatchers.IO) { queryName(context, uri) } ?: "model.gguf"
                val safeName = name.substringAfterLast('/').take(120).replace(Regex("[^A-Za-z0-9._-]"), "_")
                if (!safeName.endsWith(".gguf", ignoreCase = true)) throw IllegalArgumentException("Выбери файл с расширением .gguf.")
                val target = File(modelDir, "${UUID.randomUUID()}_${safeName}")
                if (engine.state.value is InferenceEngine.State.ModelReady || engine.state.value is InferenceEngine.State.Error) withContext(Dispatchers.IO) { engine.cleanUp() }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    } ?: throw IllegalStateException("Не удалось открыть выбранный файл.")
                }
                if (!target.isFile || target.length() == 0L) throw IllegalArgumentException("Файл модели пустой или не был скопирован.")
                status = "Запускаю встроенный движок…"
                val ready = withTimeout(120_000) {
                    engine.state.first { it is InferenceEngine.State.Initialized || it is InferenceEngine.State.Error }
                }
                if (ready is InferenceEngine.State.Error) throw ready.exception
                status = "Загружаю модель…"
                engine.loadModel(target.absolutePath)
                modelPath = target.absolutePath
                modelName = safeName
                prefs.edit().putString("model_path", target.absolutePath).putString("model_name", safeName).apply()
                modelLoaded = true
                engine.setSystemPrompt(buildSystemPrompt(personaName, personaStyle, personaRules, memoryFacts, messages.toList()))
                status = "Модель загружена локально. Интернет для ответов не нужен."
            } catch (e: Exception) {
                error = e.message ?: "Не удалось загрузить модель."
                status = "Загрузка не завершена."
                modelLoaded = false
            } finally { busy = false }
        }
    }

    val attachmentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                val name = withContext(Dispatchers.IO) { queryName(context, uri) } ?: "Вложение"
                val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                val dir = File(context.filesDir, "attachments").apply { mkdirs() }
                val target = File(dir, "${UUID.randomUUID()}_${name.take(120).replace(Regex("[^A-Za-z0-9._-]"), "_")}")
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    } ?: throw IllegalStateException("Не удалось открыть выбранное вложение.")
                }
                val extracted = withContext(Dispatchers.IO) {
                    if (mime.startsWith("text/") || name.endsWith(".md", true) || name.endsWith(".csv", true) || name.endsWith(".json", true)) {
                        readTextLimited(target, 24000)
                    } else ""
                }
                attachments.add(LumiAttachment(name, target.absolutePath, mime, extracted))
                attachedInfo = if (mime.startsWith("image/")) {
                    "Фото прикреплено. Текущая версия сохраняет изображение, но визуальный анализ потребует отдельного vision-модуля."
                } else if (extracted.isNotBlank()) "Текст файла прочитан и будет передан модели." else "Файл сохранён в LUMI. Формат пока доступен как вложение."
            } catch (e: Exception) { error = "Не удалось прикрепить файл: ${e.message}" }
        }
    }

    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch {
            try {
                val snapshot = messages.toList()
                val assistantName = personaName
                withContext(Dispatchers.IO) {
                    val text = snapshot.joinToString("\n\n") { "${if (it.role == "user") "Ты" else assistantName}:\n${it.content}" }
                    val output = context.contentResolver.openOutputStream(uri)
                        ?: throw IllegalStateException("Не удалось создать файл экспорта.")
                    output.bufferedWriter().use { it.write(text) }
                }
                status = "История чата экспортирована."
            } catch (e: Exception) { error = "Экспорт не удался: ${e.message}" }
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        background = Night, surface = Panel, primary = White, onPrimary = Night,
        onBackground = White, onSurface = White, secondary = Muted
    )) {
        UpdatePrompt()
        Surface(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), color = Night, contentColor = White) {
            when {
                showSettings -> SettingsScreen(
                    personaName, { personaName = it; prefs.edit().putString("persona_name", it).apply() },
                    personaStyle, { personaStyle = it; prefs.edit().putString("persona_style", it).apply() },
                    personaRules, { personaRules = it; prefs.edit().putString("persona_rules", it).apply() },
                    memoryFacts, memoryDraft, { memoryDraft = it },
                    addMemory = {
                        val fact = memoryDraft.trim()
                        if (fact.isNotEmpty()) {
                            memoryFacts = memoryFacts + fact
                            saveMemory(prefs, memoryFacts)
                            memoryDraft = ""
                        }
                    },
                    removeMemory = { fact -> memoryFacts = memoryFacts.filterNot { it == fact }; saveMemory(prefs, memoryFacts) },
                    onBack = { showSettings = false },
                    onApply = {
                        if (modelLoaded && modelPath != null && !busy) scope.launch {
                            try {
                                busy = true
                                withContext(Dispatchers.IO) { engine.cleanUp() }
                                engine.loadModel(modelPath!!)
                                engine.setSystemPrompt(buildSystemPrompt(personaName, personaStyle, personaRules, memoryFacts, messages.toList()))
                                status = "Характер и память применены."
                            } catch (e: Exception) { error = "Не удалось применить настройки: " + e.message }
                            finally { busy = false }
                        }
                    },
                    onModel = { if (!busy) modelPicker.launch(arrayOf("*/*")) },
                    modelName = modelName,
                    onExport = { exportPicker.launch("LUMI-chat.txt") }
                )
                showHistory -> HistoryScreen(chats, activeId, onBack = { showHistory = false }, onNew = { makeNewChat() }, onSelect = { chat ->
                    persistCurrent()
                    activeId = chat.id
                    messages.clear()
                    messages.addAll(chat.messages)
                    attachments.clear()
                    showHistory = false
                    error = null
                    if (modelLoaded && modelPath != null) {
                        busy = true
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { engine.cleanUp() }
                                engine.loadModel(modelPath!!)
                                engine.setSystemPrompt(buildSystemPrompt(personaName, personaStyle, personaRules, memoryFacts, messages.toList()))
                            } catch (e: Exception) {
                                modelLoaded = false
                                error = "Не удалось восстановить контекст модели: ${e.message}"
                            } finally {
                                busy = false
                            }
                        }
                    }
                }, onDelete = { chat ->
                    chats = chats.filterNot { it.id == chat.id }
                    saveChats(prefs, chats)
                    if (chat.id == activeId) {
                        messages.clear()
                        attachments.clear()
                        activeId = UUID.randomUUID().toString()
                        showHistory = false
                        if (modelLoaded && modelPath != null) {
                            busy = true
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) { engine.cleanUp() }
                                    engine.loadModel(modelPath!!)
                                    engine.setSystemPrompt(buildSystemPrompt(personaName, personaStyle, personaRules, memoryFacts, emptyList()))
                                } catch (e: Exception) {
                                    modelLoaded = false
                                    error = "Не удалось очистить контекст удалённого чата: ${e.message}"
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    }
                })
                else -> Column(Modifier.fillMaxSize().padding(top = 8.dp, start = 16.dp, end = 16.dp, bottom = 10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { showHistory = true }, enabled = !busy) { Icon(Icons.Default.Chat, "История чатов", tint = White) }
                        Column(Modifier.padding(start = 4.dp)) {
                            Text(personaName, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                            Text(if (modelLoaded) "${modelName ?: "GGUF"} · Локально" else "Локальный ИИ · модель не выбрана", color = Muted, fontSize = 11.sp)
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { makeNewChat() }, enabled = !busy) { Icon(Icons.Default.Add, "Новый чат", tint = White) }
                        IconButton(onClick = { showSettings = true }, enabled = !busy) { Icon(Icons.Default.Settings, "Настройки", tint = White) }
                        IconButton(onClick = { exportPicker.launch("LUMI-chat.txt") }) { Icon(Icons.Default.Save, "Экспорт", tint = White) }
                    }
                    HorizontalDivider(color = Line)
                    if (messages.isEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.size(70.dp).background(Panel, RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) {
                                    Text("L", fontSize = 34.sp, fontWeight = FontWeight.Light)
                                }
                                Spacer(Modifier.height(20.dp))
                                Text("Твой интеллект. Твоё пространство.", fontSize = 21.sp)
                                Spacer(Modifier.height(8.dp))
                                Text(if (modelLoaded) "Модель готова к работе офлайн." else "Добавь GGUF-модель, чтобы начать.", color = Muted, fontSize = 13.sp)
                                Text(status, color = Muted, fontSize = 11.sp)
                                Spacer(Modifier.height(18.dp))
                                OutlinedButton(onClick = { modelPicker.launch(arrayOf("*/*")) }) {
                                    Icon(Icons.Default.FolderOpen, null); Spacer(Modifier.width(8.dp)); Text("Добавить модель")
                                }
                            }
                        }
                    } else {
                        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            items(messages) { MessageBubble(it, personaName) }
                            if (busy) item { Text("$personaName думает…", color = Muted, fontSize = 13.sp) }
                        }
                    }
                    if (attachments.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(attachments.joinToString(" · ") { it.name.take(18) }, color = Muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                            TextButton(onClick = { attachments.clear(); attachedInfo = "" }) { Text("Очистить") }
                        }
                    }
                    if (attachedInfo.isNotBlank()) Text(attachedInfo, color = Muted, fontSize = 10.sp, modifier = Modifier.padding(bottom = 5.dp))
                    error?.let { Text(it, color = Color(0xFFFF8585), fontSize = 12.sp, modifier = Modifier.padding(bottom = 7.dp)) }
                    Row(
                        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(28.dp)).padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { attachmentPicker.launch(arrayOf("*/*")) }, enabled = !busy) {
                            Icon(Icons.Default.AttachFile, "Прикрепить фото или файл", tint = Muted)
                        }
                        BasicTextField(
                            value = draft, onValueChange = { draft = it },
                            modifier = Modifier.weight(1f).padding(vertical = 12.dp, horizontal = 5.dp),
                            enabled = modelLoaded && !busy,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = White, fontSize = 15.sp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = {
                                submitPrompt(draft, attachments.toList(), messages, engine, scope, personaName, personaStyle, personaRules, memoryFacts,
                                    { draft = it }, { busy = it }, { error = it }, { persistCurrent() }, { fact -> memoryFacts = (memoryFacts + fact).distinct(); saveMemory(prefs, memoryFacts) })
                            }),
                            decorationBox = { inner -> Box { if (draft.isEmpty()) Text("Спросить ${personaName}", color = Muted); inner() } }
                        )
                        IconButton(
                            enabled = modelLoaded && draft.isNotBlank() && !busy,
                            onClick = {
                                submitPrompt(draft, attachments.toList(), messages, engine, scope, personaName, personaStyle, personaRules, memoryFacts,
                                    { draft = it }, { busy = it }, { error = it }, { persistCurrent() }, { fact -> memoryFacts = (memoryFacts + fact).distinct(); saveMemory(prefs, memoryFacts) })
                            }
                        ) { Icon(Icons.Default.Send, "Отправить", tint = White) }
                    }
                    Text("Встроенный llama.cpp · данные остаются на устройстве", color = Muted, fontSize = 10.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp))
                }
            }
        }
    }
}

private fun submitPrompt(
    draft: String, attachments: List<LumiAttachment>, messages: MutableList<ChatMessage>,
    engine: InferenceEngine, scope: kotlinx.coroutines.CoroutineScope,
    personaName: String, personaStyle: String, personaRules: String, memory: List<String>,
    clearDraft: (String) -> Unit, setBusy: (Boolean) -> Unit, setError: (String?) -> Unit,
    persist: () -> Unit, rememberFact: (String) -> Unit
) {
    val raw = draft.trim()
    if (raw.isEmpty()) return
    clearDraft("")
    val fileContext = attachments.mapNotNull { a ->
        if (a.extractedText.isNotBlank()) "\n\n[Файл: ${a.name}]\n${a.extractedText}" else null
    }.joinToString("")
    val imageNote = attachments.filter { it.mime.startsWith("image/") }.joinToString { it.name }
    val prompt = raw + fileContext + if (imageNote.isNotBlank()) "\n\n[Прикреплены изображения: $imageNote. Если у модели нет vision-возможностей, честно сообщи, что не можешь прочитать изображение.]" else ""
    val rememberPrefix = Regex("^(запомни|сохрани в память)[: ,]+", RegexOption.IGNORE_CASE)
    val cleanPrompt = rememberPrefix.replace(raw, "").trim().removePrefix("что").trim().trimStart(',').trim()
    if (rememberPrefix.containsMatchIn(raw) && cleanPrompt.isNotBlank()) rememberFact(cleanPrompt)
    val storedAttachments = attachments.joinToString("\n") { a ->
        if (a.extractedText.isNotBlank()) "[Файл: " + a.name + "]\n" + a.extractedText else "[Вложение: " + a.name + "]"
    }
    messages.add(ChatMessage("user", if (storedAttachments.isBlank()) raw else raw + "\n\n" + storedAttachments))
    messages.add(ChatMessage("assistant", ""))
    val answerIndex = messages.lastIndex
    setBusy(true); setError(null)
    scope.launch {
        try {
            val output = StringBuilder()
            var tokensSinceSave = 0
            engine.sendUserPrompt(prompt, predictLength = 640).collect { token ->
                output.append(token)
                messages[answerIndex] = ChatMessage("assistant", output.toString())
                tokensSinceSave++
                if (tokensSinceSave >= 16) {
                    persist()
                    tokensSinceSave = 0
                }
            }
        } catch (e: Exception) {
            setError(e.message ?: "Ошибка локальной генерации.")
            if (messages[answerIndex].content.isBlank()) messages[answerIndex] = ChatMessage("assistant", "Не удалось получить ответ.")
        } finally { setBusy(false); persist() }
    }
}

private fun buildSystemPrompt(name: String, style: String, rules: String, memory: List<String>, history: List<ChatMessage> = emptyList()): String {
    val facts = if (memory.isEmpty()) "Пока нет сохранённых фактов." else memory.joinToString("\n") { "- " + it }
    val transcript = history.takeLast(24).joinToString("\n") { (if (it.role == "user") "Пользователь" else name) + ": " + it.content }.takeLast(12000)
    val historyBlock = if (transcript.isBlank()) "Это начало нового диалога." else "Контекст предыдущего диалога. Продолжай его естественно:\n" + transcript
    return "Тебя зовут " + name + ". Ты работаешь локально на устройстве пользователя.\nХарактер: " + style + "\nДополнительные правила: " + rules + "\nДолговременная память пользователя (используй только когда уместно):\n" + facts + "\n" + historyBlock + "\nОтвечай на языке пользователя. Не выдумывай, что видел вложения, если их содержимое тебе недоступно."
}

@Composable
private fun MessageBubble(message: ChatMessage, assistantName: String) {
    val user = message.role == "user"
    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (user) Alignment.End else Alignment.Start) {
        Text(if (user) "ТЫ" else assistantName.uppercase(), color = Muted, fontSize = 10.sp, letterSpacing = 1.sp)
        Spacer(Modifier.height(4.dp))
        Text(message.content, color = White, fontSize = 15.sp, lineHeight = 23.sp,
            modifier = Modifier.fillMaxWidth(if (user) 0.88f else 1f)
                .then(if (user) Modifier.background(Color(0xFF252525), RoundedCornerShape(18.dp)).padding(14.dp) else Modifier.padding(vertical = 5.dp)))
    }
}

@Composable
private fun HistoryScreen(
    chats: List<LumiChat>, activeId: String, onBack: () -> Unit, onNew: () -> Unit,
    onSelect: (LumiChat) -> Unit, onDelete: (LumiChat) -> Unit
) {
    Column(Modifier.fillMaxSize().padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Назад") }
            Text("История чатов", fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onNew) { Icon(Icons.Default.Add, "Новый чат") }
        }
        HorizontalDivider(color = Line)
        if (chats.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Здесь будут сохранённые диалоги.", color = Muted) }
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
            items(chats) { chat ->
                Row(Modifier.fillMaxWidth().background(if (chat.id == activeId) Panel else Night, RoundedCornerShape(14.dp))
                    .clickable { onSelect(chat) }.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(chat.title, color = White, maxLines = 1, fontSize = 14.sp)
                        Text(chat.messages.lastOrNull()?.content?.take(65) ?: "Пустой чат", color = Muted, maxLines = 1, fontSize = 11.sp)
                    }
                    IconButton(onClick = { onDelete(chat) }) { Icon(Icons.Default.Delete, "Удалить чат", tint = Muted) }
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen(
    name: String, setName: (String) -> Unit, style: String, setStyle: (String) -> Unit,
    rules: String, setRules: (String) -> Unit, memory: List<String>, memoryDraft: String,
    setMemoryDraft: (String) -> Unit, addMemory: () -> Unit, removeMemory: (String) -> Unit,
    onBack: () -> Unit, onApply: () -> Unit, onModel: () -> Unit, modelName: String?, onExport: () -> Unit
) {
    Column(Modifier.fillMaxSize().padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Назад") }
            Text("Настройки LUMI", fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
        }
        HorizontalDivider(color = Line)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
            item {
                SectionTitle("ХАРАКТЕР ИМЕНИ")
                SettingField("Имя ИИ", name, setName, singleLine = true)
                SettingField("Характер", style, setStyle)
                SettingField("Дополнительные инструкции", rules, setRules)
                OutlinedButton(onClick = onApply) { Text("Применить характер и память") }
            }
            item {
                SectionTitle("ДОЛГОВРЕМЕННАЯ ПАМЯТЬ")
                Text("Факты хранятся только в памяти приложения на этом телефоне. Добавляй и удаляй их вручную.", color = Muted, fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicTextField(value = memoryDraft, onValueChange = setMemoryDraft, modifier = Modifier.weight(1f)
                        .background(Panel, RoundedCornerShape(12.dp)).padding(12.dp), textStyle = MaterialTheme.typography.bodyMedium.copy(color = White),
                        decorationBox = { inner -> Box { if (memoryDraft.isEmpty()) Text("Например: я изучаю электронику", color = Muted); inner() } })
                    IconButton(onClick = addMemory) { Icon(Icons.Default.Add, "Добавить факт") }
                }
                memory.forEach { fact ->
                    Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(fact, Modifier.weight(1f).padding(vertical = 10.dp), fontSize = 13.sp)
                        IconButton(onClick = { removeMemory(fact) }) { Icon(Icons.Default.Delete, "Удалить факт", tint = Muted) }
                    }
                }
            }
            item {
                SectionTitle("МОДЕЛЬ И ДАННЫЕ")
                Text(modelName ?: "Модель не выбрана", color = Muted, fontSize = 13.sp)
                OutlinedButton(onClick = onModel) { Icon(Icons.Default.FolderOpen, null); Spacer(Modifier.width(8.dp)); Text("Выбрать GGUF") }
                OutlinedButton(onClick = onExport) { Icon(Icons.Default.Save, null); Spacer(Modifier.width(8.dp)); Text("Экспортировать текущий чат") }
                Text("Импорт .gguf · история чатов · локальная память · вложения", color = Muted, fontSize = 11.sp)
            }
            item {
                SectionTitle("ИНТЕГРАЦИИ ANDROID")
                Text("LUMI принимает текст и файлы через системное меню «Поделиться». Это работает офлайн, если само приложение-источник передаёт данные локально. Управлять произвольными приложениями без их разрешений Android не позволяет.", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, color = Muted, fontSize = 10.sp, letterSpacing = 1.5.sp, modifier = Modifier.padding(top = 8.dp, bottom = 3.dp))
}

@Composable
private fun SettingField(label: String, value: String, onChange: (String) -> Unit, singleLine: Boolean = false) {
    Column {
        Text(label, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 5.dp))
        BasicTextField(value = value, onValueChange = onChange, singleLine = singleLine,
            modifier = Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(12.dp),
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = White))
    }
}

private fun readTextLimited(file: File, maxChars: Int): String {
    return file.bufferedReader().use { reader ->
        val result = StringBuilder(minOf(maxChars, 4096))
        val buffer = CharArray(4096)
        while (result.length < maxChars) {
            val count = reader.read(buffer, 0, minOf(buffer.size, maxChars - result.length))
            if (count <= 0) break
            result.append(buffer, 0, count)
        }
        result.toString()
    }
}

private fun queryName(context: android.content.Context, uri: Uri): String? {
    return context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    }
}

private fun loadChats(prefs: android.content.SharedPreferences): List<LumiChat> {
    return try {
        val array = JSONArray(prefs.getString("chats", "[]"))
        (0 until array.length()).map { i ->
            val obj = array.getJSONObject(i)
            val msgs = obj.optJSONArray("messages") ?: JSONArray()
            val list = (0 until msgs.length()).map { j ->
                val m = msgs.getJSONObject(j); ChatMessage(m.optString("role"), m.optString("content"))
            }
            LumiChat(obj.optString("id"), obj.optString("title", "Чат"), list, obj.optLong("updated"))
        }.sortedByDescending { it.updated }
    } catch (_: Exception) { emptyList() }
}

private fun saveChats(prefs: android.content.SharedPreferences, chats: List<LumiChat>) {
    val array = JSONArray()
    chats.take(100).forEach { chat ->
        val obj = JSONObject().put("id", chat.id).put("title", chat.title).put("updated", chat.updated)
        val msgs = JSONArray()
        chat.messages.forEach { msgs.put(JSONObject().put("role", it.role).put("content", it.content)) }
        obj.put("messages", msgs); array.put(obj)
    }
    prefs.edit().putString("chats", array.toString()).apply()
}

private fun loadMemory(prefs: android.content.SharedPreferences): List<String> {
    return try {
        val array = JSONArray(prefs.getString("memory", "[]"))
        (0 until array.length()).map { array.getString(it) }
    } catch (_: Exception) { emptyList() }
}

private fun saveMemory(prefs: android.content.SharedPreferences, facts: List<String>) {
    val array = JSONArray()
    facts.distinct().take(100).forEach { array.put(it) }
    prefs.edit().putString("memory", array.toString()).apply()
}


@Composable
private fun UpdatePrompt() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var updateUrl by remember { mutableStateOf<String?>(null) }
    var updateVersion by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(true) }
    var downloading by remember { mutableStateOf(false) }
    var updateError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        try {
            val release = withContext(Dispatchers.IO) {
                val connection = (URL("https://api.github.com/repos/kirril2616-creator/LUMI/releases/latest").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10000
                    readTimeout = 10000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "LUMI-Android")
                }
                try {
                    if (connection.responseCode !in 200..299) throw IllegalStateException("GitHub вернул HTTP ${connection.responseCode}")
                    JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                } finally { connection.disconnect() }
            }
            val latest = release.optString("tag_name").removePrefix("v")
            val current = BuildConfig.VERSION_NAME
            fun versionParts(value: String) = value.split(".").map { it.toIntOrNull() ?: 0 }
            val newer = versionParts(latest).zip(versionParts(current)).firstOrNull { it.first != it.second }?.let { it.first > it.second }
                ?: (versionParts(latest).size > versionParts(current).size)
            if (latest.isNotBlank() && newer) {
                val assets = release.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        if (asset.optString("name").endsWith(".apk", true)) {
                            updateVersion = latest
                            updateUrl = asset.optString("browser_download_url")
                            break
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Update checks are optional; offline use must remain uninterrupted.
        } finally { checking = false }
    }

    if (updateUrl != null) {
        AlertDialog(
            onDismissRequest = { if (!downloading) updateUrl = null },
            title = { Text("Доступно обновление LUMI") },
            text = {
                Column {
                    Text("Новая версия: $updateVersion")
                    if (downloading) Text("Загружаю APK…")
                    updateError?.let { Text(it, color = Color(0xFFFF8585)) }
                }
            },
            confirmButton = {
                TextButton(enabled = !downloading, onClick = {
                    scope.launch {
                        downloading = true
                        updateError = null
                        try {
                            if (android.os.Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
                                context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName)))
                                updateError = "Разреши установку для LUMI, затем снова открой приложение."
                                downloading = false
                                return@launch
                            }
                            val apk = withContext(Dispatchers.IO) {
                                val directory = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                                    ?: throw IllegalStateException("Папка загрузок недоступна.")
                                if (!directory.exists()) directory.mkdirs()
                                val file = File(directory, "lumi-update.apk")
                                val connection = (URL(updateUrl!!).openConnection() as HttpURLConnection).apply {
                                    connectTimeout = 15000
                                    readTimeout = 60000
                                    instanceFollowRedirects = true
                                }
                                try {
                                    if (connection.responseCode !in 200..299) throw IllegalStateException("Не удалось скачать APK: HTTP ${connection.responseCode}")
                                    connection.inputStream.use { input -> file.outputStream().use { output -> input.copyTo(output) } }
                                } finally { connection.disconnect() }
                                if (!file.isFile || file.length() < 1_000_000L) throw IllegalStateException("Скачанный APK выглядит неполным.")
                                file
                            }
                            val apkUri = FileProvider.getUriForFile(context, context.packageName + ".updates", apk)
                            val install = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(apkUri, "application/vnd.android.package-archive")
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(install)
                            updateUrl = null
                        } catch (e: Exception) {
                            updateError = e.message ?: "Не удалось установить обновление."
                        } finally { downloading = false }
                    }
                }) { Text(if (downloading) "Загрузка…" else "Обновить") }
            },
            dismissButton = { TextButton(enabled = !downloading, onClick = { updateUrl = null }) { Text("Позже") } }
        )
    }
}
