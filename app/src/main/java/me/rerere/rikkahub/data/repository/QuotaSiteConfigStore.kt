package me.rerere.rikkahub.data.repository

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 一个 New API 站点的系统访问凭据；origin 形如 https://api.example.com */
@Serializable
data class QuotaSiteConfig(
    val origin: String,
    val accessToken: String,
    val userId: String,
    /** 登录接口返回的 access token 过期时间（Unix 秒）；0 表示手动令牌/不自动过期 */
    val expiresAt: Long = 0,
    /** 该站单独的登录账号；为空时使用全局共用账号 */
    val username: String? = null,
    val password: String? = null,
    /** 接口返回的额度单位换算到 CNY 的倍率；100 额度=1 元时填 0.01 */
    val displayRate: Double = 1.0,
)

/** 所有站点共用的 New API 账号密码；只存在本机，用于 token 过期后自动重新登录 */
@Serializable
data class QuotaLoginCredential(
    val username: String,
    val password: String,
)

/**
 * 额度页的站点凭据。系统访问令牌只存在应用私有 SharedPreferences 里，
 * 不写日志、不进聊天备份；换令牌后调用 refresh 即可。
 */
class QuotaSiteConfigStore(
    context: Context,
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    private val prefs = context.getSharedPreferences("quota_site_configs", Context.MODE_PRIVATE)
    private val mutex = Mutex()

    suspend fun load(): Map<String, QuotaSiteConfig> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val raw = prefs.getString(KEY_CONFIGS, null) ?: return@withLock emptyMap()
            runCatching {
                json.decodeFromString<Map<String, QuotaSiteConfig>>(raw)
            }.getOrDefault(emptyMap())
        }
    }

    suspend fun save(config: QuotaSiteConfig) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val all = loadSync().toMutableMap()
            all[config.origin] = config
            prefs.edit().putString(KEY_CONFIGS, json.encodeToString(all)).apply()
        }
    }

    suspend fun remove(origin: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val all = loadSync().toMutableMap()
            all.remove(origin)
            prefs.edit().putString(KEY_CONFIGS, json.encodeToString(all)).apply()
        }
    }

    suspend fun loadCredential(): QuotaLoginCredential? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val raw = prefs.getString(KEY_LOGIN, null) ?: return@withLock null
            runCatching { json.decodeFromString<QuotaLoginCredential>(raw) }.getOrNull()
        }
    }

    suspend fun saveCredential(credential: QuotaLoginCredential) = withContext(Dispatchers.IO) {
        mutex.withLock {
            prefs.edit().putString(KEY_LOGIN, json.encodeToString(credential)).apply()
        }
    }

    suspend fun clearCredential() = withContext(Dispatchers.IO) {
        mutex.withLock {
            prefs.edit().remove(KEY_LOGIN).apply()
        }
    }

    private fun loadSync(): Map<String, QuotaSiteConfig> {
        val raw = prefs.getString(KEY_CONFIGS, null) ?: return emptyMap()
        return runCatching {
            json.decodeFromString<Map<String, QuotaSiteConfig>>(raw)
        }.getOrDefault(emptyMap())
    }

    private companion object {
        const val KEY_CONFIGS = "configs"
        const val KEY_LOGIN = "login"
    }
}
