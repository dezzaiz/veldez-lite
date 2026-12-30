package id.veldez.lite.executor

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Base64

open class SshExecutor(
    private val host: String,
    private val port: Int,
    private val user: String,
    private val password: String,
    private val privateKey: String,
    private val workDir: String,
    override val label: String
) : ToolExecutor {

    private fun openSession(): Session {
        require(host.isNotBlank()) { "SSH Host belum diisi di Settings" }
        val jsch = JSch()
        if (privateKey.isNotBlank()) {
            jsch.addIdentity("veldez_key", privateKey.toByteArray(StandardCharsets.UTF_8), null, null)
        }
        val session = jsch.getSession(user.ifBlank { "root" }, host.trim(), port.coerceIn(1, 65535))
        if (password.isNotBlank()) {
            session.setPassword(password)
        }
        session.setConfig("StrictHostKeyChecking", "no")
        session.connect(15_000)
        return session
    }

    protected fun execRaw(command: String): Pair<Int, String> {
        val session = openSession()
        var channel: ChannelExec? = null
        try {
            channel = session.openChannel("exec") as ChannelExec
            val wrapped = if (workDir.isNotBlank()) {
                "mkdir -p ${shellQuote(workDir)} && cd ${shellQuote(workDir)} && $command"
            } else command
            channel.setCommand(wrapped)
            val out = ByteArrayOutputStream()
            val err = ByteArrayOutputStream()
            channel.setErrStream(err)
            val input = channel.inputStream
            channel.connect(15_000)

            val buf = ByteArray(4096)
            val start = System.currentTimeMillis()
            while (true) {
                while (input.available() > 0) {
                    val read = input.read(buf, 0, buf.size)
                    if (read < 0) break
                    out.write(buf, 0, read)
                }
                if (channel.isClosed) {
                    if (input.available() > 0) continue
                    break
                }
                if (System.currentTimeMillis() - start > 35_000) {
                    channel.disconnect()
                    return Pair(-1, out.toString("UTF-8") + "\n" + err.toString("UTF-8") + "\n[SSH Timeout 35 detik]")
                }
                Thread.sleep(60)
            }
            val combined = buildString {
                val o = out.toString("UTF-8")
                val e = err.toString("UTF-8")
                if (o.isNotBlank()) append(o)
                if (e.isNotBlank()) {
                    if (isNotEmpty()) append("\n")
                    append(e)
                }
            }
            return Pair(channel.exitStatus, combined)
        } finally {
            runCatching { channel?.disconnect() }
            runCatching { session.disconnect() }
        }
    }

    private fun shellQuote(s: String): String = "'" + s.replace("'", "'\"'\"'") + "'"

    override suspend fun execute(toolName: String, args: JSONObject): ToolResult = withContext(Dispatchers.IO) {
        try {
            when (toolName) {
                "run_command" -> {
                    val cmd = args.optString("command", "")
                    if (cmd.isBlank()) return@withContext ToolResult("command kosong", true)
                    val (code, out) = execRaw(cmd)
                    val body = if (out.isBlank()) "(exit $code, no output)" else "$out\n[exit $code]"
                    ToolResult(truncateOutput(body), code != 0)
                }
                "list_dir" -> {
                    val path = args.optString("path", ".")
                    val (code, out) = execRaw("ls -la ${shellQuote(path)}")
                    ToolResult(truncateOutput(out), code != 0)
                }
                "read_file" -> {
                    val path = args.optString("path", "")
                    val (code, out) = execRaw("cat ${shellQuote(path)}")
                    ToolResult(truncateOutput(out), code != 0)
                }
                "write_file" -> {
                    val path = args.optString("path", "")
                    val content = args.optString("content", "")
                    val b64 = Base64.getEncoder().encodeToString(content.toByteArray(StandardCharsets.UTF_8))
                    val cmd = "mkdir -p \"\$(dirname ${shellQuote(path)})\" && printf '%s' '$b64' | base64 -d > ${shellQuote(path)}"
                    val (code, out) = execRaw(cmd)
                    if (code == 0) ToolResult("Berhasil menulis $path") else ToolResult(truncateOutput(out), true)
                }
                "edit_file" -> {
                    val path = args.optString("path", "")
                    val oldText = args.optString("old_text", "")
                    val newText = args.optString("new_text", "")
                    val (rCode, current) = execRaw("cat ${shellQuote(path)}")
                    if (rCode != 0) return@withContext ToolResult("Gagal baca file: $current", true)
                    if (!current.contains(oldText)) return@withContext ToolResult("old_text tidak ditemukan di $path", true)
                    val updated = current.replaceFirst(oldText, newText)
                    val b64 = Base64.getEncoder().encodeToString(updated.toByteArray(StandardCharsets.UTF_8))
                    val (wCode, wOut) = execRaw("printf '%s' '$b64' | base64 -d > ${shellQuote(path)}")
                    if (wCode == 0) ToolResult("Berhasil mengedit $path") else ToolResult(truncateOutput(wOut), true)
                }
                "search_files" -> {
                    val query = args.optString("query", "")
                    val (code, out) = execRaw("grep -rnI --exclude-dir=.git --exclude-dir=node_modules ${shellQuote(query)} . | head -n 100")
                    ToolResult(if (out.isBlank()) "Tidak ada kecocokan." else truncateOutput(out), code > 1)
                }
                else -> ToolResult("Tool tidak dikenal: $toolName", true)
            }
        } catch (e: Exception) {
            ToolResult("SSH Error: ${e.message}", true)
        }
    }
}
