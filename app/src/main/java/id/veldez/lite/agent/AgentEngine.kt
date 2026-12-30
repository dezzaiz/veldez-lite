package id.veldez.lite.agent

import id.veldez.lite.data.AppSettings
import id.veldez.lite.data.ToolCallRecord
import id.veldez.lite.executor.ToolExecutor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class AgentEngine {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private val systemPrompt = """
        Kamu adalah Veldez Lite, autonomous coding agent yang bekerja di lingkungan shell/workspace pengguna.
        Gunakan tool (run_command, read_file, write_file, edit_file, list_dir, search_files) secara berantai untuk menyelesaikan tugas sampai tuntas.
        Jika sebuah perintah gagal atau tidak sesuai harapan, analisis output-nya dan langsung coba strategi alternatif.
        Jawab ringkas, jelas, dan langsung ke inti dalam bahasa pengguna.
    """.trimIndent()

    private fun buildToolsSchema(): JSONArray {
        fun tool(name: String, desc: String, props: JSONObject, required: List<String>): JSONObject {
            return JSONObject().apply {
                put("type", "function")
                put("function", JSONObject().apply {
                    put("name", name)
                    put("description", desc)
                    put("parameters", JSONObject().apply {
                        put("type", "object")
                        put("properties", props)
                        put("required", JSONArray(required))
                    })
                })
            }
        }
        fun strProp(desc: String) = JSONObject().put("type", "string").put("description", desc)

        return JSONArray().apply {
            put(tool("run_command", "Execute a shell command in the workspace", JSONObject().put("command", strProp("Shell command to execute")), listOf("command")))
            put(tool("list_dir", "List files in a directory", JSONObject().put("path", strProp("Relative or absolute directory path")), emptyList()))
            put(tool("read_file", "Read contents of a file", JSONObject().put("path", strProp("File path")), listOf("path")))
            put(tool("write_file", "Create or overwrite a file", JSONObject().put("path", strProp("File path")).put("content", strProp("Full file content")), listOf("path", "content")))
            put(tool("edit_file", "Replace first occurrence of old_text with new_text in a file", JSONObject().put("path", strProp("File path")).put("old_text", strProp("Exact text to replace")).put("new_text", strProp("Replacement text")), listOf("path", "old_text", "new_text")))
            put(tool("search_files", "Search text across workspace files", JSONObject().put("query", strProp("Search term")), listOf("query")))
        }
    }

    suspend fun runLoop(
        settings: AppSettings,
        executor: ToolExecutor,
        historyMessages: MutableList<JSONObject>,
        onAssistantUpdate: (content: String, reasoning: String, tools: List<ToolCallRecord>) -> Unit,
        requestApproval: suspend (toolName: String, summary: String, detail: String) -> Boolean
    ) = withContext(Dispatchers.IO) {
        if (historyMessages.isEmpty() || historyMessages.first().optString("role") != "system") {
            historyMessages.add(0, JSONObject().put("role", "system").put("content", systemPrompt))
        }

        val toolsSchema = buildToolsSchema()
        val allToolRecords = mutableListOf<ToolCallRecord>()
        val combinedText = StringBuilder()
        val combinedReasoning = StringBuilder()

        val maxSteps = settings.maxSteps.coerceIn(1, 40)
        val endpoint = settings.apiBaseUrl.trim().trimEnd('/') + "/chat/completions"

        for (step in 1..maxSteps) {
            currentCoroutineContext().ensureActive()

            val payload = JSONObject().apply {
                put("model", settings.model.trim())
                put("messages", JSONArray(historyMessages))
                put("tools", toolsSchema)
                put("tool_choice", "auto")
                put("stream", false)
            }

            val req = Request.Builder()
                .url(endpoint)
                .header("Authorization", "Bearer ${settings.apiKey.trim()}")
                .header("Content-Type", "application/json")
                .post(payload.toString().toRequestBody(jsonType))
                .build()

            val responseJson = client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error("API HTTP ${resp.code}: ${raw.take(400)}")
                }
                JSONObject(raw)
            }

            val choice = responseJson.optJSONArray("choices")?.optJSONObject(0)
                ?: error("Response tidak memiliki choices")
            val message = choice.optJSONObject("message")
                ?: error("Response tidak memiliki message")

            var content = message.optString("content", "")
            var reasoning = message.optString("reasoning_content", message.optString("reasoning", ""))

            // Extract <think>...</think> if model embeds reasoning in content
            val thinkRegex = Regex("<think>([\\s\\S]*?)</think>")
            val thinkMatch = thinkRegex.find(content)
            if (thinkMatch != null) {
                val extracted = thinkMatch.groupValues[1].trim()
                if (extracted.isNotBlank()) {
                    if (reasoning.isNotBlank()) reasoning += "\n"
                    reasoning += extracted
                }
                content = content.replace(thinkRegex, "").trim()
            }

            if (reasoning.isNotBlank()) {
                if (combinedReasoning.isNotEmpty()) combinedReasoning.append("\n\n")
                combinedReasoning.append(reasoning)
            }
            if (content.isNotBlank()) {
                if (combinedText.isNotEmpty()) combinedText.append("\n\n")
                combinedText.append(content)
            }

            historyMessages.add(message)
            onAssistantUpdate(combinedText.toString(), combinedReasoning.toString(), allToolRecords.toList())

            val toolCalls = message.optJSONArray("tool_calls")
            if (toolCalls == null || toolCalls.length() == 0) {
                break
            }

            for (i in 0 until toolCalls.length()) {
                currentCoroutineContext().ensureActive()
                val tc = toolCalls.getJSONObject(i)
                val tcId = tc.optString("id", "call_${step}_$i")
                val fn = tc.getJSONObject("function")
                val fnName = fn.optString("name", "")
                val rawArgs = fn.optString("arguments", "{}")
                val parsedArgs = runCatching { JSONObject(rawArgs) }.getOrDefault(JSONObject())

                val summary = formatToolSummary(fnName, parsedArgs)
                val recordIndex = allToolRecords.size
                allToolRecords.add(
                    ToolCallRecord(
                        id = tcId,
                        name = fnName,
                        summary = summary,
                        argumentsJson = rawArgs,
                        isRunning = true
                    )
                )
                onAssistantUpdate(combinedText.toString(), combinedReasoning.toString(), allToolRecords.toList())

                val approved = if (settings.autoApprove) true else requestApproval(fnName, summary, rawArgs)
                val result = if (!approved) {
                    allToolRecords[recordIndex] = allToolRecords[recordIndex].copy(
                        output = "Ditolak oleh pengguna.",
                        isRunning = false,
                        isError = true,
                        isDenied = true
                    )
                    "User denied execution of $fnName."
                } else {
                    val res = executor.execute(fnName, parsedArgs)
                    allToolRecords[recordIndex] = allToolRecords[recordIndex].copy(
                        output = res.output,
                        isRunning = false,
                        isError = res.isError
                    )
                    res.output
                }

                onAssistantUpdate(combinedText.toString(), combinedReasoning.toString(), allToolRecords.toList())

                historyMessages.add(
                    JSONObject().apply {
                        put("role", "tool")
                        put("tool_call_id", tcId)
                        put("name", fnName)
                        put("content", result)
                    }
                )
            }
        }
    }

    private fun formatToolSummary(name: String, args: JSONObject): String = when (name) {
        "run_command" -> "Run · " + args.optString("command", "").replace("\n", " ").take(64)
        "read_file" -> "Read · " + args.optString("path", "")
        "write_file" -> "Write · " + args.optString("path", "")
        "edit_file" -> "Edit · " + args.optString("path", "")
        "list_dir" -> "List · " + args.optString("path", ".")
        "search_files" -> "Search · " + args.optString("query", "")
        else -> name
    }
}
