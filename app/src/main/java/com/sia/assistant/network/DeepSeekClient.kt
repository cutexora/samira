package com.sia.assistant.network

import android.content.Context
import android.util.Base64
import android.util.Log
import com.deepseek.crypto.PowCalculator
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.sia.assistant.data.repository.AppRepository
import com.sia.assistant.domain.model.ChatItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * Built-in DeepSeek backend (same protocol the official app / web uses).
 * Auth: user's DeepSeek account token (obtained via WebView login).
 * Chat: /api/v0/chat/completion SSE with DeepSeekHashV1 PoW header.
 */
class DeepSeekClient(private val context: Context) {

    private val repository: AppRepository by lazy { AppRepository.getInstance(context) }

    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val sseType = "text/event-stream".toMediaType()

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(300, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    private data class Frag(var type: String, var content: String)

    private class SessionInvalidException(message: String) : Exception(message)

    class TokenExpiredException(message: String) : Exception(message)

    /**
     * Verifies a DeepSeek user token against /users/current.
     * Returns true = valid, false = invalid/expired, null = network error (unknown).
     */
    suspend fun checkToken(tok: String): Boolean? = withContext(Dispatchers.IO) {
        if (tok.isBlank()) return@withContext false
        try {
            val request = Request.Builder()
                .url("$BASE/users/current")
                .headers(authHeaders(tok))
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (response.code == 401 || response.code == 403) return@withContext false
                if (!response.isSuccessful) return@withContext null
                val root = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull()
                    ?: return@withContext null
                val code = root.get("code")?.let { runCatching { it.asJsonPrimitive.asInt }.getOrNull() } ?: 0
                if (code == 40002 || code == 40003) return@withContext false
                if (code != 0) return@withContext null
                val data = root.getAsJsonObject("data")
                val bizCode = data?.get("biz_code")?.let { runCatching { it.asJsonPrimitive.asInt }.getOrNull() } ?: 0
                if (bizCode == 0) return@withContext true
                val bizMsg = data?.stringOrNull("biz_msg").orEmpty()
                if (bizMsg.contains("TOKEN", true)) return@withContext false
                return@withContext null
            }
        } catch (e: Exception) {
            Log.w(TAG, "checkToken network error: ${e.message}")
            null
        }
    }

    fun token(): String = repository.getSetting("deepseek_token").orEmpty().trim()

    fun isLoggedIn(): Boolean = token().isNotBlank()

    fun logout() {
        repository.saveSetting("deepseek_token", "")
        clearSession()
    }

    fun clearSession() {
        repository.saveSetting("deepseek_session_id", "")
        repository.saveSetting("deepseek_parent_id", "")
    }

    fun setActiveSession(sessionId: String, parentId: Long?) {
        repository.saveSetting("deepseek_session_id", sessionId)
        repository.saveSetting("deepseek_parent_id", parentId?.toString() ?: "")
    }

    data class DsSession(
        val id: String,
        val title: String,
        val updatedAt: Long,
        val pinned: Boolean
    )

    data class DsHistory(
        val items: List<ChatItem>,
        val lastMessageId: Long?
    )

    /** Lists the user's DeepSeek chat sessions (newest first). */
    suspend fun listSessions(count: Int = 50): List<DsSession> = withContext(Dispatchers.IO) {
        val tok = token()
        if (tok.isBlank()) throw TokenExpiredException("DeepSeek login required")
        val root = apiGet(tok, "/chat_session/fetch_page?count=$count")
        val bd = root.getAsJsonObject("data")?.getAsJsonObject("biz_data")
            ?: return@withContext emptyList()
        val arr = bd.getAsJsonArray("chat_sessions") ?: return@withContext emptyList()
        val out = mutableListOf<DsSession>()
        for (el in arr) {
            if (!el.isJsonObject) continue
            val o = el.asJsonObject
            val id = o.stringOrNull("id").orEmpty()
            if (id.isBlank()) continue
            val title = o.stringOrNull("title").orEmpty().ifBlank { "New chat" }
            val sec = o.get("updated_at")?.let { runCatching { it.asJsonPrimitive.asDouble }.getOrNull() } ?: 0.0
            val updatedAt = if (sec > 0) (sec * 1000).toLong() else 0L
            val pinned = o.get("pinned")?.let { runCatching { it.asJsonPrimitive.asBoolean }.getOrNull() } ?: false
            out.add(DsSession(id, title, updatedAt, pinned))
        }
        out
    }

    /** Fetches a DeepSeek session's full message history and maps it to chat items. */
    suspend fun fetchHistory(sessionId: String): DsHistory = withContext(Dispatchers.IO) {
        val tok = token()
        if (tok.isBlank()) throw TokenExpiredException("DeepSeek login required")
        val encoded = java.net.URLEncoder.encode(sessionId, "UTF-8")
        val root = apiGet(tok, "/chat/history_messages?chat_session_id=$encoded")
        val bd = root.getAsJsonObject("data")?.getAsJsonObject("biz_data")
            ?: return@withContext DsHistory(emptyList(), null)
        val arr = bd.getAsJsonArray("chat_messages")
            ?: return@withContext DsHistory(emptyList(), null)
        val items = mutableListOf<ChatItem>()
        var lastAssistantId: Long? = null
        var lastAnyId: Long? = null
        for (el in arr) {
            if (!el.isJsonObject) continue
            val o = el.asJsonObject
            val mid = o.get("message_id")?.let { runCatching { it.asJsonPrimitive.asLong }.getOrNull() } ?: continue
            val role = o.stringOrNull("role").orEmpty()
            val isUser = role.equals("USER", true)
            val content = buildString {
                val frs = o.getAsJsonArray("fragments")
                if (frs != null) {
                    for (f in frs) {
                        if (!f.isJsonObject) continue
                        val fo = f.asJsonObject
                        val type = fo.stringOrNull("type").orEmpty()
                        if (type.equals("THINK", true)) continue
                        val c = fo.stringOrNull("content").orEmpty()
                        if (c.isNotEmpty()) append(c)
                    }
                }
            }.ifBlank { o.stringOrNull("content").orEmpty() }
            val sec = o.get("inserted_at")?.let { runCatching { it.asJsonPrimitive.asDouble }.getOrNull() } ?: 0.0
            val ts = if (sec > 0) (sec * 1000).toLong() else System.currentTimeMillis()
            if (content.isNotBlank()) {
                items.add(ChatItem(mid, if (isUser) "user" else "assistant", content.trim(), ts))
            }
            lastAnyId = mid
            if (!isUser) lastAssistantId = mid
        }
        DsHistory(items, lastAssistantId ?: lastAnyId)
    }

    /** Fetches the logged-in DeepSeek profile display name (best effort). */
    suspend fun fetchProfileName(): String? = withContext(Dispatchers.IO) {
        val tok = token()
        if (tok.isBlank()) return@withContext null
        try {
            val root = apiGet(tok, "/users/current")
            val bd = root.getAsJsonObject("data")?.getAsJsonObject("biz_data")
            val profile = bd?.getAsJsonObject("id_profile")
            val name = profile?.stringOrNull("name")?.takeIf { it.isNotBlank() }
                ?: profile?.stringOrNull("email")?.substringBefore("@")?.takeIf { it.isNotBlank() }
                ?: bd?.stringOrNull("email")?.substringBefore("@")?.takeIf { it.isNotBlank() }
            name?.trim()
        } catch (e: Exception) {
            null
        }
    }

    private fun apiGet(tok: String, path: String): JsonObject {
        val request = Request.Builder()
            .url("$BASE$path")
            .headers(authHeaders(tok))
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val parsed = parseHttpError(response.code, raw)
                if (response.code == 401 || response.code == 403 || raw.contains("40002") || raw.contains("40003") || parsed.contains("INVALID_TOKEN", true)) {
                    throw TokenExpiredException("DeepSeek login expired — please login again")
                }
                throw IllegalStateException(parsed)
            }
            val root = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull()
                ?: throw IllegalStateException("DeepSeek: bad response")
            checkBizError(raw, root, "request")
            return root
        }
    }

    /**
     * Streams a chat reply from DeepSeek. [onDelta] is called on an IO thread with each
     * new piece of text. Returns the full final answer.
     */
    suspend fun chatStream(
        prompt: String,
        thinking: Boolean,
        search: Boolean,
        onDelta: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val tok = token()
        if (tok.isBlank()) {
            throw IllegalStateException("DeepSeek account not logged in. Tap the top bar and login first.")
        }
        var sessionId = repository.getSetting("deepseek_session_id").orEmpty().trim()
        var parentId = repository.getSetting("deepseek_parent_id")?.trim()?.toLongOrNull()
        var attempt = 0
        while (true) {
            try {
                return@withContext streamOnce(tok, sessionId, parentId, prompt, thinking, search, onDelta)
            } catch (e: SessionInvalidException) {
                if (attempt == 0) {
                    attempt++
                    Log.w(TAG, "DeepSeek session invalid (${e.message}) — creating a new session and retrying")
                    clearSession()
                    sessionId = ""
                    parentId = null
                } else {
                    throw IllegalStateException(e.message ?: "DeepSeek session error")
                }
            }
        }
        @Suppress("UNREACHABLE_CODE")
        ""
    }

    private suspend fun streamOnce(
        tok: String,
        sessionIdIn: String,
        parentId: Long?,
        prompt: String,
        thinking: Boolean,
        search: Boolean,
        onDelta: (String) -> Unit
    ): String {
        val sessionId = sessionIdIn.ifBlank {
            val fresh = createSession(tok)
            repository.saveSetting("deepseek_session_id", fresh)
            repository.saveSetting("deepseek_parent_id", "")
            fresh
        }

        val challenge = createPowChallenge(tok)
        val powHeader = solvePow(challenge)

        val body = JsonObject().apply {
            addProperty("chat_session_id", sessionId)
            if (parentId != null) addProperty("parent_message_id", parentId) else add("parent_message_id", JsonNull.INSTANCE)
            addProperty("prompt", prompt)
            add("ref_file_ids", JsonArray())
            addProperty("thinking_enabled", thinking)
            addProperty("search_enabled", search)
        }

        val request = Request.Builder()
            .url("$BASE/chat/completion")
            .header("Authorization", "Bearer $tok")
            .header("x-client-platform", "web")
            .header("x-client-version", "1.0.0-always")
            .header("x-app-version", "20241129.1")
            .header("x-client-locale", "en_US")
            .header("x-ds-pow-response", powHeader)
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream")
            .header("User-Agent", UA)
            .post(body.toString().toRequestBody(jsonType))
            .build()

        client.newCall(request).execute().use { response ->
            val contentType = response.header("Content-Type").orEmpty()
            if (!response.isSuccessful || !contentType.contains("event-stream")) {
                val raw = response.body?.string().orEmpty()
                val msg = parseHttpError(response.code, raw)
                if (isSessionError(response.code, raw, msg)) throw SessionInvalidException(msg)
                if (response.code == 401 || raw.contains("40003") || msg.contains("INVALID_TOKEN", true) || raw.contains("40002")) {
                    throw TokenExpiredException("DeepSeek login expired — please login again")
                }
                throw IllegalStateException(msg)
            }

            val fragments = mutableListOf<Frag>()
            var curType = "RESPONSE"
            var rendered = ""
            var msgId: Long? = null

            fun render(): String = buildString {
                for (f in fragments) {
                    if (f.type.equals("THINK", true)) continue
                    append(f.content)
                }
            }

            fun emit() {
                val full = render()
                if (full.length >= rendered.length && full.startsWith(rendered)) {
                    val delta = full.substring(rendered.length)
                    if (delta.isNotEmpty()) {
                        rendered = full
                        onDelta(delta)
                    }
                } else {
                    rendered = full
                }
            }

            val source = response.body!!.source()
            while (true) {
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val payload = line.substring(5).trim()
                if (payload.isEmpty() || payload == "[DONE]") continue
                val obj = runCatching { JsonParser.parseString(payload).asJsonObject }.getOrNull() ?: continue

                val p = obj.stringOrNull("p")
                val o = obj.stringOrNull("o")
                val vEl = obj.get("v")

                if (p != null) {
                    when {
                        p.endsWith("/content") && o == "APPEND" -> {
                            val piece = primitiveString(vEl)
                            if (piece.isNotEmpty()) {
                                if (fragments.isEmpty()) fragments.add(Frag(curType, ""))
                                fragments[fragments.lastIndex].content += piece
                                emit()
                            }
                        }
                        p == "response/fragments" && o == "APPEND" && vEl != null && vEl.isJsonArray -> {
                            for (el in vEl.asJsonArray) appendFragment(el, fragments) { curType = it }
                            emit()
                        }
                        p == "response/fragments" && o == "SET" && vEl != null && vEl.isJsonArray -> {
                            fragments.clear()
                            for (el in vEl.asJsonArray) appendFragment(el, fragments) { curType = it }
                            emit()
                        }
                        p == "response/status" -> {
                            val st = primitiveString(vEl)
                            if (st == "FINISHED" && msgId == null) {
                                // no-op; message id comes from snapshot/ready events
                            }
                        }
                        p == "response" && o == "BATCH" && vEl != null && vEl.isJsonArray -> {
                            for (item in vEl.asJsonArray) {
                                if (!item.isJsonObject) continue
                                val io = item.asJsonObject
                                val ip = io.stringOrNull("p")
                                if (ip != null && ip.endsWith("/content")) {
                                    val iv = io.get("v")
                                    val piece = primitiveString(iv)
                                    if (piece.isNotEmpty()) {
                                        if (fragments.isEmpty()) fragments.add(Frag(curType, ""))
                                        fragments[fragments.lastIndex].content += piece
                                    }
                                }
                            }
                            emit()
                        }
                    }
                    continue
                }

                if (vEl == null) continue
                when {
                    vEl.isJsonObject -> {
                        val vo = vEl.asJsonObject
                        val resp = vo.get("response")
                        if (resp != null && resp.isJsonObject) {
                            val ro = resp.asJsonObject
                            ro.get("message_id")?.let { if (it.isJsonPrimitive) msgId = runCatching { it.asJsonPrimitive.asLong }.getOrNull() }
                            val frs = ro.get("fragments")
                            if (frs != null && frs.isJsonArray) {
                                fragments.clear()
                                for (el in frs.asJsonArray) appendFragment(el, fragments) { curType = it }
                                emit()
                            }
                        } else if (vo.has("response_message_id")) {
                            val rid = vo.get("response_message_id")
                            if (rid != null && rid.isJsonPrimitive) {
                                msgId = runCatching { rid.asJsonPrimitive.asLong }.getOrNull()
                            }
                        }
                    }
                    vEl.isJsonPrimitive && vEl.asJsonPrimitive.isString -> {
                        val piece = vEl.asJsonPrimitive.asString
                        if (piece.isNotEmpty()) {
                            if (fragments.isEmpty()) fragments.add(Frag(curType, ""))
                            fragments[fragments.lastIndex].content += piece
                            emit()
                        }
                    }
                }
            }

            if (msgId != null) {
                repository.saveSetting("deepseek_parent_id", msgId.toString())
            }
            repository.saveSetting("deepseek_session_id", sessionId)
            return rendered
        }
    }

    private fun appendFragment(el: JsonElement, out: MutableList<Frag>, setType: (String) -> Unit) {
        if (!el.isJsonObject) return
        val fo = el.asJsonObject
        val type = fo.stringOrNull("type") ?: "RESPONSE"
        val content = fo.stringOrNull("content") ?: ""
        setType(type)
        out.add(Frag(type, content))
    }

    private fun primitiveString(el: JsonElement?): String {
        if (el == null || el.isJsonNull) return ""
        return when {
            el.isJsonPrimitive -> runCatching { el.asJsonPrimitive.asString }.getOrDefault("")
            else -> ""
        }
    }

    // ---------- API calls ----------

    private fun createSession(tok: String): String {
        val request = Request.Builder()
            .url("$BASE/chat_session/create")
            .headers(authHeaders(tok))
            .post("{}".toRequestBody(jsonType))
            .build()
        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IllegalStateException(parseHttpError(response.code, raw))
            val root = JsonParser.parseString(raw).asJsonObject
            checkBizError(raw, root, "create session")
            val data = root.getAsJsonObject("data")
            val bizData = data?.getAsJsonObject("biz_data")
            val session = bizData?.getAsJsonObject("chat_session")
            val id = session?.stringOrNull("id").orEmpty()
            if (id.isBlank()) throw IllegalStateException("Could not create DeepSeek session: bad response")
            return id
        }
    }

    private fun createPowChallenge(tok: String): JsonObject {
        val reqBody = JsonObject().apply { addProperty("target_path", "/api/v0/chat/completion") }
        val request = Request.Builder()
            .url("$BASE/chat/create_pow_challenge")
            .headers(authHeaders(tok))
            .post(reqBody.toString().toRequestBody(jsonType))
            .build()
        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IllegalStateException(parseHttpError(response.code, raw))
            val root = JsonParser.parseString(raw).asJsonObject
            checkBizError(raw, root, "pow challenge")
            val data = root.getAsJsonObject("data") ?: throw IllegalStateException("Bad PoW response")
            val bizData = data.getAsJsonObject("biz_data") ?: throw IllegalStateException("Bad PoW response")
            val ch = bizData.getAsJsonObject("challenge") ?: throw IllegalStateException("Bad PoW response")
            return ch
        }
    }

    private fun solvePow(challenge: JsonObject): String {
        val chStr = challenge.stringOrNull("challenge") ?: ""
        val salt = challenge.stringOrNull("salt") ?: ""
        val signature = challenge.stringOrNull("signature") ?: ""
        val targetPath = challenge.stringOrNull("target_path") ?: "/api/v0/chat/completion"
        val difficulty = challenge.get("difficulty")?.let { runCatching { it.asJsonPrimitive.asLong }.getOrNull() } ?: 0L
        val expireAt = challenge.get("expire_at")?.let { runCatching { it.asJsonPrimitive.asLong }.getOrNull() } ?: 0L

        val base = "${salt}_${expireAt}_"
        val answer = PowCalculator.solve(base, chStr, difficulty)

        val sol = JsonObject().apply {
            addProperty("algorithm", "DeepSeekHashV1")
            addProperty("challenge", chStr)
            addProperty("salt", salt)
            addProperty("answer", answer)
            addProperty("signature", signature)
            addProperty("target_path", targetPath)
        }
        return Base64.encodeToString(sol.toString().toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
    }

    private fun authHeaders(tok: String) = okhttp3.Headers.Builder()
        .add("Authorization", "Bearer $tok")
        .add("x-client-platform", "web")
        .add("x-client-version", "1.0.0-always")
        .add("x-app-version", "20241129.1")
        .add("x-client-locale", "en_US")
        .add("Content-Type", "application/json")
        .add("User-Agent", UA)
        .build()

    // ---------- error helpers ----------

    private fun checkBizError(raw: String, root: JsonObject, action: String) {
        val code = root.get("code")?.let { runCatching { it.asJsonPrimitive.asInt }.getOrNull() } ?: 0
        if (code != 0) {
            val msg = root.stringOrNull("msg").orEmpty()
            if (code == 40002 || code == 40003 || msg.contains("TOKEN", true)) {
                throw TokenExpiredException("DeepSeek login expired — please login again")
            }
            throw IllegalStateException("DeepSeek $action failed: ${msg.ifBlank { "code $code" }}")
        }
        val data = root.getAsJsonObject("data") ?: return
        val bizCode = data.get("biz_code")?.let { runCatching { it.asJsonPrimitive.asInt }.getOrNull() } ?: 0
        if (bizCode != 0) {
            val bizMsg = data.stringOrNull("biz_msg").orEmpty()
            if (bizMsg.contains("SESSION", true) || bizMsg.contains("TOKEN", true)) {
                throw SessionInvalidException("DeepSeek session error: ${bizMsg.ifBlank { "biz_code $bizCode" }}")
            }
            throw IllegalStateException("DeepSeek $action failed: ${bizMsg.ifBlank { "biz_code $bizCode" }}")
        }
    }

    private fun isSessionError(code: Int, raw: String, parsedMessage: String): Boolean {
        val lower = (raw + " " + parsedMessage).lowercase()
        return lower.contains("chat_session") || lower.contains("session not found") ||
            lower.contains("invalid session") || lower.contains("session_id") ||
            (code == 404 && lower.contains("session"))
    }

    private fun parseHttpError(code: Int, raw: String): String {
        val apiMsg = runCatching {
            val root = JsonParser.parseString(raw).asJsonObject
            root.stringOrNull("msg")
                ?: root.getAsJsonObject("toast")?.stringOrNull("content")
                ?: root.getAsJsonObject("data")?.stringOrNull("biz_msg")
        }.getOrNull()
        val hint = when (code) {
            400 -> "Bad request"
            401 -> "DeepSeek login expired — login again"
            403 -> "Access denied"
            404 -> "Not found"
            429 -> "Too many requests — try again shortly"
            in 500..599 -> "DeepSeek server error"
            else -> "HTTP $code"
        }
        val detail = (apiMsg ?: raw.replace(Regex("\\s+"), " ")).trim().take(240)
        return if (detail.isBlank()) "$hint ($code)" else "$hint: $detail"
    }

    private fun JsonObject.stringOrNull(key: String): String? {
        val el = get(key) ?: return null
        if (el.isJsonNull || !el.isJsonPrimitive) return null
        return runCatching { el.asJsonPrimitive.asString }.getOrNull()
    }

    companion object {
        private const val TAG = "DeepSeekClient"
        private const val BASE = "https://chat.deepseek.com/api/v0"
        private const val UA =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    }
}
