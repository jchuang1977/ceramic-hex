package com.jchuang1977.ceramichex.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.jchuang1977.ceramichex.game.GameMode
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal class LeaderboardFailure(val code: String, val retryAfter: Long = 0) : IOException(code)

internal data class RankingEntry(val id: String, val name: String, val score: Long, val rank: Long)
internal data class RankingBoard(
    val entries: List<RankingEntry>, val myScore: Long?, val myRank: Long?,
    val name: String, val publicId: String, val updatedAt: String,
)

internal object MatchIds {
    fun create(now: Long = System.currentTimeMillis(), random: UUID = UUID.randomUUID()): String {
        val high = ((now and 0xffffffffffffL) shl 16) or 0x7000L or (random.mostSignificantBits and 0xfffL)
        val low = (random.leastSignificantBits and 0x3fffffffffffffffL) or Long.MIN_VALUE
        return UUID(high, low).toString()
    }
}

/** REST uses the platform HTTPS implementation; all network calls run on Dispatchers.IO. */
internal class LeaderboardRepository(context: Context) {
    private val prefs = context.getSharedPreferences("leaderboard", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private val vault = SessionVault(context)
    private var session: JSONObject? = null
    private var sessionLoaded = false
    private val queueLock = Any()
    private var captchaToken: String? = null
    fun setCaptchaToken(token: String) { captchaToken = token }
    val consent: Boolean get() = prefs.getBoolean("consent", false)
    val hasIdentity: Boolean get() = prefs.contains("owner")
    val pendingCount: Int get() = pending().length()
    val hasRankedRun: Boolean get() = prefs.getBoolean("ranked_run", false)

    fun accept() { prefs.edit().putBoolean("consent", true).apply() }
    fun startRun() { prefs.edit().putBoolean("ranked_run", consent && hasIdentity).apply() }
    fun abandonRun() { prefs.edit().remove("ranked_run").apply() }

    // Called only for a completed new run, never for an imported local high score.
    fun enqueue(mode: GameMode, score: Int): Boolean = synchronized(queueLock) {
        if (!hasRankedRun || !consent) return false
        val user = prefs.getString("owner", null) ?: return false
        val queue = pending()
        if (queue.length() >= 50) throw LeaderboardFailure("queue_full")
        queue.put(JSONObject().put("owner", user).put("mode_id", mode.apiId())
            .put("rules_version", 1).put("score", score).put("match_id", MatchIds.create()))
        if (!prefs.edit().putString("pending", queue.toString()).remove("ranked_run").commit()) {
            throw LeaderboardFailure("storage_failed")
        }
        true
    }

    suspend fun player(): String = operation {
        requireConsent()
        ensureSession()
        call("player").getString("display_name")
    }

    suspend fun rename(name: String): String = operation {
        val result = call("rename", JSONObject().put("display_name", name)).getString("display_name")
        invalidateCache()
        result
    }

    fun cached(mode: GameMode, weekly: Boolean): RankingBoard? = prefs.getString(cacheKey(mode, weekly), null)?.let {
        try { parseBoard(JSONObject(it)) } catch (_: org.json.JSONException) { null }
    }

    suspend fun board(mode: GameMode, weekly: Boolean, force: Boolean = false): RankingBoard = operation {
        val cache = cached(mode, weekly)
        if (!force && cache != null &&
            System.currentTimeMillis() - prefs.getLong(cacheKey(mode, weekly) + "_time", 0) in 0..59999) return@operation cache
        val json = call("board", JSONObject().put("mode_id", mode.apiId()).put("rules_version", 1)
            .put("period", if (weekly) "weekly" else "all_time"))
        prefs.edit().putString(cacheKey(mode, weekly), json.toString())
            .putLong(cacheKey(mode, weekly) + "_time", System.currentTimeMillis()).apply()
        parseBoard(json)
    }

    /** Successful items are removed only after a server acknowledgement. */
    suspend fun sync(): String? = operation {
        if (!consent || pendingCount == 0) return@operation null
        ensureSession()
        var notice: String? = null
        while (pendingCount > 0) {
            currentCoroutineContext().ensureActive()
            val queue = pending()
            val item = queue.getJSONObject(0)
            if (item.getString("owner") != session?.getString("user_id")) {
                notice = "identity_changed"
            } else {
                try { call("submit", item); invalidateCache() }
                catch (e: LeaderboardFailure) {
                    if (e.code !in setOf("invalid_score", "match_expired", "match_conflict", "unsupported_rules", "blocked")) throw e
                    notice = e.code
                }
            }
            synchronized(queueLock) {
                val latest = pending()
                val remaining = JSONArray()
                for (i in 0 until latest.length()) {
                    val row = latest.getJSONObject(i)
                    if (row.getString("match_id") != item.getString("match_id")) remaining.put(row)
                }
                if (!prefs.edit().putString("pending", remaining.toString()).commit()) {
                    throw LeaderboardFailure("storage_failed")
                }
            }
        }
        notice
    }

    suspend fun deleteGameData() = operation {
        call("delete")
        prefs.edit().clear().commit()
        // Keep Auth session: deleting this game's data must not delete shared Auth identities.
    }

    private suspend fun <T> operation(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock { block() }
    }

    private fun pending() = JSONArray(prefs.getString("pending", "[]"))
    private fun cacheKey(mode: GameMode, weekly: Boolean) = "board_${mode.apiId()}_$weekly"
    private fun invalidateCache() {
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith("board_") }.forEach { editor.remove(it) }
        editor.apply()
    }
    private fun requireConsent() { if (!consent) throw LeaderboardFailure("consent_required") }

    private fun ensureSession(forceRefresh: Boolean = false) {
        requireConsent()
        if (!sessionLoaded) {
            session = vault.read()
            sessionLoaded = true
        }
        val old = session
        if (old == null && hasIdentity) throw LeaderboardFailure("session_unavailable")
        if (old == null) {
            val body = JSONObject().put("data", JSONObject())
            captchaToken?.let { body.put("gotrue_meta_security", JSONObject().put("captcha_token", it)) }
            captchaToken = null
            val created = request("/auth/v1/signup", body, null)
            saveSession(created)
        } else if (forceRefresh || old.getLong("expires_at") <= System.currentTimeMillis() / 1000 + 60) {
            // A failed refresh never silently replaces the visitor with a new UID.
            val refreshed = request("/auth/v1/token?grant_type=refresh_token",
                JSONObject().put("refresh_token", old.getString("refresh_token")), null)
            saveSession(refreshed)
        }
        if (!hasIdentity) session?.let { prefs.edit().putString("owner", it.getString("user_id")).commit() }
    }

    private fun saveSession(response: JSONObject) {
        val next = JSONObject().put("access_token", response.getString("access_token"))
            .put("refresh_token", response.getString("refresh_token"))
            .put("expires_at", response.optLong("expires_at", System.currentTimeMillis() / 1000 + response.getLong("expires_in")))
            .put("user_id", response.getJSONObject("user").getString("id"))
        try { vault.write(next) }
        catch (_: java.security.GeneralSecurityException) { throw LeaderboardFailure("session_unavailable") }
        session = next
        prefs.edit().putString("owner", next.getString("user_id")).commit()
    }

    private fun call(action: String, data: JSONObject = JSONObject()): JSONObject {
        ensureSession()
        data.put("action", action).put("game_id", "ceramic_hex")
        try { return request("/functions/v1/leaderboard", data, session?.getString("access_token")) }
        catch (e: LeaderboardFailure) {
            if (e.code != "unauthorized") throw e
            ensureSession(forceRefresh = true)
            return request("/functions/v1/leaderboard", data, session?.getString("access_token"))
        }
    }

    private fun request(path: String, body: JSONObject, token: String?): JSONObject {
        val connection = URL(BASE_URL + path).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10000
            connection.readTimeout = 15000
            connection.requestMethod = "POST"
            connection.instanceFollowRedirects = false
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("apikey", PUBLISHABLE_KEY)
            if (token != null) connection.setRequestProperty("Authorization", "Bearer $token")
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val raw = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = try { JSONObject(raw) } catch (_: org.json.JSONException) { JSONObject() }
            if (status !in 200..299) {
                val code = when {
                    status == 401 -> "unauthorized"
                    status == 404 -> "backend_not_deployed"
                    status == 429 -> "rate_limited"
                    status >= 500 -> "backend_unavailable"
                    else -> json.optString("error", json.optString("error_code", "request_failed"))
                }
                throw LeaderboardFailure(code, connection.getHeaderField("Retry-After")?.toLongOrNull() ?: 60)
            }
            return json
        } finally { connection.disconnect() }
    }

    private fun parseBoard(json: JSONObject): RankingBoard {
        val rows = json.getJSONArray("entries")
        val me = json.optJSONObject("me")
        return RankingBoard(List(rows.length()) { i -> rows.getJSONObject(i).let {
            RankingEntry(it.getString("public_id"), it.getString("display_name"), it.getLong("score"), it.getLong("rank"))
        } }, me?.getLong("score"), me?.getLong("rank"), json.getString("display_name"),
            json.getString("public_id"), json.getString("as_of"))
    }

    companion object {
        private const val BASE_URL = "https://qcbbvflgvqkwzdkdxjka.supabase.co"
        private const val PUBLISHABLE_KEY = "sb_publishable_EX1MejnsklmQK7zJdY1-jw_GCBGUBUV"
    }
}

internal fun GameMode.apiId(): String = if (this == GameMode.SPRINT) "sprint" else "classic"

/** Per-install tokens encrypted with an Android Keystore key; backup is disabled in the manifest. */
private class SessionVault(context: Context) {
    private val prefs = context.getSharedPreferences("leaderboard_session", Context.MODE_PRIVATE)
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("leaderboard_session", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("leaderboard_session", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun read(): JSONObject? {
        val encoded = prefs.getString("session", null) ?: return null
        try {
            val bytes = Base64.decode(encoded, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            return JSONObject(String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8))
        } catch (_: java.security.GeneralSecurityException) {
            throw LeaderboardFailure("session_unavailable")
        }
    }
    fun write(value: JSONObject) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val bytes = cipher.iv + cipher.doFinal(value.toString().toByteArray(Charsets.UTF_8))
        if (!prefs.edit().putString("session", Base64.encodeToString(bytes, Base64.NO_WRAP)).commit()) {
            throw LeaderboardFailure("storage_failed")
        }
    }
}
