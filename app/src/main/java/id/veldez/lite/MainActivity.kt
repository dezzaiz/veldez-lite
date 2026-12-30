package id.veldez.lite

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.veldez.lite.agent.AgentEngine
import id.veldez.lite.data.*
import id.veldez.lite.executor.*
import id.veldez.lite.ui.SettingsDialog
import id.veldez.lite.ui.VeldezLiteTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            VeldezLiteApp()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VeldezLiteApp() {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val localExecutor = remember { LocalExecutor(context) }
    val agentEngine = remember { AgentEngine() }
    val scope = rememberCoroutineScope()

    var settings by remember { mutableStateOf(store.load()) }
    var showSettings by remember { mutableStateOf(false) }
    var inputText by remember { mutableStateOf("") }
    var chatItems by remember { mutableStateOf<List<ChatItem>>(emptyList()) }
    val apiHistory = remember { mutableListOf<JSONObject>() }
    var runningJob by remember { mutableStateOf<Job?>(null) }

    var pendingApproval by remember { mutableStateOf<PendingApproval?>(null) }
    var approvalDeferred by remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) }

    val listState = rememberLazyListState()

    fun buildExecutor(s: AppSettings): ToolExecutor = when (s.activeBackend) {
        BackendType.LOCAL -> localExecutor
        BackendType.PTERODACTYL -> PterodactylExecutor(s)
        BackendType.VPS_SSH -> SshExecutor(
            host = s.sshHost,
            port = s.sshPort,
            user = s.sshUser,
            password = s.sshPassword,
            privateKey = s.sshPrivateKey,
            workDir = s.sshWorkDir,
            label = "VPS · ${s.sshHost.ifBlank { "ssh" }}"
        )
        BackendType.BOXD -> BoxdExecutor(s)
    }

    val activeExecutor = remember(settings) { buildExecutor(settings) }

    fun sendMessage() {
        val text = inputText.trim()
        if (text.isBlank() || runningJob?.isActive == true) return
        if (settings.apiKey.isBlank()) {
            showSettings = true
            return
        }
        inputText = ""
        val userMsg = ChatItem(id = UUID.randomUUID().toString(), role = "user", content = text)
        val assistantId = UUID.randomUUID().toString()
        val assistantPlaceholder = ChatItem(id = assistantId, role = "assistant", isStreaming = true)
        chatItems = chatItems + userMsg + assistantPlaceholder
        apiHistory.add(JSONObject().put("role", "user").put("content", text))

        runningJob = scope.launch {
            try {
                agentEngine.runLoop(
                    settings = settings,
                    executor = activeExecutor,
                    historyMessages = apiHistory,
                    onAssistantUpdate = { content, reasoning, tools ->
                        chatItems = chatItems.map { item ->
                            if (item.id == assistantId) {
                                item.copy(content = content, reasoning = reasoning, toolCalls = tools, isStreaming = true)
                            } else item
                        }
                    },
                    requestApproval = { toolName, summary, detail ->
                        val def = CompletableDeferred<Boolean>()
                        approvalDeferred = def
                        pendingApproval = PendingApproval(toolName, summary, detail)
                        val result = def.await()
                        pendingApproval = null
                        approvalDeferred = null
                        result
                    }
                )
                chatItems = chatItems.map { if (it.id == assistantId) it.copy(isStreaming = false) else it }
            } catch (e: Exception) {
                chatItems = chatItems.map { item ->
                    if (item.id == assistantId) {
                        val err = if (item.content.isBlank()) "Error: ${e.message}" else "${item.content}\n\n[Stopped: ${e.message}]"
                        item.copy(content = err, isStreaming = false)
                    } else item
                }
            }
        }
    }

    VeldezLiteTheme(darkTheme = settings.darkTheme) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = {
                        Column {
                            Text("Veldez Lite", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF22C55E))
                                )
                                Text(
                                    text = "${activeExecutor.label} · ${settings.model}",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            runningJob?.cancel()
                            chatItems = emptyList()
                            apiHistory.clear()
                        }) {
                            Icon(Icons.Default.Add, contentDescription = "New Chat")
                        }
                        IconButton(onClick = { showSettings = true }) {
                            Icon(Icons.Default.Settings, contentDescription = "Settings")
                        }
                    }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .imePadding()
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    if (chatItems.isEmpty()) {
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Veldez Lite Agent", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                    Text(
                                        "Backend aktif: ${activeExecutor.label}\nEndpoint: ${settings.apiBaseUrl}\n\nBuka ikon Settings di kanan atas untuk isi API key vd_ / svd_ atau ganti backend antara Local, Pterodactyl Panel, VPS SSH, dan boxd.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    items(chatItems, key = { it.id }) { item ->
                        ChatBubble(item)
                    }
                }

                // Pending approval bar when Auto-approving is OFF
                pendingApproval?.let { req ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Izin Eksekusi: ${req.summary}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text(req.detail.take(220), fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { approvalDeferred?.complete(true) }) { Text("Izinkan") }
                                OutlinedButton(onClick = { approvalDeferred?.complete(false) }) { Text("Tolak") }
                            }
                        }
                    }
                }

                // Auto-approving pill (DSH Go style)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = if (settings.autoApprove) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
                        modifier = Modifier.clickable {
                            val updated = settings.copy(autoApprove = !settings.autoApprove)
                            settings = updated
                            store.save(updated)
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (settings.autoApprove) Icons.Default.Check else Icons.Default.Close,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (settings.autoApprove) "Auto-approving" else "Manual approve",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    if (runningJob?.isActive == true) {
                        TextButton(onClick = { runningJob?.cancel() }) {
                            Text("Stop", color = Color(0xFFDC2626), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // Input Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = { Text("Tulis perintah untuk agent...") },
                        shape = RoundedCornerShape(24.dp),
                        maxLines = 4,
                        modifier = Modifier.weight(1f)
                    )
                    FilledIconButton(
                        onClick = { sendMessage() },
                        enabled = inputText.isNotBlank() && runningJob?.isActive != true,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Send")
                    }
                }
            }
        }

        if (showSettings) {
            SettingsDialog(
                initial = settings,
                localExecutor = localExecutor,
                onDismiss = { showSettings = false },
                onSave = { updated ->
                    settings = updated
                    store.save(updated)
                    showSettings = false
                }
            )
        }
    }
}

@Composable
private fun ChatBubble(item: ChatItem) {
    if (item.role == "user") {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Surface(
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.widthIn(max = 310.dp)
            ) {
                Text(item.content, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), fontSize = 15.sp)
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (item.reasoning.isNotBlank()) {
            var expanded by remember { mutableStateOf(false) }
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text(
                        text = if (expanded) "Thinking (sembunyikan)" else "Thinking (${item.reasoning.length} chars · ketuk untuk lihat)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    AnimatedVisibility(visible = expanded) {
                        Text(
                            text = item.reasoning,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }
        }

        item.toolCalls.forEach { tc ->
            var showOut by remember { mutableStateOf(false) }
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showOut = !showOut }
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = when {
                                tc.isRunning -> "⏳"
                                tc.isDenied -> "⛔"
                                tc.isError -> "⚠️"
                                else -> ">_"
                            },
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = tc.summary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    AnimatedVisibility(visible = showOut && tc.output.isNotBlank()) {
                        Text(
                            text = tc.output,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }
        }

        if (item.content.isNotBlank()) {
            Text(
                text = item.content,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                color = MaterialTheme.colorScheme.onBackground
            )
        } else if (item.isStreaming) {
            Text("Sedang berpikir...", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
