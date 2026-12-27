package com.lumi.assistant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumi.assistant.core.ChatMessage
import com.lumi.assistant.core.LocalAiClient
import kotlinx.coroutines.launch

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
    var serverUrl by remember { mutableStateOf("http://127.0.0.1:11434/v1") }
    var showSettings by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val messages = remember { mutableStateListOf<ChatMessage>() }
    val scope = rememberCoroutineScope()
    val client = remember { LocalAiClient() }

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
                        Text("LOCAL AI", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings", tint = White)
                    }
                }

                Spacer(Modifier.height(18.dp))

                if (messages.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("✧", fontSize = 58.sp, color = White)
                            Spacer(Modifier.height(12.dp))
                            Text("Привет. Я LUMI.", fontSize = 25.sp)
                            Spacer(Modifier.height(6.dp))
                            Text("Локальный ИИ. Твои данные остаются у тебя.", color = Muted, fontSize = 13.sp)
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(messages) { message -> MessageBubble(message) }
                        if (busy) {
                            item { Text("LUMI думает…", color = Muted, fontSize = 13.sp) }
                        }
                    }
                }

                error?.let {
                    Text(it, color = Color(0xFFFF8585), fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(28.dp)).padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                        enabled = !busy,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = White),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { submitMessage(draft, messages, serverUrl, client, scope, { draft = it }, { busy = it }, { error = it }) }),
                        decorationBox = { inner ->
                            Box {
                                if (draft.isEmpty()) Text("Напиши сообщение…", color = Muted)
                                inner()
                            }
                        }
                    )
                    IconButton(
                        enabled = draft.isNotBlank() && !busy,
                        onClick = { submitMessage(draft, messages, serverUrl, client, scope, { draft = it }, { busy = it }, { error = it }) }
                    ) {
                        Icon(Icons.Default.Send, contentDescription = "Send", tint = White)
                    }
                }
                Text(
                    "Локальный сервер • " + serverUrl.removeSuffix("/v1"),
                    color = Muted,
                    fontSize = 10.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 9.dp)
                )
            }
        }

        if (showSettings) {
            AlertDialog(
                onDismissRequest = { showSettings = false },
                containerColor = Panel,
                title = { Text("Настройки LUMI", color = White) },
                text = {
                    Column {
                        Text("OpenAI-compatible API base URL", color = Muted, fontSize = 12.sp)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = serverUrl,
                            onValueChange = { serverUrl = it.trim() },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = White)
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Для сервера на этом же телефоне используй 127.0.0.1. Адрес 0.0.0.0 предназначен для прослушивания, а не для подключения.",
                            color = Muted,
                            fontSize = 11.sp
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showSettings = false }) { Text("Готово", color = White) }
                }
            )
        }
    }
}

private fun submitMessage(
    draft: String,
    messages: MutableList<ChatMessage>,
    serverUrl: String,
    client: LocalAiClient,
    scope: kotlinx.coroutines.CoroutineScope,
    clearDraft: (String) -> Unit,
    setBusy: (Boolean) -> Unit,
    setError: (String?) -> Unit
) {
    val text = draft.trim()
    if (text.isEmpty()) return
    clearDraft("")
    messages.add(ChatMessage("user", text))
    setBusy(true)
    setError(null)
    scope.launch {
        try {
            val reply = client.send(serverUrl, messages.toList())
            messages.add(ChatMessage("assistant", reply))
        } catch (e: Exception) {
            setError(e.message ?: "Не удалось связаться с локальным сервером.")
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
