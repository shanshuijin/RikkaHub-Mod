package me.rerere.rikkahub.ui.pages.quota

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import me.rerere.ai.provider.ProviderSetting
import me.rerere.rikkahub.data.ai.quota.NewApiQuotaClient
import me.rerere.rikkahub.data.ai.quota.QuotaPeriod
import me.rerere.rikkahub.data.ai.quota.QuotaServerStatus
import me.rerere.rikkahub.data.ai.quota.QuotaWallet
import me.rerere.rikkahub.data.ai.quota.UnsupportedQuotaSiteException
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.repository.QuotaLoginCredential
import me.rerere.rikkahub.data.repository.QuotaSiteConfig
import me.rerere.rikkahub.data.repository.QuotaSiteConfigStore
import java.net.URI
import java.time.LocalDate
import java.time.ZoneId

enum class QuotaRange {
    TODAY, WEEK, MONTH, ALL;

    fun startDate(today: LocalDate): LocalDate? = when (this) {
        TODAY -> today
        WEEK -> today.minusDays(6)
        MONTH -> today.withDayOfMonth(1)
        ALL -> null
    }
}

enum class QuotaMetric { SPEND, CALLS, AVERAGE }

data class QuotaSiteItem(
    val origin: String,
    val host: String,
    val providerNames: List<String>,
    val configured: Boolean,
    val wallet: Double? = null,
    val allSpend: Double? = null,
    val allCalls: Int? = null,
    val periodSpend: Double? = null,
    val periodCalls: Int? = null,
    val periodAverage: Double? = null,
    val dailySpend: Map<LocalDate, Double> = emptyMap(),
    val dailyCalls: Map<LocalDate, Int> = emptyMap(),
    val lowBalance: Boolean = false,
    val error: String? = null,
)

data class QuotaDailyItem(
    val date: LocalDate,
    val spend: Double,
    val calls: Int,
) {
    val average: Double? get() = if (calls > 0) spend / calls else null
}

data class QuotaUiState(
    val loading: Boolean = true,
    val range: QuotaRange = QuotaRange.TODAY,
    val metric: QuotaMetric = QuotaMetric.SPEND,
    val sites: List<QuotaSiteItem> = emptyList(),
    val totalSpend: Double? = null,
    val totalCalls: Int? = null,
    val totalAverage: Double? = null,
    val totalWallet: Double? = null,
    val daily: List<QuotaDailyItem> = emptyList(),
    val configuredCount: Int = 0,
    val loginUsername: String? = null,
)

private val OFFICIAL_PROVIDER_HOSTS = listOf(
    "generativelanguage.googleapis.com",
    "aihubmix.com",
    "apimart.ai",
    "api.deepseek.com",
    "ark.cn-beijing.volces.com",
    "open.bigmodel.cn",
    "302.ai",
    "api.x.ai",
    "sui-xiang.com",
    "api.siliconflow.cn",
    "api.openai.com",
    "api.anthropic.com",
    "api.moonshot.cn",
    "openrouter.ai",
    "dashscope.aliyuncs.com",
    "api.minimax.chat",
    "api.minimaxi.com",
    "api.xiaomimimo.com",
    "ai-gateway.vercel.sh",
    "api.stepfun.com",
    "tokenhub.tencentmaas.com",
    "api.groq.com",
    "api.mistral.ai",
    "api.together.xyz",
    "api.fireworks.ai",
    "api.perplexity.ai",
    "api.cohere.com",
    "api.deepinfra.com",
)

class QuotaVM(
    private val settingsStore: SettingsStore,
    private val configStore: QuotaSiteConfigStore,
    private val client: NewApiQuotaClient,
) : ViewModel() {
    private val _ui = MutableStateFlow(QuotaUiState())
    val ui = _ui.asStateFlow()

    private val statusCache = mutableMapOf<String, QuotaServerStatus>()
    private val walletCache = mutableMapOf<String, QuotaWallet>()
    private var configs: Map<String, QuotaSiteConfig> = emptyMap()
    private var job: Job? = null

    init {
        val cached = QuotaMemoryCache.states[_ui.value.range]
        if (cached != null) _ui.value = cached
        if (!QuotaMemoryCache.isFresh(_ui.value.range)) reload()
    }

    fun selectRange(range: QuotaRange) {
        if (range == _ui.value.range) return
        val cached = QuotaMemoryCache.states[range]
        _ui.value = cached ?: _ui.value.copy(
            range = range,
            loading = true,
            sites = emptyList(),
            totalSpend = null,
            totalCalls = null,
            totalWallet = null,
            daily = emptyList(),
        )
        if (!QuotaMemoryCache.isFresh(range)) reload()
    }

    fun selectMetric(metric: QuotaMetric) {
        if (metric == _ui.value.metric) return
        val sorted = _ui.value.copy(metric = metric)
            .let { it.copy(sites = sort(it.sites, metric)) }
        _ui.value = sorted
        QuotaMemoryCache.states[sorted.range] = sorted
    }

    fun refresh() {
        statusCache.clear()
        walletCache.clear()
        QuotaMemoryCache.clear()
        reload()
    }

    fun configFor(origin: String): QuotaSiteConfig? = configs[origin]

    /** 所有站点共用一套账号密码：登录一次，之后每个站点各自换 access token */
    fun loginAll(username: String, password: String) {
        val user = username.trim()
        if (user.isBlank() || password.isBlank()) return
        viewModelScope.launch {
            configStore.saveCredential(QuotaLoginCredential(user, password))
            // 重新登录时清掉自动登录拿到的 token，手动令牌保留
            configs.filterValues { it.expiresAt > 0 && it.username.isNullOrBlank() }
                .keys.toList()
                .forEach { origin -> configStore.remove(origin) }
            statusCache.clear()
            walletCache.clear()
            QuotaMemoryCache.clear()
            reload()
        }
    }

    fun saveConfig(
        origin: String,
        accessToken: String,
        userId: String,
        username: String? = null,
        password: String? = null,
        displayRate: Double? = null,
    ) {
        viewModelScope.launch {
            val existing = configs[origin]
            val siteUser = username?.trim().orEmpty()
            val sitePass = password.orEmpty()
            val effectivePass = sitePass.ifBlank { existing?.password.orEmpty() }
            val rate = displayRate?.takeIf { it > 0 } ?: existing?.displayRate ?: 1.0
            val siteLoginChanged = siteUser != existing?.username.orEmpty() || sitePass.isNotBlank()
            val needSiteLogin = siteUser.isNotBlank() && effectivePass.isNotBlank() &&
                (existing == null || siteLoginChanged || existing.accessToken.isBlank())
            if (needSiteLogin) {
                // 该站单独账号：清掉旧 token，交给 reload 用这组账号重新登录
                val newConfig = QuotaSiteConfig(origin, "", "", 0, siteUser, effectivePass, rate)
                configStore.save(newConfig)
                configs = configs + (origin to newConfig)
            } else {
                val token = accessToken.trim().ifBlank { existing?.accessToken.orEmpty() }
                val user = userId.trim().ifBlank { existing?.userId.orEmpty() }
                if (token.isBlank() || user.isBlank()) return@launch
                val keepUser = siteUser.ifBlank { existing?.username.orEmpty() }.ifBlank { null }
                val keepPass = effectivePass.ifBlank { null }
                val newConfig = QuotaSiteConfig(
                    origin = origin,
                    accessToken = token,
                    userId = user,
                    username = keepUser,
                    password = keepPass,
                    displayRate = rate,
                )
                configStore.save(newConfig)
                configs = configs + (origin to newConfig)
            }
            statusCache.remove(origin)
            walletCache.remove(origin)
            QuotaMemoryCache.clear()
            reload()
        }
    }

    fun removeConfig(origin: String) {
        viewModelScope.launch {
            configStore.remove(origin)
            statusCache.remove(origin)
            walletCache.remove(origin)
            reload()
        }
    }

    private fun reload() {
        job?.cancel()
        job = viewModelScope.launch {
            val settings = settingsStore.awaitLoaded()
            val storedConfigs = configStore.load()
            val credential = configStore.loadCredential()
            val workingConfigs = storedConfigs.toMutableMap()
            configs = storedConfigs

            val groups = settings.providers
                .filterIsInstance<ProviderSetting.ApiKey>()
                .filter { it.enabled && it.baseUrl.isNotBlank() }
                .mapNotNull { provider ->
                    originOf(provider.baseUrl)?.let { origin -> origin to provider.name }
                }
                .groupBy({ it.first }, { it.second })
                // 官方 API（Gemini、DeepSeek、火山、智谱等）不是 New API，
                // 不应混进中转站额度页；只过滤这些已知官方域名，
                // 初雪/芋头饭/一枝春这类自定义中转站仍然保留并显示错误原因。
                .filterKeys { !isKnownOfficialProviderHost(hostOf(it)) }

            val range = _ui.value.range
            val today = LocalDate.now()
            val startDate = range.startDate(today)
            val zone = ZoneId.systemDefault()
            val startSeconds = startDate
                ?.atStartOfDay(zone)
                ?.toEpochSecond()
                ?: 0L
            val endSeconds = System.currentTimeMillis() / 1000

            val items = coroutineScope {
                groups.map { (origin, names) ->
                    async {
                        val status = try {
                            statusCache[origin] ?: client.fetchStatus(origin).also {
                                statusCache[origin] = it
                            }
                        } catch (_: UnsupportedQuotaSiteException) {
                            return@async QuotaSiteItem(
                                origin = origin,
                                host = hostOf(origin),
                                providerNames = names.distinct(),
                                configured = false,
                                error = "不是 New API 站点，无法查询额度",
                            )
                        } catch (error: Exception) {
                            return@async QuotaSiteItem(
                                origin = origin,
                                host = hostOf(origin),
                                providerNames = names.distinct(),
                                configured = false,
                                error = "无法连接站点: " + (error.message ?: "timeout"),
                            )
                        }
                        var config = workingConfigs[origin]
                        val siteUser = config?.username?.takeIf { it.isNotBlank() }
                        val sitePass = config?.password?.takeIf { it.isNotBlank() }
                        if (config == null || config.accessToken.isBlank() || config.isExpired()) {
                            if (!status.passwordLoginEnabled) {
                                return@async QuotaSiteItem(
                                    origin = origin,
                                    host = hostOf(origin),
                                    providerNames = names.distinct(),
                                    configured = false,
                                    error = "站点未开启密码登录，请用系统访问令牌配置",
                                )
                            }
                            val loginUser = siteUser ?: credential?.username
                            val loginPass = sitePass ?: credential?.password
                            if (loginUser == null || loginPass == null) {
                                return@async QuotaSiteItem(
                                    origin = origin,
                                    host = hostOf(origin),
                                    providerNames = names.distinct(),
                                    configured = false,
                                    error = if (config != null) "登录已过期，请重新登录或用该站账号配置" else null,
                                )
                            }
                            try {
                                val login = client.login(origin, loginUser, loginPass)
                                config = QuotaSiteConfig(
                                    origin = origin,
                                    accessToken = login.accessToken,
                                    userId = login.userId,
                                    expiresAt = login.expiresAt,
                                    username = siteUser,
                                    password = sitePass,
                                    displayRate = config?.displayRate ?: 1.0,
                                )
                                workingConfigs[origin] = config
                                configStore.save(config)
                            } catch (error: Exception) {
                                return@async QuotaSiteItem(
                                    origin = origin,
                                    host = hostOf(origin),
                                    providerNames = names.distinct(),
                                    configured = true,
                                    error = "登录失败: " + (error.message ?: "未知错误"),
                                )
                            }
                        }

                        val activeConfig = config ?: return@async QuotaSiteItem(
                            origin = origin,
                            host = hostOf(origin),
                            providerNames = names.distinct(),
                            configured = false,
                        )

                        runCatching {
                            val wallet = walletCache[origin] ?: client.fetchWallet(activeConfig).also {
                                walletCache[origin] = it
                            }
                            val period = if (range == QuotaRange.ALL) {
                                QuotaPeriod(wallet.usedRaw, wallet.requestCount, 0)
                            } else {
                                client.fetchPeriod(activeConfig, startSeconds, endSeconds)
                            }
                            val rate = activeConfig.displayRate.takeIf { it > 0 } ?: 1.0
                            val balance = status.toDisplay(wallet.balanceRaw) * rate
                            val periodSpend = status.toDisplay(period.spendRaw) * rate
                            val dailySpend = period.daily.associate { it.date to status.toDisplay(it.spendRaw) * rate }
                            val dailyCalls = period.daily.associate { it.date to it.calls }
                            QuotaSiteItem(
                                origin = origin,
                                host = hostOf(origin),
                                providerNames = names.distinct(),
                                configured = true,
                                wallet = balance,
                                allSpend = status.toDisplay(wallet.usedRaw) * rate,
                                allCalls = wallet.requestCount,
                                periodSpend = periodSpend,
                                periodCalls = period.calls,
                                periodAverage = if (period.calls > 0) periodSpend / period.calls else null,
                                dailySpend = dailySpend,
                                dailyCalls = dailyCalls,
                                lowBalance = status.displayType != "TOKENS" && balance <= 0.1,
                            )
                        }.getOrElse { error ->
                            QuotaSiteItem(
                                origin = origin,
                                host = hostOf(origin),
                                providerNames = names.distinct(),
                                configured = true,
                                error = error.message ?: "查询失败",
                            )
                        }
                    }
                }.awaitAll().filterNotNull()
            }

            configs = workingConfigs
            val daily = if (range == QuotaRange.WEEK && startDate != null) {
                generateSequence(startDate) { it.plusDays(1) }
                    .takeWhile { !it.isAfter(today) }
                    .map { date ->
                        QuotaDailyItem(
                            date = date,
                            spend = items.sumOf { site -> site.dailySpend[date] ?: 0.0 },
                            calls = items.sumOf { site -> site.dailyCalls[date] ?: 0 },
                        )
                    }
                    .toList()
            } else {
                emptyList()
            }
            val state = _ui.value.copy(
                loading = false,
                sites = sort(items, _ui.value.metric),
                totalSpend = sumSpend(items),
                totalCalls = items.sumOf { it.periodCalls ?: 0 }.takeIf {
                    items.any { site -> site.periodCalls != null }
                },
                totalAverage = sumSpend(items)?.let { spend ->
                    val calls = items.sumOf { it.periodCalls ?: 0 }
                    if (calls > 0) spend / calls else null
                },
                totalWallet = items.mapNotNull { it.wallet }.sum().takeIf {
                    items.any { site -> site.wallet != null }
                },
                daily = daily,
                configuredCount = items.count { it.configured },
                loginUsername = credential?.username,
            )
            _ui.value = state
            QuotaMemoryCache.states[range] = state
            QuotaMemoryCache.updatedAt[range] = System.currentTimeMillis()
        }
    }

    private fun sort(items: List<QuotaSiteItem>, metric: QuotaMetric): List<QuotaSiteItem> {
        val byValue = when (metric) {
            QuotaMetric.SPEND -> compareByDescending<QuotaSiteItem> { it.periodSpend ?: -1.0 }
            QuotaMetric.CALLS -> compareByDescending<QuotaSiteItem> { it.periodCalls ?: -1 }
            QuotaMetric.AVERAGE -> compareByDescending<QuotaSiteItem> { it.periodAverage ?: -1.0 }
        }
        return items.sortedWith(compareBy<QuotaSiteItem> { !it.configured || it.error != null }.then(byValue))
    }

    private fun sortSites() {
        _ui.value = _ui.value.copy(sites = sort(_ui.value.sites, _ui.value.metric))
    }

    private fun sumSpend(items: List<QuotaSiteItem>): Double? {
        val values = items.mapNotNull { it.periodSpend }
        return values.sum().takeIf { values.isNotEmpty() }
    }

    private fun originOf(raw: String): String? {
        val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: return null
        val scheme = uri.scheme ?: return null
        val host = uri.host ?: return null
        val port = if (uri.port > 0) ":" + uri.port else ""
        return scheme + "://" + host + port
    }

    private fun hostOf(origin: String): String =
        runCatching { URI(origin).host ?: origin }.getOrDefault(origin)

    private fun isKnownOfficialProviderHost(host: String): Boolean =
        OFFICIAL_PROVIDER_HOSTS.any { official ->
            host == official || host.endsWith("." + official)
        }

    private fun QuotaSiteConfig.isExpired(): Boolean {
        if (expiresAt <= 0) return false
        val nowSeconds = System.currentTimeMillis() / 1000
        return expiresAt <= nowSeconds + 60
    }
}

/**
 * 额度页的短时缓存：离开页面再回来、切换 今天/7 天/本月/全部 时先显示上次结果，
 * 60 秒内不重复请求；手动刷新会清掉。
 */
private object QuotaMemoryCache {
    const val TTL_MS = 60_000L
    val states = mutableMapOf<QuotaRange, QuotaUiState>()
    val updatedAt = mutableMapOf<QuotaRange, Long>()

    fun isFresh(range: QuotaRange): Boolean {
        val at = updatedAt[range] ?: return false
        return System.currentTimeMillis() - at <= TTL_MS
    }

    fun clear() {
        states.clear()
        updatedAt.clear()
    }
}
