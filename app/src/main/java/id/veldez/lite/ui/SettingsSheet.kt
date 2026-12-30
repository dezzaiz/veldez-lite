package id.veldez.lite.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.veldez.lite.data.AppSettings
import id.veldez.lite.data.BackendType
import id.veldez.lite.executor.LocalExecutor
import id.veldez.lite.network.VeldezApi
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsDialog(
    initial: AppSettings,
    localExecutor: LocalExecutor,
    onDismiss: () -> Unit,
    onSave: (AppSettings) -> Unit
) {
    var s by remember { mutableStateOf(initial) }
    var statusText by remember { mutableStateOf("") }
    var fetchedModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var alpineInstalled by remember { mutableStateOf(localExecutor.isAlpineDownloaded()) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Veldez Lite Settings", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("API & Model", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = s.apiBaseUrl,
                    onValueChange = { s = s.copy(apiBaseUrl = it) },
                    label = { Text("API Base URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = s.apiKey,
                    onValueChange = { s = s.copy(apiKey = it) },
                    label = { Text("API Key (vd_ / svd_)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = s.model,
                    onValueChange = { s = s.copy(model = it) },
                    label = { Text("Model ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        scope.launch {
                            statusText = "Mengambil daftar model..."
                            VeldezApi.fetchModels(s.apiBaseUrl, s.apiKey)
                                .onSuccess {
                                    fetchedModels = it
                                    statusText = "${it.size} model ditemukan"
                                }
                                .onFailure { statusText = "Gagal: ${it.message}" }
                        }
                    }) { Text("Fetch Models") }
                    OutlinedButton(onClick = {
                        scope.launch {
                            statusText = "Cek kuota..."
                            VeldezApi.checkQuota(s.apiKey)
                                .onSuccess { statusText = it }
                                .onFailure { statusText = "Gagal: ${it.message}" }
                        }
                    }) { Text("Cek Kuota") }
                }

                if (fetchedModels.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        fetchedModels.take(8).forEach { m ->
                            TextButton(
                                onClick = { s = s.copy(model = m) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) { Text(m) }
                        }
                    }
                }

                if (statusText.isNotBlank()) {
                    Text(statusText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Dark Mode")
                    Switch(checked = s.darkTheme, onCheckedChange = { s = s.copy(darkTheme = it) })
                }

                HorizontalDivider()
                Text("Execution Backend", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BackendType.entries.forEach { b ->
                        FilterChip(
                            selected = s.activeBackend == b,
                            onClick = { s = s.copy(activeBackend = b) },
                            label = { Text("${b.label} — ${b.subtitle}") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                when (s.activeBackend) {
                    BackendType.LOCAL -> {
                        Text(
                            if (alpineInstalled) "Alpine minirootfs sudah terpasang di penyimpanan aplikasi."
                            else "Mode Local memakai shell Android langsung. Kamu juga bisa unduh Alpine minirootfs (~3.5 MB) secara on-demand.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Button(onClick = {
                            scope.launch {
                                localExecutor.downloadAlpineMiniRootfs { msg -> statusText = msg }
                                    .onSuccess {
                                        alpineInstalled = true
                                        statusText = it
                                    }
                                    .onFailure { statusText = "Gagal unduh Alpine: ${it.message}" }
                            }
                        }) { Text(if (alpineInstalled) "Unduh Ulang Alpine (~3.5 MB)" else "Install Alpine Runtime (~3.5 MB)") }
                    }

                    BackendType.PTERODACTYL -> {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("Gunakan Veldez Bridge (Full Bash)")
                            Switch(checked = s.pteroUseBridge, onCheckedChange = { s = s.copy(pteroUseBridge = it) })
                        }
                        if (s.pteroUseBridge) {
                            OutlinedTextField(
                                value = s.pteroBridgeUrl,
                                onValueChange = { s = s.copy(pteroBridgeUrl = it) },
                                label = { Text("Bridge URL (https://...)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = s.pteroBridgeToken,
                                onValueChange = { s = s.copy(pteroBridgeToken = it) },
                                label = { Text("Bridge Token") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            OutlinedTextField(
                                value = s.pteroPanelUrl,
                                onValueChange = { s = s.copy(pteroPanelUrl = it) },
                                label = { Text("Panel URL (https://panel.domain.com)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = s.pteroApiKey,
                                onValueChange = { s = s.copy(pteroApiKey = it) },
                                label = { Text("Client API Key (ptlc_...)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = s.pteroServerId,
                                onValueChange = { s = s.copy(pteroServerId = it) },
                                label = { Text("Server ID (contoh: a1b2c3d4)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    BackendType.VPS_SSH -> {
                        OutlinedTextField(value = s.sshHost, onValueChange = { s = s.copy(sshHost = it) }, label = { Text("Host / IP") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = s.sshPort.toString(), onValueChange = { s = s.copy(sshPort = it.toIntOrNull() ?: 22) }, label = { Text("Port (NAT VPS support)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = s.sshUser, onValueChange = { s = s.copy(sshUser = it) }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = s.sshPassword, onValueChange = { s = s.copy(sshPassword = it) }, label = { Text("Password (opsional jika pakai key)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = s.sshPrivateKey, onValueChange = { s = s.copy(sshPrivateKey = it) }, label = { Text("Private Key (PEM/OpenSSH)") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = s.sshWorkDir, onValueChange = { s = s.copy(sshWorkDir = it) }, label = { Text("Working Directory") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }

                    BackendType.BOXD -> {
                        Text("Konek ke machine boxd.sh via SSH + opsional REST Proxy untuk checkpoint/wake.", style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(value = s.boxdHost, onValueChange = { s = s.copy(boxdHost = it) }, label = { Text("boxd Machine SSH Host") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = s.boxdPort.toString(), onValueChange = { s = s.copy(boxdPort = it.toIntOrNull() ?: 22) }, label = { Text("boxd SSH Port") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = s.boxdUser, onValueChange = { s = s.copy(boxdUser = it) }, label = { Text("User (default: boxd)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = s.boxdSshKey, onValueChange = { s = s.copy(boxdSshKey = it) }, label = { Text("SSH Private Key") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = s.boxdProxyUrl, onValueChange = { s = s.copy(boxdProxyUrl = it) }, label = { Text("REST Proxy URL (opsional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = s.boxdToken, onValueChange = { s = s.copy(boxdToken = it) }, label = { Text("BOXD_TOKEN (opsional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(s) }) { Text("Simpan") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}
