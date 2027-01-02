package com.sia.assistant.agent

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Base64
import androidx.core.content.ContextCompat
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

data class ToolResult(
    val ok: Boolean,
    val display: String,
    val model: String
)

/**
 * Sia's agentic tool executor.
 *
 * Primary backend: Termux RUN_COMMAND service (full Termux shell + home directory,
 * output returned through a PendingIntent broadcast). Requires Termux installed,
 * `allow-external-apps=true` in ~/.termux/termux.properties and the
 * com.termux.permission.RUN_COMMAND permission granted to Sia.
 *
 * Fallback: app-private sandbox shell (sh in files/workspace) so basic file/shell
 * tools still work when Termux bridge is unavailable.
 */
class AgentTools(private val context: Context) {

    private data class RawOut(
        val exit: Int,
        val stdout: String,
        val stderr: String,
        val err: String?,
        val sandbox: String
    )

    private fun termuxInstalled(): Boolean =
        runCatching {
            context.packageManager.getPackageInfo("com.termux", 0)
            true
        }.getOrDefault(false)

    private fun termuxPermissionGranted(): Boolean =
        ContextCompat.checkSelfPermission(context, TERMUX_PERMISSION) == PackageManager.PERMISSION_GRANTED

    private fun useTermux(): Boolean = termuxInstalled() && termuxPermissionGranted()

    fun termuxReady(): Boolean = useTermux()

    private fun localWorkspace(): File = File(context.filesDir, "workspace").apply { mkdirs() }

    private fun homeDir(): String =
        if (useTermux()) TERMUX_HOME else localWorkspace().absolutePath

    private fun expandPath(path: String): String {
        val p = path.trim()
        return when {
            p.isEmpty() -> "."
            p == "~" -> homeDir()
            p.startsWith("~/") -> homeDir() + p.substring(1)
            else -> p
        }
    }

    private fun q(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    // ------------------------------------------------------------------ shell

    private suspend fun runCommand(command: String, timeoutMs: Long = 120_000L): RawOut {
        if (useTermux()) {
            val res = runViaTermux(command, timeoutMs)
            if (res != null) return res
        }
        return runLocal(command, timeoutMs)
    }

    private suspend fun runViaTermux(command: String, timeoutMs: Long): RawOut? {
        val id = TermuxResultReceiver.nextId()
        val resultIntent = Intent(context, TermuxResultReceiver::class.java)
            .putExtra(TermuxResultReceiver.EXTRA_REQ, id)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_ONE_SHOT
        val pendingIntent = PendingIntent.getBroadcast(context, id, resultIntent, flags)

        val intent = Intent().apply {
            setClassName(TERMUX_PACKAGE, TERMUX_RUN_SERVICE)
            action = "com.termux.RUN_COMMAND"
            putExtra("com.termux.RUN_COMMAND_PATH", "$TERMUX_PREFIX/bin/bash")
            putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-lc", command))
            putExtra("com.termux.RUN_COMMAND_WORKDIR", TERMUX_HOME)
            putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
            putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", pendingIntent)
        }

        try {
            context.startService(intent)
        } catch (e: Exception) {
            return null // fall back to local sandbox
        }

        val raw = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<TermuxResultReceiver.RawResult?> { cont ->
                TermuxResultReceiver.register(id) { res ->
                    if (cont.isActive) cont.resume(res)
                }
                cont.invokeOnCancellation { TermuxResultReceiver.unregister(id) }
            }
        }

        if (raw == null) {
            TermuxResultReceiver.unregister(id)
            return RawOut(-1, "", "", "Command timed out after ${timeoutMs / 1000}s", "termux")
        }

        val err = raw.errmsg?.takeIf { it.isNotBlank() }
        return RawOut(raw.exitCode, raw.stdout, raw.stderr, err, "termux")
    }

    private fun runLocal(command: String, timeoutMs: Long): RawOut {
        val dir = localWorkspace()
        return try {
            val pb = ProcessBuilder("sh", "-c", command)
                .directory(dir)
                .redirectErrorStream(true)
            val process = pb.start()
            val out = StringBuilder()
            val reader = Thread {
                runCatching {
                    process.inputStream.bufferedReader().use { r ->
                        val buf = CharArray(4096)
                        while (true) {
                            val n = r.read(buf)
                            if (n <= 0) break
                            if (out.length < 400_000) out.append(buf, 0, n)
                        }
                    }
                }
            }
            reader.isDaemon = true
            reader.start()
            val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            if (!finished) {
                runCatching { process.destroyForcibly() }
                return RawOut(-1, out.toString(), "", "Command timed out after ${timeoutMs / 1000}s", "local")
            }
            runCatching { reader.join(2000) }
            val exit = runCatching { process.exitValue() }.getOrDefault(-1)
            RawOut(exit, out.toString(), "", null, "local")
        } catch (e: Exception) {
            RawOut(-1, "", "", "Local shell error: ${e.message}", "local")
        }
    }

    // ------------------------------------------------------------------ tools

    suspend fun execute(toolName: String, args: JsonObject): ToolResult {
        return when (toolName.trim().lowercase()) {
            "shell", "run_command", "bash" -> toolShell(args)
            "read_file" -> toolReadFile(args)
            "write_file" -> toolWriteFile(args)
            "edit_file", "replace_in_file" -> toolEditFile(args)
            "list_dir", "ls" -> toolListDir(args)
            "git" -> toolGit(args)
            else -> error("Unknown tool '${toolName}'. Available: shell, read_file, write_file, edit_file, list_dir, git")
        }
    }

    private suspend fun toolShell(args: JsonObject): ToolResult {
        val command = args.str("command")
        if (command.isBlank()) return error("shell: 'command' is required")
        val timeout = (args.long("timeout_ms") ?: 120_000L).coerceIn(1_000L, 300_000L)
        val raw = runCommand(command, timeout)
        val body = buildString {
            if (raw.stdout.isNotBlank()) append(raw.stdout.trimEnd())
            if (raw.stderr.isNotBlank()) {
                if (isNotEmpty()) append("\n")
                append("[stderr]\n").append(raw.stderr.trimEnd())
            }
            if (raw.err != null) {
                if (isNotEmpty()) append("\n")
                append("[error]\n").append(raw.err)
            }
        }
        val ok = raw.exit == 0 && raw.err == null
        val model = "sandbox=${raw.sandbox}\nexit=${raw.exit}\n${cap(body, 14_000)}"
        val display = buildString {
            append("⚙ shell: ").append(command.lineSequence().first().take(160))
            append("\nexit ").append(raw.exit)
            if (body.isNotBlank()) append("\n```\n").append(cap(body, 1_600)).append("\n```")
        }
        return ToolResult(ok, display, model)
    }

    private suspend fun toolReadFile(args: JsonObject): ToolResult {
        val rawPath = args.str("path")
        if (rawPath.isBlank()) return error("read_file: 'path' is required")
        val path = expandPath(rawPath)
        val limit = (args.long("limit")?.toLong() ?: 12_000L).toInt().coerceIn(200, 60_000)
        val raw = runCommand("cat -- ${q(path)}", 30_000L)
        if (raw.exit != 0 && raw.stdout.isEmpty() && raw.err == null) {
            return error("read_file: could not read '$path' (exit ${raw.exit})\n${cap(raw.stderr, 800)}")
        }
        if (raw.err != null && raw.stdout.isEmpty()) {
            return error("read_file failed: ${raw.err}")
        }
        val content = raw.stdout
        val shown = if (content.length > limit) {
            content.take(limit) + "\n...[truncated ${content.length - limit} more chars]"
        } else content
        val model = "[read_file $path] (${content.length} chars)\n$shown"
        val display = "📄 read ${_displayPath(rawPath)} (${content.length} chars)"
        return ToolResult(true, display, model)
    }

    private suspend fun toolWriteFile(args: JsonObject): ToolResult {
        val rawPath = args.str("path")
        if (rawPath.isBlank()) return error("write_file: 'path' is required")
        val content = args.str("content")
        val path = expandPath(rawPath)
        val raw = writeTextFile(path, content)
        val ok = raw.exit == 0 && raw.err == null
        return if (ok) {
            ToolResult(
                true,
                "✓ wrote ${_displayPath(rawPath)} (${content.length} chars)",
                "wrote $path (${content.length} chars), exit=0, sandbox=${raw.sandbox}"
            )
        } else {
            error("write_file failed for '$path': exit=${raw.exit} ${raw.err ?: raw.stderr}")
        }
    }

    private suspend fun writeTextFile(path: String, content: String): RawOut {
        val dir = path.substringBeforeLast('/', "")
        val b64 = Base64.encodeToString(content.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val cmd = buildString {
            if (dir.isNotBlank() && dir != "/") {
                append("mkdir -p -- ").append(q(dir)).append(" && ")
            }
            if (content.isEmpty()) {
                append(": > ").append(q(path))
            } else {
                append("printf '%s' '").append(b64).append("' | base64 -d > ").append(q(path))
            }
        }
        return runCommand(cmd, 30_000L)
    }

    private suspend fun toolEditFile(args: JsonObject): ToolResult {
        val rawPath = args.str("path")
        if (rawPath.isBlank()) return error("edit_file: 'path' is required")
        val old = args.str("old")
        val new = args.str("new")
        if (old.isEmpty()) return error("edit_file: 'old' string is required")
        val path = expandPath(rawPath)

        val readRaw = runCommand("cat -- ${q(path)}", 30_000L)
        if (readRaw.exit != 0 && readRaw.stdout.isEmpty()) {
            return error("edit_file: could not read '$path' (exit ${readRaw.exit}) ${cap(readRaw.stderr, 600)}")
        }
        val original = readRaw.stdout
        val index = original.indexOf(old)
        if (index < 0) {
            return error("edit_file: old string not found in '$path'. Read the file first and use the exact text.")
        }
        val replaceAll = args.get("all")?.let { runCatching { it.asBoolean }.getOrNull() } ?: false
        val updated = if (replaceAll) original.replace(old, new) else original.replaceFirst(old, new)
        val writeRaw = writeTextFile(path, updated)
        if (writeRaw.exit != 0 || writeRaw.err != null) {
            return error("edit_file: failed to write '$path': exit=${writeRaw.exit} ${writeRaw.err ?: writeRaw.stderr}")
        }
        val count = if (replaceAll) original.windowed(old.length, 1).count { it == old } else 1
        return ToolResult(
            true,
            "✓ edited ${_displayPath(rawPath)} (${if (replaceAll) "$count replacements" else "1 replacement"})",
            "edited $path: replaced ${if (replaceAll) "all ($count)" else "first"} occurrence of old string; file now ${updated.length} chars"
        )
    }

    private suspend fun toolListDir(args: JsonObject): ToolResult {
        val rawPath = args.str("path").ifBlank { "." }
        val path = expandPath(rawPath)
        val raw = runCommand("ls -la -- ${q(path)}", 30_000L)
        val ok = raw.exit == 0 && raw.err == null
        val body = buildString {
            if (raw.stdout.isNotBlank()) append(raw.stdout.trimEnd())
            if (raw.stderr.isNotBlank()) { if (isNotEmpty()) append("\n"); append(raw.stderr.trimEnd()) }
            if (raw.err != null) { if (isNotEmpty()) append("\n"); append(raw.err) }
        }
        val model = "sandbox=${raw.sandbox}\n[list_dir ${rawPath}]\nexit=${raw.exit}\n${cap(body, 10_000)}"
        val display = "📁 list ${_displayPath(rawPath)}\n```\n${cap(body, 1_500)}\n```"
        return ToolResult(ok, display, model)
    }

    private suspend fun toolGit(args: JsonObject): ToolResult {
        val gitArgs = args.str("args").ifBlank {
            args.str("command").ifBlank { "status" }
        }
        val raw = runCommand("git $gitArgs", 120_000L)
        val ok = raw.exit == 0 && raw.err == null
        val body = buildString {
            if (raw.stdout.isNotBlank()) append(raw.stdout.trimEnd())
            if (raw.stderr.isNotBlank()) { if (isNotEmpty()) append("\n"); append(raw.stderr.trimEnd()) }
            if (raw.err != null) { if (isNotEmpty()) append("\n"); append(raw.err) }
        }
        val model = "sandbox=${raw.sandbox}\n[git $gitArgs]\nexit=${raw.exit}\n${cap(body, 12_000)}"
        val display = "🌿 git $gitArgs\nexit ${raw.exit}\n```\n${cap(body, 1_500)}\n```"
        return ToolResult(ok, display, model)
    }

    // ------------------------------------------------------------------ helpers

    private fun error(message: String): ToolResult =
        ToolResult(false, "⚠ $message", "ERROR: $message")

    private fun _displayPath(raw: String): String = raw.ifBlank { "." }

    private fun cap(s: String, max: Int): String {
        if (s.length <= max) return s
        val head = s.take(max / 2)
        val tail = s.takeLast(max / 2)
        return "$head\n... [${s.length - max} chars truncated] ...\n$tail"
    }

    private fun JsonObject.str(key: String): String {
        val el = get(key) ?: return ""
        if (el.isJsonNull) return ""
        return runCatching { el.asString }.getOrDefault("")
    }

    private fun JsonObject.long(key: String): Long? {
        val el = get(key) ?: return null
        if (el.isJsonNull) return null
        return runCatching { el.asLong }.getOrNull()
    }

    companion object {
        const val TERMUX_PERMISSION = "com.termux.permission.RUN_COMMAND"
        private const val TERMUX_PACKAGE = "com.termux"
        private const val TERMUX_RUN_SERVICE = "com.termux.app.RunCommandService"
        private const val TERMUX_PREFIX = "/data/data/com.termux/files/usr"
        private const val TERMUX_HOME = "/data/data/com.termux/files/home"
    }
}

/** Parses ```tool {json} ``` fenced blocks out of an assistant reply. */
object ToolCallParser {

    data class ToolCall(val tool: String, val args: JsonObject)

    private val RE = Regex("```tool[ \\t]*\\r?\\n([\\s\\S]*?)```")

    fun parse(text: String): List<ToolCall> {
        val out = mutableListOf<ToolCall>()
        for (m in RE.findAll(text)) {
            val raw = m.groupValues[1].trim()
            val obj = runCatching {
                com.google.gson.JsonParser.parseString(raw).asJsonObject
            }.getOrNull() ?: continue
            val name = obj.get("tool")?.let { runCatching { it.asString }.getOrNull() }
                ?: obj.get("name")?.let { runCatching { it.asString }.getOrNull() }
                ?: continue
            val args = obj.get("args")?.takeIf { it.isJsonObject }?.asJsonObject ?: JsonObject()
            out.add(ToolCall(name, args))
        }
        return out
    }

    fun strip(text: String): String = RE.replace(text, "").trim()
}
