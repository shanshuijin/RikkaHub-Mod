package me.rerere.rikkahub.data.ai.quota

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.ai.provider.ProviderSetting
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * New API 的 OpenAI 兼容额度接口：
 * - GET /v1/dashboard/billing/subscription -> hard_limit_usd（剩余 + 已用）
 * - GET /v1/dashboard/billing/usage -> total_usage（已用，按“分”返回）
 *
 * TokenAuth 接受提供商里已有的 sk- key，不需要额外的用户 access token。
 * 返回的金额单位由站点“额度显示类型”决定，这里只做数值展示，不强行标 USD/CNY。
 */
class NewApiBillingService(client: OkHttpClient) {
    private val client = client.newBuilder()
        .callTimeout(10, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun fetch(provider: ProviderSetting.ApiKey): NewApiBilling = withContext(Dispatchers.IO) {
        val base = provider.baseUrl.trim().trimEnd('/')
        if (base.isBlank()) throw IOException("未填写 Base URL")
        val key = firstKey(provider.apiKey)
        if (key.isBlank()) throw IOException("未填写 API Key")

        val root = base.removeSuffix("/v1")
        val total = readAmount(
            url = "$root/v1/dashboard/billing/subscription",
            key = key,
            provider = provider,
            preferredField = "hard_limit_usd",
            fallbackField = "soft_limit_usd",
        )
        val used = (readAmount(
            url = "$root/v1/dashboard/billing/usage",
            key = key,
            provider = provider,
            preferredField = "total_usage",
        ) ?: throw IOException("额度接口没有返回 total_usage")) / 100.0
        NewApiBilling(total = total, used = used)
    }

    private fun readAmount(
        url: String,
        key: String,
        provider: ProviderSetting.ApiKey,
        preferredField: String,
        fallbackField: String? = null,
    ): Double? {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $key")
            .header("Accept", "application/json")
            .apply {
                provider.customHeaders
                    .filter { it.name.isNotBlank() }
                    .forEach { header(it.name.trim(), it.value) }
            }
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}: ${body.take(160)}")
            }
            val obj = runCatching { json.parseToJsonElement(body).jsonObject }
                .getOrElse { throw IOException("返回不是 JSON: ${body.take(120)}") }
            obj["error"]?.let { error ->
                val message = runCatching { error.jsonObject["message"]?.jsonPrimitive?.content }
                    .getOrNull()
                throw IOException(message ?: error.toString().take(200))
            }
            return obj.amount(preferredField) ?: fallbackField?.let { obj.amount(it) }
        }
    }

    private fun JsonObject.amount(field: String): Double? =
        get(field)?.jsonPrimitive?.doubleOrNull

    private fun firstKey(raw: String): String =
        raw.split(Regex("[\\s,]+"))
            .map { it.trim() }
            .firstOrNull { it.isNotBlank() }
            .orEmpty()
}

data class NewApiBilling(
    val total: Double?,
    val used: Double,
) {
    val balance: Double? get() = total?.minus(used)
}
