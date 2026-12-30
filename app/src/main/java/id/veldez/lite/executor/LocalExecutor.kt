package id.veldez.lite.executor

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

class LocalExecutor(private val context: Context) : ToolExecutor {
    override val label: String = "This phone · workspace"

    private val workspaceDir: File
        get() = File(context.filesDir, "workspace").apply { if (!exists()) mkdirs() }

    private val alpineDir: File
        get() = File(context.filesDir, "alpine").apply { if (!exists()) mkdirs() }

    fun isAlpineDownloaded(): Boolean = File(alpineDir, "alpine-minirootfs.tar.gz").exists()

    suspend fun downloadAlpineMiniRootfs(onProgress: (String) -> Unit): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://dl-cdn.alpinelinux.org/alpine/v3.21/releases/aarch64/alpine-minirootfs-3.21.2-aarch64.tar.gz"
            onProgress("Mengunduh Alpine Linux minirootfs (~3.5 MB)...")
            val client = OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .build()
            val req = Request.Builder().url(url).build()
            val outFile = File(alpineDir, "alpine-minirootfs.tar.gz")
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code} gagal unduh Alpine")
                val body = resp.body ?: error("Body kosong")
                FileOutputStream(outFile).use { fos ->
                    body.byteStream().copyTo(fos)
                }
            }
            onProgress("Mengekstrak rootfs...")
            val rootfsDir = File(alpineDir, "rootfs").apply { if (!exists()) mkdirs() }
            val pb = ProcessBuilder("/system/bin/tar", "-xzf", outFile.absolutePath, "-C", rootfsDir.absolutePath)
            val proc = pb.redirectErrorStream(true).start()
            proc.waitFor(30, TimeUnit.SECONDS)
            "Alpine minirootfs siap di ${rootfsDir.absolutePath}"
        }
    }

    private fun resolveSafe(relPath: String): File {
        val clean = relPath.trim().removePrefix("/")
        val target = if (clean.isEmpty() || clean == ".") workspaceDir else File(workspaceDir, clean)
        val canonicalBase = workspaceDir.canonicalPath
        val canonicalTarget = target.canonicalPath
        require(canonicalTarget == canonicalBase || canonicalTarget.startsWith(canonicalBase + File.separator)) {
            "Akses di luar workspace ditolak: $relPath"
        }
        return target
    }

    override suspend fun execute(toolName: String, args: JSONObject): ToolResult = withContext(Dispatchers.IO) {
        try {
            when (toolName) {
                "run_command" -> {
                    val cmd = args.optString("command", "")
                    if (cmd.isBlank()) return@withContext ToolResult("command kosong", true)
                    val pb = ProcessBuilder("/system/bin/sh", "-c", cmd)
                    pb.directory(workspaceDir)
                    pb.redirectErrorStream(true)
                    val env = pb.environment()
                    env["HOME"] = workspaceDir.absolutePath
                    env["TMPDIR"] = context.cacheDir.absolutePath
                    val proc = pb.start()
                    val finished = proc.waitFor(30, TimeUnit.SECONDS)
                    val output = proc.inputStream.bufferedReader().readText()
                    if (!finished) {
                        proc.destroyForcibly()
                        ToolResult(truncateOutput("$output\n[Timeout 30 detik]"), true)
                    } else {
                        val code = proc.exitValue()
                        val body = if (output.isBlank()) "(exit $code, no output)" else "$output\n[exit $code]"
                        ToolResult(truncateOutput(body), code != 0)
                    }
                }
                "list_dir" -> {
                    val dir = resolveSafe(args.optString("path", "."))
                    if (!dir.exists() || !dir.isDirectory) return@withContext ToolResult("Direktori tidak ditemukan", true)
                    val list = dir.listFiles()?.sortedBy { it.name }?.joinToString("\n") { f ->
                        if (f.isDirectory) "${f.name}/" else "${f.name} (${f.length()} B)"
                    } ?: "(kosong)"
                    ToolResult(truncateOutput(if (list.isBlank()) "(kosong)" else list))
                }
                "read_file" -> {
                    val f = resolveSafe(args.optString("path", ""))
                    if (!f.exists() || !f.isFile) return@withContext ToolResult("File tidak ditemukan", true)
                    ToolResult(truncateOutput(f.readText()))
                }
                "write_file" -> {
                    val f = resolveSafe(args.optString("path", ""))
                    f.parentFile?.mkdirs()
                    f.writeText(args.optString("content", ""))
                    ToolResult("Berhasil menulis ${f.relativeTo(workspaceDir).path} (${f.length()} B)")
                }
                "edit_file" -> {
                    val f = resolveSafe(args.optString("path", ""))
                    if (!f.exists()) return@withContext ToolResult("File tidak ditemukan", true)
                    val oldText = args.optString("old_text", "")
                    val newText = args.optString("new_text", "")
                    val content = f.readText()
                    if (!content.contains(oldText)) {
                        return@withContext ToolResult("old_text tidak ditemukan di file", true)
                    }
                    f.writeText(content.replaceFirst(oldText, newText))
                    ToolResult("Berhasil mengedit ${f.relativeTo(workspaceDir).path}")
                }
                "search_files" -> {
                    val query = args.optString("query", "")
                    if (query.isBlank()) return@withContext ToolResult("query kosong", true)
                    val matches = mutableListOf<String>()
                    workspaceDir.walkTopDown().filter { it.isFile && it.length() < 512_000 }.forEach { f ->
                        f.readLines().forEachIndexed { idx, line ->
                            if (line.contains(query, ignoreCase = true) && matches.size < 100) {
                                matches.add("${f.relativeTo(workspaceDir).path}:${idx + 1}: ${line.trim()}")
                            }
                        }
                    }
                    ToolResult(if (matches.isEmpty()) "Tidak ada kecocokan." else truncateOutput(matches.joinToString("\n")))
                }
                else -> ToolResult("Tool tidak dikenal: $toolName", true)
            }
        } catch (e: Exception) {
            ToolResult("Error: ${e.message}", true)
        }
    }
}
