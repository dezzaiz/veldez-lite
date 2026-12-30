package id.veldez.lite.executor

import id.veldez.lite.data.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class PterodactylExecutor(private val settings: AppSettings) : ToolExecutor {
    override val label: String = if (settings.pteroUseBridge) {
        "Pterodactyl · Bridge"
    } else {
        "Pterodactyl · ${settings.pteroServerId.ifBlank { "panel" }}"
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val textType = "text/plain; charset=utf-8".toMediaType()

    override suspend fun execute(toolName: String, args: JSONObject): ToolResult = withContext(Dispatchers.IO) {
        if (settings.pteroUseBridge) executeBridge(toolName, args) else executeClientApi(toolName, args)
    }

    private fun executeBridge(toolName: String, args: JSONObject): ToolResult {
        val base = settings.pteroBridgeUrl.trim().trimEnd('/')
        if (base.isBlank()) return ToolResult("Pterodactyl Bridge URL belum diisi di Settings", true)
        return try {
            val payload = JSONObject().apply {
                put("tool", toolName)
                put("args", args)
            }
            val reqBuilder = Request.Builder()
                .url("$base/tool")
                .post(payload.toString().toRequestBody(jsonType))
            if (settings.pteroBridgeToken.isNotBlank()) {
                reqBuilder.header("Authorization", "Bearer ${settings.pteroBridgeToken.trim()}")
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return ToolResult("Bridge HTTP ${resp.code}: ${truncateOutput(raw)}", true)
                }
                val json = JSONObject(raw)
                ToolResult(
                    output = truncateOutput(json.optString("output", raw)),
                    isError = json.optBoolean("isError", false)
                )
            }
        } catch (e: Exception) {
            ToolResult("Bridge Error: ${e.message}", true)
        }
    }

    private fun executeClientApi(toolName: String, args: JSONObject): ToolResult {
        val panel = settings.pteroPanelUrl.trim().trimEnd('/')
        val key = settings.pteroApiKey.trim()
        val serverId = settings.pteroServerId.trim()
        if (panel.isBlank() || key.isBlank() || serverId.isBlank()) {
            return ToolResult("Panel URL, Client API Key (ptlc_), dan Server ID wajib diisi di Settings", true)
        }
        val base = "$panel/api/client/servers/$serverId"

        fun req(url: String) = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $key")
            .header("Accept", "application/json")

        return try {
            when (toolName) {
                "run_command" -> {
                    val cmd = args.optString("command", "")
                    val body = JSONObject().put("command", cmd).toString().toRequestBody(jsonType)
                    client.newCall(req("$base/command").post(body).build()).execute().use { resp ->
                        if (resp.isSuccessful) {
                            ToolResult("Perintah dikirim ke console Pterodactyl: $cmd\n(Catatan: untuk tangkap stdout/exit code bash & python penuh, aktifkan Mode Bridge di Settings.)")
                        } else {
                            ToolResult("Pterodactyl HTTP ${resp.code}: ${resp.body?.string().orEmpty()}", true)
                        }
                    }
                }
                "list_dir" -> {
                    val dir = args.optString("path", "/").ifBlank { "/" }
                    val enc = URLEncoder.encode(dir, "UTF-8")
                    client.newCall(req("$base/files/list?directory=$enc").get().build()).execute().use { resp ->
                        val raw = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) return ToolResult("HTTP ${resp.code}: $raw", true)
                        val arr = JSONObject(raw).optJSONArray("data")
                        val lines = mutableListOf<String>()
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val attr = arr.getJSONObject(i).getJSONObject("attributes")
                                val name = attr.optString("name")
                                val isFile = attr.optBoolean("is_file", true)
                                val size = attr.optLong("size", 0L)
                                lines.add(if (isFile) "$name ($size B)" else "$name/")
                            }
                        }
                        ToolResult(if (lines.isEmpty()) "(kosong)" else truncateOutput(lines.joinToString("\n")))
                    }
                }
                "read_file" -> {
                    val path = args.optString("path", "")
                    val enc = URLEncoder.encode(path, "UTF-8")
                    client.newCall(req("$base/files/contents?file=$enc").get().build()).execute().use { resp ->
                        val raw = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) ToolResult("HTTP ${resp.code}: $raw", true)
                        else ToolResult(truncateOutput(raw))
                    }
                }
                "write_file" -> {
                    val path = args.optString("path", "")
                    val content = args.optString("content", "")
                    val enc = URLEncoder.encode(path, "UTF-8")
                    client.newCall(req("$base/files/write?file=$enc").post(content.toRequestBody(textType)).build()).execute().use { resp ->
                        if (resp.isSuccessful) ToolResult("Berhasil menulis $path di Pterodactyl")
                        else ToolResult("HTTP ${resp.code}: ${resp.body?.string().orEmpty()}", true)
                    }
                }
                "edit_file" -> {
                    val path = args.optString("path", "")
                    val readRes = executeClientApi("read_file", JSONObject().put("path", path))
                    if (readRes.isError) return readRes
                    val oldText = args.optString("old_text", "")
                    val newText = args.optString("new_text", "")
                    if (!readRes.output.contains(oldText)) return ToolResult("old_text tidak ditemukan di $path", true)
                    val updated = readRes.output.replaceFirst(oldText, newText)
                    executeClientApi("write_file", JSONObject().put("path", path).put("content", updated))
                }
                "search_files" -> {
                    ToolResult("search_files lintas folder membutuhkan Mode Bridge Pterodactyl. Gunakan list_dir + read_file pada mode Client API.", true)
                }
                else -> ToolResult("Tool tidak dikenal: $toolName", true)
            }
        } catch (e: Exception) {
            ToolResult("Pterodactyl Error: ${e.message}", true)
        }
    }
}
