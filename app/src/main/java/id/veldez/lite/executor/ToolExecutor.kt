package id.veldez.lite.executor

import org.json.JSONObject

data class ToolResult(
    val output: String,
    val isError: Boolean = false
)

interface ToolExecutor {
    val label: String
    suspend fun execute(toolName: String, args: JSONObject): ToolResult
}

fun truncateOutput(text: String, maxChars: Int = 16000): String {
    return if (text.length <= maxChars) text
    else text.take(maxChars) + "\n...[truncated ${text.length - maxChars} chars]"
}
