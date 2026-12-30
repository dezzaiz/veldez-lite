package id.veldez.lite.executor

import id.veldez.lite.data.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class BoxdExecutor(private val settings: AppSettings) : SshExecutor(
    host = settings.boxdHost,
    port = settings.boxdPort,
    user = settings.boxdUser.ifBlank { "boxd" },
    password = "",
    privateKey = settings.boxdSshKey,
    workDir = settings.boxdWorkDir.ifBlank { "/home/boxd" },
    label = "boxd · ${settings.boxdHost.ifBlank { "machine" }}"
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun triggerProxyAction(action: String, machine: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val base = settings.boxdProxyUrl.trim().trimEnd('/')
            require(base.isNotBlank()) { "boxd REST Proxy URL belum diisi di Settings" }
            val body = JSONObject().put("action", action).put("machine", machine)
                .toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder()
                .url("$base/action")
                .apply {
                    if (settings.boxdToken.isNotBlank()) {
                        header("Authorization", "Bearer ${settings.boxdToken.trim()}")
                    }
                }
                .post(body)
                .build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("HTTP ${resp.code}: $text")
                text.ifBlank { "OK ($action)" }
            }
        }
    }
}
