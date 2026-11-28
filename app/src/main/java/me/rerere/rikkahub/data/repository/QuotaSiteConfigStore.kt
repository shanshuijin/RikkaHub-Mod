package me.rerere.rikkahub.data.repository

import android.content.Context
import kotlinx.coroutines.Dispatchers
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

    suspend fun load(): Map<String, QuotaSiteConfig> = withContext(Dispatchers.IO) {
        val raw = prefs.getString(KEY_CONFIGS, null) ?: return@withContext emptyMap()
        runCatching {
            json.decodeFromString<Map<String, QuotaSiteConfig>>(raw)
        }.getOrDefault(emptyMap())
    }

    suspend fun save(config: QuotaSiteConfig) = withContext(Dispatchers.IO) {
        val all = loadSync().toMutableMap()
        all[config.origin] = config
        prefs.edit().putString(KEY_CONFIGS, json.encodeToString(all)).apply()
    }

    suspend fun remove(origin: String) = withContext(Dispatchers.IO) {
        val all = loadSync().toMutableMap()
        all.remove(origin)
        prefs.edit().putString(KEY_CONFIGS, json.encodeToString(all)).apply()
    }

    private fun loadSync(): Map<String, QuotaSiteConfig> {
        val raw = prefs.getString(KEY_CONFIGS, null) ?: return emptyMap()
        return runCatching {
            json.decodeFromString<Map<String, QuotaSiteConfig>>(raw)
        }.getOrDefault(emptyMap())
    }

    private companion object {
        const val KEY_CONFIGS = "configs"
    }
}
