package com.lumi.assistant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import com.arm.aichat.AiChat
import com.arm.aichat.InferenceEngine
import com.lumi.assistant.core.ChatMessage
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import java.io.File

private val Night = Color(0xFF08090B)
private val Panel = Color(0xFF15171B)
private val Muted = Color(0xFF9298A3)
private val White = Color(0xFFF4F5F7)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { LumiApp() }
    }
}

@Composable
private fun LumiApp() {
    val context = LocalContext.current
    val engine = remember { AiChat.getInferenceEngine(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val messages = remember { mutableStateListOf<ChatMessage>() }
    var draft by remember { mutableStateOf("") }
    var modelName by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Выбери GGUF-модель, чтобы начать.") }
    var error by remember { mutableStateOf<String?>(null) }
    var modelLoaded by remember { mutableStateOf(false) }

    val modelPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                error = null
                status = "Копирую модель в память LUMI…"
                try {
                    val modelDir = File(context.filesDir, "models").apply { mkdirs() }
                    val modelFile = File(modelDir, "active-model.gguf")
                    val input = context.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("Не удалось открыть выбранный файл.")
                    input.use { source ->
                        modelFile.outputStream().use { target -> source.copyTo(target) }
                    }

                    status = "Запускаю встроенный движок…"
                    val readyState = withTimeout(120_000) {
                        engine.state.first {
                            it is InferenceEngine.State.Initialized || it is InferenceEngine.State.Error
                        }
                    }
                    if (readyState is InferenceEngine.State.Error) {
                        throw readyState.exception
                    }

                    status = "Загружаю модель в LUMI…"
                    engine.loadModel(modelFile.absolutePath)
                    engine.setSystemPrompt(
                        "Ты LUMI — локальный ИИ-помощник. Отвечай на русском языке, ясно, точно и доброжелательно."
                    )
                    modelName = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')
                        ?.takeIf { it.isNotBlank() } ?: "Локальная GGUF-модель"
                    modelLoaded = true
                    status = "Модель загружена. Генерация работает на этом устройстве."
                } catch (e: Exception) {
                    error = e.message ?: "Не удалось загрузить модель."
                    status = "Загрузка не завершена."
                    modelLoaded = false
                } finally {
                    busy = false
                }
            }
        }
    }

    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = Night, contentColor = White) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.size(42.dp).background(Panel, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("✦", fontSize = 23.sp)
                    }
                    Column(modifier = Modifier.padding(start = 11.dp)) {
                        Text("LUMI", fontSize = 20.sp)
                        Text("ON-DEVICE AI", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(
                        enabled = !busy,
                        onClick = { modelPicker.launch(arrayOf("*/*")) }
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = "Выбрать модель", tint = White)
                    }
                }

                Spacer(Modifier.height(12.dp))

                Column(
                    modifier = Modifier.fillMaxWidth()
                        .background(Panel, RoundedCornerShape(16.dp))
                        .padding(12.dp)
                ) {
                    Text(modelName ?: "Модель не выбрана", color = White, fontSize = 13.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(status, color = Muted, fontSize = 11.sp)
                    if (!modelLoaded) {
                        Spacer(Modifier.height(8.dp))
                        Button(
                            enabled = !busy,
                            onClick = { modelPicker.launch(arrayOf("*/*")) }
                        ) {
                            Text("Выбрать GGUF-модель")
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                if (messages.isEmpty()) {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("✧", fontSize = 58.sp, color = White)
                            Spacer(Modifier.height(12.dp))
                            Text("Привет. Я LUMI.", fontSize = 25.sp)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                if (modelLoaded) "Модель работает прямо на телефоне."
                                else "Выбери локальную GGUF-модель.",
                                color = Muted,
                                fontSize = 13.sp
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(messages) { message -> MessageBubble(message) }
                        if (busy && modelLoaded) {
                            item { Text("LUMI думает…", color = Muted, fontSize = 13.sp) }
                        }
                    }
                }

                error?.let {
                    Text(it, color = Color(0xFFFF8585), fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth()
                        .background(Panel, RoundedCornerShape(28.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                        enabled = modelLoaded && !busy,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = White),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = {
                            sendMessage(draft, messages, engine, scope, { draft = it }, { busy = it }, { error = it })
                        }),
                        decorationBox = { inner ->
                            Box {
                                if (draft.isEmpty()) Text("Напиши сообщение…", color = Muted)
                                inner()
                            }
                        }
                    )
                    IconButton(
                        enabled = modelLoaded && draft.isNotBlank() && !busy,
                        onClick = {
                            sendMessage(draft, messages, engine, scope, { draft = it }, { busy = it }, { error = it })
                        }
                    ) {
                        Icon(Icons.Default.Send, contentDescription = "Отправить", tint = White)
                    }
                }
                Text(
                    "Встроенный llama.cpp • без отдельного сервера",
                    color = Muted,
                    fontSize = 10.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 9.dp)
                )
            }
        }
    }
}

private fun sendMessage(
    draft: String,
    messages: MutableList<ChatMessage>,
    engine: InferenceEngine,
    scope: kotlinx.coroutines.CoroutineScope,
    clearDraft: (String) -> Unit,
    setBusy: (Boolean) -> Unit,
    setError: (String?) -> Unit
) {
    val text = draft.trim()
    if (text.isEmpty()) return
    clearDraft("")
    messages.add(ChatMessage("user", text))
    messages.add(ChatMessage("assistant", ""))
    val assistantIndex = messages.lastIndex
    setBusy(true)
    setError(null)
    scope.launch {
        try {
            val reply = StringBuilder()
            engine.sendUserPrompt(text, predictLength = 512).collect { token ->
                reply.append(token)
                messages[assistantIndex] = ChatMessage("assistant", reply.toString())
            }
        } catch (e: Exception) {
            setError(e.message ?: "Ошибка локальной генерации.")
            if (messages[assistantIndex].content.isBlank()) {
                messages[assistantIndex] = ChatMessage("assistant", "Не удалось получить ответ.")
            }
        } finally {
            setBusy(false)
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage) {
    val isUser = message.role == "user"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(0.88f)
                .background(if (isUser) Color(0xFF252932) else Panel, RoundedCornerShape(18.dp))
                .padding(14.dp)
        ) {
            Text(if (isUser) "ТЫ" else "LUMI", color = Muted, fontSize = 10.sp, letterSpacing = 1.sp)
            Spacer(Modifier.height(5.dp))
            Text(message.content, color = White, fontSize = 15.sp)
        }
    }
}
