package com.watch.shorts

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.wear.remote.interactions.RemoteActivityHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Request
import org.json.JSONObject

data class DeviceCodeInfo(
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val expiresInSec: Int,
    val intervalSec: Int
)

sealed class DeviceAuthStartResult {
    data class CodeReady(val info: DeviceCodeInfo) : DeviceAuthStartResult()
    data class MissingClientConfig(val setupUrl: String) : DeviceAuthStartResult()
    data class Error(val message: String) : DeviceAuthStartResult()
}

class AuthManager(context: Context) {

    companion object {
        const val DEFAULT_CLIENT_ID = "__WS_CLIENT_ID__"
        const val DEFAULT_CLIENT_SECRET = "__WS_CLIENT_SECRET__"

        const val ACTION_SET_AUTH = "com.watch.shorts.SET_AUTH"
        const val CLOUD_CONSOLE_URL = "https://console.cloud.google.com/apis/credentials"

        private const val PREFS_NAME = "watch_shorts_auth"
        private const val KEY_CLIENT_ID = "client_id"
        private const val KEY_CLIENT_SECRET = "client_secret"
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_REFRESH_TOKEN = "refresh_token"
        private const val KEY_EXPIRES_AT = "expires_at"
        private const val KEY_ACCOUNT_LABEL = "account_label"

        private const val SCOPE_YOUTUBE = "https://www.googleapis.com/auth/youtube.readonly"
    }

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getClientId(): String =
        prefs.getString(KEY_CLIENT_ID, null)?.takeIf { it.isNotBlank() } ?: DEFAULT_CLIENT_ID

    fun getClientSecret(): String =
        prefs.getString(KEY_CLIENT_SECRET, null)?.takeIf { it.isNotBlank() } ?: DEFAULT_CLIENT_SECRET

    fun saveClientConfig(clientId: String, clientSecret: String) {
        prefs.edit()
            .putString(KEY_CLIENT_ID, clientId.trim())
            .putString(KEY_CLIENT_SECRET, clientSecret.trim())
            .apply()
    }

    fun isSignedIn(): Boolean =
        !prefs.getString(KEY_REFRESH_TOKEN, null).isNullOrBlank() ||
            !prefs.getString(KEY_ACCESS_TOKEN, null).isNullOrBlank()

    fun getAccountLabel(): String =
        prefs.getString(KEY_ACCOUNT_LABEL, null)?.takeIf { it.isNotBlank() } ?: "Аккаунт"

    fun signOut() {
        prefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_EXPIRES_AT)
            .remove(KEY_ACCOUNT_LABEL)
            .apply()
    }

    fun openUrlOnPhone(url: String): Boolean {
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW)
                .addCategory(Intent.CATEGORY_BROWSABLE)
                .setData(Uri.parse(url))
            RemoteActivityHelper(appContext).startRemoteActivity(intent)
            true
        }.getOrDefault(false)
    }

    suspend fun startDeviceAuth(): DeviceAuthStartResult = withContext(Dispatchers.IO) {
        val clientId = getClientId()
        if (clientId.isBlank()) {
            return@withContext DeviceAuthStartResult.MissingClientConfig(CLOUD_CONSOLE_URL)
        }

        runCatching {
            val form = FormBody.Builder()
                .add("client_id", clientId)
                .add("scope", SCOPE_YOUTUBE)
                .build()

            val req = Request.Builder()
                .url("https://oauth2.googleapis.com/device/code")
                .post(form)
                .build()

            OkHttpDownloader.instance.client.newCall(req).execute().use { resp ->
                val body = resp.body?.string() ?: "{}"
                val json = JSONObject(body)
                if (!resp.isSuccessful) {
                    val err = json.optString("error_description")
                        .ifEmpty { json.optString("error", "HTTP ${resp.code}") }
                    return@withContext DeviceAuthStartResult.Error(err)
                }

                val deviceCode = json.getString("device_code")
                val userCode = json.getString("user_code")
                val verificationUrl = json.optString("verification_url")
                    .ifEmpty { json.optString("verification_uri", "https://www.google.com/device") }
                val expiresIn = json.optInt("expires_in", 600)
                val interval = json.optInt("interval", 5).coerceAtLeast(3)

                DeviceAuthStartResult.CodeReady(
                    DeviceCodeInfo(
                        deviceCode = deviceCode,
                        userCode = userCode,
                        verificationUrl = verificationUrl,
                        expiresInSec = expiresIn,
                        intervalSec = interval
                    )
                )
            }
        }.getOrElse {
            DeviceAuthStartResult.Error(it.message ?: it.javaClass.simpleName)
        }
    }

    suspend fun pollForToken(info: DeviceCodeInfo): Result<String> = withContext(Dispatchers.IO) {
        val clientId = getClientId()
        val clientSecret = getClientSecret()
        val deadline = System.currentTimeMillis() + info.expiresInSec * 1000L
        var intervalMs = info.intervalSec * 1000L

        while (System.currentTimeMillis() < deadline) {
            delay(intervalMs)

            val formBuilder = FormBody.Builder()
                .add("client_id", clientId)
                .add("device_code", info.deviceCode)
                .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
            if (clientSecret.isNotBlank()) {
                formBuilder.add("client_secret", clientSecret)
            }

            val req = Request.Builder()
                .url("https://oauth2.googleapis.com/token")
                .post(formBuilder.build())
                .build()

            val stepResult = runCatching {
                OkHttpDownloader.instance.client.newCall(req).execute().use { resp ->
                    val json = JSONObject(resp.body?.string() ?: "{}")
                    if (resp.isSuccessful && json.has("access_token")) {
                        val accessToken = json.getString("access_token")
                        val refreshToken = json.optString("refresh_token")
                        val expiresIn = json.optLong("expires_in", 3600L)
                        val expiresAt = System.currentTimeMillis() + expiresIn * 1000L

                        prefs.edit()
                            .putString(KEY_ACCESS_TOKEN, accessToken)
                            .apply {
                                if (refreshToken.isNotEmpty()) {
                                    putString(KEY_REFRESH_TOKEN, refreshToken)
                                }
                            }
                            .putLong(KEY_EXPIRES_AT, expiresAt)
                            .apply()

                        val label = fetchChannelTitle(accessToken) ?: "YouTube ✓"
                        prefs.edit().putString(KEY_ACCOUNT_LABEL, label).apply()
                        return@withContext Result.success(label)
                    }

                    when (val error = json.optString("error")) {
                        "authorization_pending" -> null
                        "slow_down" -> {
                            intervalMs += 5000L
                            null
                        }
                        "access_denied" -> Result.failure<String>(Exception("Вход отклонён на телефоне"))
                        "expired_token" -> Result.failure<String>(Exception("Время кода истекло"))
                        else -> {
                            val desc = json.optString("error_description").ifEmpty { error }
                            Result.failure<String>(Exception(desc.ifEmpty { "Ошибка OAuth" }))
                        }
                    }
                }
            }.getOrElse {
                null
            }

            if (stepResult != null) {
                return@withContext stepResult
            }
        }

        Result.failure(Exception("Время ожидания истекло"))
    }

    suspend fun getValidAccessToken(): String? = withContext(Dispatchers.IO) {
        val currentToken = prefs.getString(KEY_ACCESS_TOKEN, null)
        val expiresAt = prefs.getLong(KEY_EXPIRES_AT, 0L)
        if (!currentToken.isNullOrBlank() && System.currentTimeMillis() < expiresAt - 60_000L) {
            return@withContext currentToken
        }

        val refreshToken = prefs.getString(KEY_REFRESH_TOKEN, null)
        val clientId = getClientId()
        if (refreshToken.isNullOrBlank() || clientId.isBlank()) {
            return@withContext currentToken?.takeIf { it.isNotBlank() }
        }

        val clientSecret = getClientSecret()
        runCatching {
            val formBuilder = FormBody.Builder()
                .add("client_id", clientId)
                .add("refresh_token", refreshToken)
                .add("grant_type", "refresh_token")
            if (clientSecret.isNotBlank()) {
                formBuilder.add("client_secret", clientSecret)
            }

            val req = Request.Builder()
                .url("https://oauth2.googleapis.com/token")
                .post(formBuilder.build())
                .build()

            OkHttpDownloader.instance.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val json = JSONObject(resp.body?.string() ?: return@runCatching null)
                val newToken = json.optString("access_token")
                if (newToken.isNotEmpty()) {
                    val expiresIn = json.optLong("expires_in", 3600L)
                    prefs.edit()
                        .putString(KEY_ACCESS_TOKEN, newToken)
                        .putLong(KEY_EXPIRES_AT, System.currentTimeMillis() + expiresIn * 1000L)
                        .apply()
                    newToken
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private fun fetchChannelTitle(accessToken: String): String? = runCatching {
        val req = Request.Builder()
            .url("https://www.googleapis.com/youtube/v3/channels?part=snippet&mine=true")
            .addHeader("Authorization", "Bearer $accessToken")
            .build()
        OkHttpDownloader.instance.client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val json = JSONObject(resp.body?.string() ?: return@runCatching null)
            val items = json.optJSONArray("items") ?: return@runCatching null
            if (items.length() > 0) {
                items.getJSONObject(0).getJSONObject("snippet").optString("title").takeIf { it.isNotEmpty() }
            } else {
                null
            }
        }
    }.getOrNull()
}
