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

enum class QuotaMetric { SPEND, CALLS }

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
    val lowBalance: Boolean = false,
    val error: String? = null,
)

data class QuotaUiState(
    val loading: Boolean = true,
    val range: QuotaRange = QuotaRange.TODAY,
    val metric: QuotaMetric = QuotaMetric.SPEND,
    val sites: List<QuotaSiteItem> = emptyList(),
    val totalSpend: Double? = null,
    val totalCalls: Int? = null,
    val totalWallet: Double? = null,
    val configuredCount: Int = 0,
    val loginUsername: String? = null,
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
        reload()
    }

    fun selectRange(range: QuotaRange) {
        if (range == _ui.value.range) return
        _ui.value = _ui.value.copy(
            range = range,
            loading = true,
            sites = emptyList(),
            totalSpend = null,
            totalCalls = null,
            totalWallet = null,
        )
        reload()
    }

    fun selectMetric(metric: QuotaMetric) {
        if (metric == _ui.value.metric) return
        _ui.value = _ui.value.copy(metric = metric)
        sortSites()
    }

    fun refresh() {
        statusCache.clear()
        walletCache.clear()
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
            configs.filterValues { it.expiresAt > 0 }.keys.toList().forEach { origin ->
                configStore.remove(origin)
            }
            statusCache.clear()
            walletCache.clear()
            reload()
        }
    }

    fun saveConfig(origin: String, accessToken: String, userId: String) {
        viewModelScope.launch {
            val existing = configs[origin]
            val token = accessToken.trim().ifBlank { existing?.accessToken.orEmpty() }
            val user = userId.trim().ifBlank { existing?.userId.orEmpty() }
            if (token.isBlank() || user.isBlank()) return@launch
            configStore.save(QuotaSiteConfig(origin, token, user))
            statusCache.remove(origin)
            walletCache.remove(origin)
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
                        var config = workingConfigs[origin]
                        if (config == null || config.isExpired()) {
                            if (credential == null) {
                                return@async QuotaSiteItem(
                                    origin = origin,
                                    host = hostOf(origin),
                                    providerNames = names.distinct(),
                                    configured = false,
                                    error = if (config != null) "登录已过期，请重新登录" else null,
                                )
                            }
                            try {
                                val login = client.login(origin, credential.username, credential.password)
                                config = QuotaSiteConfig(
                                    origin = origin,
                                    accessToken = login.accessToken,
                                    userId = login.userId,
                                    expiresAt = login.expiresAt,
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
                            val status = statusCache[origin] ?: client.fetchStatus(origin).also {
                                statusCache[origin] = it
                            }
                            val wallet = walletCache[origin] ?: client.fetchWallet(activeConfig).also {
                                walletCache[origin] = it
                            }
                            val period = if (range == QuotaRange.ALL) {
                                QuotaPeriod(wallet.usedRaw, wallet.requestCount, 0)
                            } else {
                                client.fetchPeriod(activeConfig, startSeconds, endSeconds)
                            }
                            val balance = status.toDisplay(wallet.balanceRaw)
                            QuotaSiteItem(
                                origin = origin,
                                host = hostOf(origin),
                                providerNames = names.distinct(),
                                configured = true,
                                wallet = balance,
                                allSpend = status.toDisplay(wallet.usedRaw),
                                allCalls = wallet.requestCount,
                                periodSpend = status.toDisplay(period.spendRaw),
                                periodCalls = period.calls,
                                lowBalance = status.displayType != "TOKENS" && balance < 0.1,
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
                }.awaitAll()
            }

            configs = workingConfigs
            _ui.value = _ui.value.copy(
                loading = false,
                sites = sort(items, _ui.value.metric),
                totalSpend = sumSpend(items),
                totalCalls = items.sumOf { it.periodCalls ?: 0 }.takeIf {
                    items.any { site -> site.periodCalls != null }
                },
                totalWallet = items.mapNotNull { it.wallet }.sum().takeIf {
                    items.any { site -> site.wallet != null }
                },
                configuredCount = items.count { it.configured },
                loginUsername = credential?.username,
            )
        }
    }

    private fun sort(items: List<QuotaSiteItem>, metric: QuotaMetric): List<QuotaSiteItem> {
        val byValue = when (metric) {
            QuotaMetric.SPEND -> compareByDescending<QuotaSiteItem> { it.periodSpend ?: -1.0 }
            QuotaMetric.CALLS -> compareByDescending<QuotaSiteItem> { it.periodCalls ?: -1 }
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

    private fun QuotaSiteConfig.isExpired(): Boolean {
        if (expiresAt <= 0) return false
        val nowSeconds = System.currentTimeMillis() / 1000
        return expiresAt <= nowSeconds + 60
    }
}
