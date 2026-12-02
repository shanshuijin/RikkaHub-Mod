package me.rerere.rikkahub.data.ai.quota

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import me.rerere.rikkahub.data.repository.QuotaSiteConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * New API 的管理端只读接口：
 * - GET /api/status      公开，拿 quota_per_unit / 汇率 / 显示类型
 * - GET /api/user/self   UserAuth，拿钱包 quota、used_quota、request_count
 * - GET /api/data/self   UserAuth，按时间范围拿 count / quota（数据看板）
 *
 * UserAuth 需要控制台的系统访问令牌 + New-Api-User 用户 ID，不是 sk- API Key。
 */
class NewApiQuotaClient(client: OkHttpClient) {
    private val client = client.newBuilder()
        // 部分中转站的 /api/status 有几十 KB，线路慢时 15s 会误报 timeout；
        // 45s 只影响额度接口，不占用聊天请求
        .callTimeout(45, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * 用站点账号密码登录，拿 access_token + 用户 ID。
     * 所有站点同一套账号时，调用方只需要保存一份 QuotaLoginCredential。
     */
    suspend fun login(origin: String, username: String, password: String): QuotaLoginResult =
        withContext(Dispatchers.IO) {
            val payload = buildJsonObject {
                put("username", username)
                put("password", password)
            }.toString()
            val request = Request.Builder()
                .url(origin + "/api/user/login")
                .header("Accept", "application/json")
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException("HTTP " + response.code + ": " + body.take(160))
                }
                val root = runCatching { json.parseToJsonElement(body) as JsonObject }
                    .getOrElse { throw IOException("登录返回不是 JSON: " + body.take(120)) }
                if (root["success"]?.jsonPrimitive?.booleanOrNull == false) {
                    throw IOException(root["message"]?.jsonPrimitive?.content ?: "登录失败")
                }
                val data = root["data"] as? JsonObject
                    ?: throw IOException("登录返回格式异常")
                val token = data["access_token"]?.jsonPrimitive?.content
                    ?: data["token"]?.jsonPrimitive?.content
                    ?: throw IOException("该站登录没有返回 access_token（可能需要 2FA/Passkey，请改用系统令牌配置）")
                val userId = (data["user"] as? JsonObject)
                    ?.get("id")?.jsonPrimitive?.content
                    ?: data["user_id"]?.jsonPrimitive?.content
                    ?: data["id"]?.jsonPrimitive?.content
                    ?: throw IOException("登录返回没有用户 ID")
                val rawExpiry = data["access_expires_at"]?.jsonPrimitive?.longOrNull ?: 0L
                val normalized = if (rawExpiry > 10_000_000_000L) rawExpiry / 1000 else rawExpiry
                // 有些站点不返回过期时间；保守按 1 小时视为过期，靠保存的账号密码自动续
                val expiresAt = if (normalized > 0) normalized else System.currentTimeMillis() / 1000 + 3600
                QuotaLoginResult(token, userId, expiresAt)
            }
        }

    suspend fun fetchStatus(origin: String): QuotaServerStatus = withContext(Dispatchers.IO) {
        val root = try {
            getJson(origin + "/api/status", null)
        } catch (error: IOException) {
            if (error.message?.contains("HTTP 404") == true) {
                throw UnsupportedQuotaSiteException("不是 New API 站点")
            }
            throw error
        }
        val data = (root["data"] as? JsonObject) ?: root
        val quotaPerUnit = data["quota_per_unit"]?.jsonPrimitive?.doubleOrNull
            ?: data["quotaPerUnit"]?.jsonPrimitive?.doubleOrNull
            ?: throw UnsupportedQuotaSiteException("不是 New API 站点：缺少 quota_per_unit")
        val exchangeRate = data["usd_exchange_rate"]?.jsonPrimitive?.doubleOrNull
            ?: data["usdExchangeRate"]?.jsonPrimitive?.doubleOrNull
            ?: 1.0
        val explicitType = data["quota_display_type"]?.jsonPrimitive?.content
            ?: data["quotaDisplayType"]?.jsonPrimitive?.content
        val displayInCurrency = data["display_in_currency"]?.jsonPrimitive?.booleanOrNull
        val type = explicitType?.uppercase()
            ?: if (displayInCurrency == false) "TOKENS" else "USD"
        val passwordLoginEnabled = data["password_login_enabled"]?.jsonPrimitive?.booleanOrNull ?: true
        val customCurrencySymbol = data["custom_currency_symbol"]?.jsonPrimitive?.content
            ?.takeIf { it.isNotBlank() }
        val customCurrencyExchangeRate =
            data["custom_currency_exchange_rate"]?.jsonPrimitive?.doubleOrNull ?: 1.0
        QuotaServerStatus(
            quotaPerUnit = quotaPerUnit,
            exchangeRate = exchangeRate,
            displayType = type,
            passwordLoginEnabled = passwordLoginEnabled,
            customCurrencySymbol = customCurrencySymbol,
            customCurrencyExchangeRate = customCurrencyExchangeRate,
        )
    }

    suspend fun fetchWallet(config: QuotaSiteConfig): QuotaWallet = withContext(Dispatchers.IO) {
        val root = getJson(config.origin + "/api/user/self", config)
        val data = (root["data"] as? JsonObject) ?: root
        QuotaWallet(
            balanceRaw = data.amount("quota") ?: throw IOException("用户信息里没有 quota"),
            usedRaw = data.amount("used_quota") ?: 0.0,
            requestCount = data["request_count"]?.jsonPrimitive?.intOrNull ?: 0,
        )
    }

    suspend fun fetchPeriod(config: QuotaSiteConfig, startSeconds: Long, endSeconds: Long): QuotaPeriod =
        withContext(Dispatchers.IO) {
            val url = config.origin + "/api/data/self?start_timestamp=" + startSeconds +
                "&end_timestamp=" + endSeconds
            val root = getJson(url, config)
            val rows = root["data"] as? JsonArray ?: throw IOException("数据看板没有返回列表")
            var quota = 0.0
            var calls = 0
            var tokens = 0L
            val daily = mutableMapOf<LocalDate, Triple<Double, Int, Long>>()
            val zone = ZoneId.systemDefault()
            rows.forEach { row ->
                val obj = row as? JsonObject ?: return@forEach
                val rowQuota = obj.amount("quota") ?: 0.0
                val rowCalls = obj["count"]?.jsonPrimitive?.intOrNull ?: 0
                val rowTokens = obj["token_used"]?.jsonPrimitive?.intOrNull?.toLong() ?: 0L
                quota += rowQuota
                calls += rowCalls
                tokens += rowTokens
                val timestamp = obj["created_at"]?.jsonPrimitive?.longOrNull ?: 0L
                if (timestamp > 0L) {
                    val seconds = if (timestamp > 10_000_000_000L) timestamp / 1000 else timestamp
                    val date = LocalDate.ofInstant(Instant.ofEpochSecond(seconds), zone)
                    val previous = daily[date] ?: Triple(0.0, 0, 0L)
                    daily[date] = Triple(
                        previous.first + rowQuota,
                        previous.second + rowCalls,
                        previous.third + rowTokens,
                    )
                }
            }
            val dailyPoints = daily.entries
                .sortedBy { it.key }
                .map { (date, value) -> QuotaDailyPoint(date, value.first, value.second, value.third) }
            QuotaPeriod(quota, calls, tokens, dailyPoints)
        }

    private fun getJson(url: String, config: QuotaSiteConfig?): JsonObject {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
        if (config != null) {
            builder.header("Authorization", "Bearer " + config.accessToken)
            builder.header("New-Api-User", config.userId)
        }
        client.newCall(builder.get().build()).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException("HTTP " + response.code + ": " + body.take(160))
            }
            val root = runCatching { json.parseToJsonElement(body) as JsonObject }
                .getOrElse { throw IOException("返回不是 JSON: " + body.take(120)) }
            val success = root["success"]?.jsonPrimitive?.booleanOrNull
            if (success == false) {
                val message = root["message"]?.jsonPrimitive?.content
                    ?: root["error"]?.toString()?.take(200)
                    ?: "接口返回失败"
                throw IOException(message)
            }
            return root
        }
    }

    private fun JsonObject.amount(field: String): Double? =
        get(field)?.jsonPrimitive?.doubleOrNull
}

data class QuotaLoginResult(
    val accessToken: String,
    val userId: String,
    val expiresAt: Long,
)

class UnsupportedQuotaSiteException(message: String) : IOException(message)

data class QuotaServerStatus(
    val quotaPerUnit: Double,
    val exchangeRate: Double,
    val displayType: String,
    val passwordLoginEnabled: Boolean = true,
    val customCurrencySymbol: String? = null,
    val customCurrencyExchangeRate: Double = 1.0,
) {
    fun toDisplay(raw: Double): Double = when (displayType) {
        "CNY" -> raw / quotaPerUnit.coerceAtLeast(1.0) * exchangeRate
        "TOKENS" -> raw
        else -> raw / quotaPerUnit.coerceAtLeast(1.0)
    }
}

data class QuotaWallet(
    val balanceRaw: Double,
    val usedRaw: Double,
    val requestCount: Int,
)

data class QuotaDailyPoint(
    val date: LocalDate,
    val spendRaw: Double,
    val calls: Int,
    val tokens: Long,
)

data class QuotaPeriod(
    val spendRaw: Double,
    val calls: Int,
    val tokens: Long,
    val daily: List<QuotaDailyPoint> = emptyList(),
)
