package id.veldez.lite.data

import android.content.Context

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("veldez_lite_prefs", Context.MODE_PRIVATE)

    fun load(): AppSettings {
        val backendName = prefs.getString("activeBackend", BackendType.LOCAL.name) ?: BackendType.LOCAL.name
        val backend = runCatching { BackendType.valueOf(backendName) }.getOrDefault(BackendType.LOCAL)
        return AppSettings(
            apiBaseUrl = prefs.getString("apiBaseUrl", "https://veldez.eu.cc/v1") ?: "https://veldez.eu.cc/v1",
            apiKey = prefs.getString("apiKey", "") ?: "",
            model = prefs.getString("model", "Velda2/glm-5.3-flash") ?: "Velda2/glm-5.3-flash",
            maxSteps = prefs.getInt("maxSteps", 20),
            autoApprove = prefs.getBoolean("autoApprove", true),
            darkTheme = prefs.getBoolean("darkTheme", false),
            activeBackend = backend,
            pteroUseBridge = prefs.getBoolean("pteroUseBridge", false),
            pteroPanelUrl = prefs.getString("pteroPanelUrl", "") ?: "",
            pteroApiKey = prefs.getString("pteroApiKey", "") ?: "",
            pteroServerId = prefs.getString("pteroServerId", "") ?: "",
            pteroBridgeUrl = prefs.getString("pteroBridgeUrl", "") ?: "",
            pteroBridgeToken = prefs.getString("pteroBridgeToken", "") ?: "",
            sshHost = prefs.getString("sshHost", "") ?: "",
            sshPort = prefs.getInt("sshPort", 22),
            sshUser = prefs.getString("sshUser", "root") ?: "root",
            sshPassword = prefs.getString("sshPassword", "") ?: "",
            sshPrivateKey = prefs.getString("sshPrivateKey", "") ?: "",
            sshWorkDir = prefs.getString("sshWorkDir", "/root") ?: "/root",
            boxdHost = prefs.getString("boxdHost", "") ?: "",
            boxdPort = prefs.getInt("boxdPort", 22),
            boxdUser = prefs.getString("boxdUser", "boxd") ?: "boxd",
            boxdSshKey = prefs.getString("boxdSshKey", "") ?: "",
            boxdWorkDir = prefs.getString("boxdWorkDir", "/home/boxd") ?: "/home/boxd",
            boxdProxyUrl = prefs.getString("boxdProxyUrl", "") ?: "",
            boxdToken = prefs.getString("boxdToken", "") ?: ""
        )
    }

    fun save(s: AppSettings) {
        prefs.edit().apply {
            putString("apiBaseUrl", s.apiBaseUrl)
            putString("apiKey", s.apiKey)
            putString("model", s.model)
            putInt("maxSteps", s.maxSteps)
            putBoolean("autoApprove", s.autoApprove)
            putBoolean("darkTheme", s.darkTheme)
            putString("activeBackend", s.activeBackend.name)
            putBoolean("pteroUseBridge", s.pteroUseBridge)
            putString("pteroPanelUrl", s.pteroPanelUrl)
            putString("pteroApiKey", s.pteroApiKey)
            putString("pteroServerId", s.pteroServerId)
            putString("pteroBridgeUrl", s.pteroBridgeUrl)
            putString("pteroBridgeToken", s.pteroBridgeToken)
            putString("sshHost", s.sshHost)
            putInt("sshPort", s.sshPort)
            putString("sshUser", s.sshUser)
            putString("sshPassword", s.sshPassword)
            putString("sshPrivateKey", s.sshPrivateKey)
            putString("sshWorkDir", s.sshWorkDir)
            putString("boxdHost", s.boxdHost)
            putInt("boxdPort", s.boxdPort)
            putString("boxdUser", s.boxdUser)
            putString("boxdSshKey", s.boxdSshKey)
            putString("boxdWorkDir", s.boxdWorkDir)
            putString("boxdProxyUrl", s.boxdProxyUrl)
            putString("boxdToken", s.boxdToken)
            apply()
        }
    }
}
