package id.veldez.lite.data

enum class BackendType(val label: String, val subtitle: String) {
    LOCAL("Local", "This phone · workspace"),
    PTERODACTYL("Pterodactyl", "Panel API / Bridge"),
    VPS_SSH("VPS SSH", "Linux server via SSH"),
    BOXD("boxd", "boxd.sh microVM via SSH/API")
}

data class AppSettings(
    val apiBaseUrl: String = "https://veldez.eu.cc/v1",
    val apiKey: String = "",
    val model: String = "Velda2/glm-5.3-flash",
    val maxSteps: Int = 20,
    val autoApprove: Boolean = true,
    val darkTheme: Boolean = false,
    val activeBackend: BackendType = BackendType.LOCAL,

    // Pterodactyl
    val pteroUseBridge: Boolean = false,
    val pteroPanelUrl: String = "",
    val pteroApiKey: String = "",
    val pteroServerId: String = "",
    val pteroBridgeUrl: String = "",
    val pteroBridgeToken: String = "",

    // VPS SSH
    val sshHost: String = "",
    val sshPort: Int = 22,
    val sshUser: String = "root",
    val sshPassword: String = "",
    val sshPrivateKey: String = "",
    val sshWorkDir: String = "/root",

    // boxd
    val boxdHost: String = "",
    val boxdPort: Int = 22,
    val boxdUser: String = "boxd",
    val boxdSshKey: String = "",
    val boxdWorkDir: String = "/home/boxd",
    val boxdProxyUrl: String = "",
    val boxdToken: String = ""
)

data class ToolCallRecord(
    val id: String,
    val name: String,
    val summary: String,
    val argumentsJson: String,
    val output: String = "",
    val isRunning: Boolean = true,
    val isError: Boolean = false,
    val isDenied: Boolean = false
)

data class ChatItem(
    val id: String,
    val role: String, // "user", "assistant", "system_info"
    val content: String = "",
    val reasoning: String = "",
    val toolCalls: List<ToolCallRecord> = emptyList(),
    val isStreaming: Boolean = false
)

data class PendingApproval(
    val toolName: String,
    val summary: String,
    val detail: String
)
