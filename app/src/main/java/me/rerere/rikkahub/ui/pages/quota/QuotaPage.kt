package me.rerere.rikkahub.ui.pages.quota

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.AlertCircle
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.Link01
import me.rerere.hugeicons.stroke.Refresh01
import me.rerere.hugeicons.stroke.Settings03
import me.rerere.hugeicons.stroke.UserCircle
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.repository.QuotaSiteConfig
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.utils.plus
import androidx.compose.ui.res.stringResource
import org.koin.androidx.compose.koinViewModel
import java.util.Locale

@Composable
fun QuotaPage(vm: QuotaVM = koinViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var editing by remember { mutableStateOf<QuotaSiteItem?>(null) }
    var loginDialog by remember { mutableStateOf(false) }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.quota_page_title)) },
                navigationIcon = { BackButton() },
                actions = {
                    IconButton(onClick = vm::refresh) {
                        Icon(
                            imageVector = HugeIcons.Refresh01,
                            contentDescription = stringResource(R.string.quota_page_refresh),
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = CustomColors.topBarColors,
            )
        },
        containerColor = CustomColors.topBarColors.containerColor,
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = padding + PaddingValues(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                QuotaRangeSelector(
                    range = ui.range,
                    onSelect = vm::selectRange,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
            item {
                QuotaLoginCard(
                    username = ui.loginUsername,
                    onLogin = { loginDialog = true },
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
            item {
                QuotaSummary(
                    ui = ui,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
            if (ui.range == QuotaRange.WEEK && ui.daily.isNotEmpty()) {
                item {
                    QuotaWeeklyUsage(
                        ui = ui,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
            item {
                QuotaRankingHeader(
                    range = ui.range,
                    metric = ui.metric,
                    onSelectMetric = vm::selectMetric,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
            if (ui.loading && ui.sites.isEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
            } else if (ui.sites.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.quota_page_empty),
                        modifier = Modifier.padding(24.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                itemsIndexed(ui.sites, key = { _, item -> item.origin }) { index, item ->
                    QuotaSiteCard(
                        rank = index + 1,
                        item = item,
                        onConfigure = { editing = item },
                        onOpenSite = { openQuotaSite(context, item.origin) },
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
            item {
                Text(
                    text = stringResource(R.string.quota_page_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
                )
            }
        }
    }

    if (loginDialog) {
        QuotaLoginDialog(
            onDismiss = { loginDialog = false },
            onSave = { username, password ->
                vm.loginAll(username, password)
                loginDialog = false
            },
        )
    }

    editing?.let { item ->
        SiteConfigDialog(
            item = item,
            existing = vm.configFor(item.origin),
            onDismiss = { editing = null },
            onSave = { token, userId, username, password, rate ->
                vm.saveConfig(item.origin, token, userId, username, password, rate)
                editing = null
            },
            onDelete = if (vm.configFor(item.origin) != null) {
                {
                    vm.removeConfig(item.origin)
                    editing = null
                }
            } else {
                null
            },
        )
    }
}

@Composable
private fun QuotaLoginCard(
    username: String?,
    onLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(modifier = modifier.fillMaxWidth(), colors = CustomColors.cardColorsOnSurfaceContainer) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(34.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = HugeIcons.UserCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Spacer(Modifier.size(10.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = stringResource(R.string.quota_login_title),
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    text = if (username != null) {
                        stringResource(R.string.quota_login_logged_in, username)
                    } else {
                        stringResource(R.string.quota_login_desc)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onLogin) {
                Text(
                    text = stringResource(
                        if (username != null) R.string.quota_login_relogin
                        else R.string.quota_login_button
                    ),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun QuotaLoginDialog(
    onDismiss: () -> Unit,
    onSave: (username: String, password: String) -> Unit,
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.quota_login_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.quota_login_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(R.string.quota_login_username)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.quota_login_password)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = username.isNotBlank() && password.isNotBlank(),
                onClick = { onSave(username, password) },
            ) {
                Text(stringResource(R.string.quota_login_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.quota_login_cancel))
            }
        },
    )
}

@Composable
private fun quotaRangeLabel(range: QuotaRange): String = stringResource(
    when (range) {
        QuotaRange.TODAY -> R.string.quota_range_today
        QuotaRange.WEEK -> R.string.quota_range_week
        QuotaRange.MONTH -> R.string.quota_range_month
        QuotaRange.ALL -> R.string.quota_range_all
    }
)

@Composable
private fun quotaMetricLabel(metric: QuotaMetric): String = stringResource(
    when (metric) {
        QuotaMetric.SPEND -> R.string.quota_metric_spend
        QuotaMetric.CALLS -> R.string.quota_metric_calls
        QuotaMetric.AVERAGE -> R.string.quota_metric_average
    }
)

@Composable
private fun QuotaRangeSelector(
    range: QuotaRange,
    onSelect: (QuotaRange) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        QuotaRange.entries.forEach { option ->
            val selected = option == range
            Surface(
                onClick = { onSelect(option) },
                shape = RoundedCornerShape(if (selected) 26.dp else 12.dp),
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = if (selected) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = quotaRangeLabel(option),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun QuotaRankingHeader(
    range: QuotaRange,
    metric: QuotaMetric,
    onSelectMetric: (QuotaMetric) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().height(58.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.quota_ranking_sites_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = " " + quotaRangeLabel(range),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        QuotaSortButton(
            label = stringResource(R.string.quota_metric_spend),
            selected = metric == QuotaMetric.SPEND,
            onClick = { onSelectMetric(QuotaMetric.SPEND) },
        )
        QuotaSortButton(
            label = stringResource(R.string.quota_metric_calls),
            selected = metric == QuotaMetric.CALLS,
            onClick = { onSelectMetric(QuotaMetric.CALLS) },
        )
        QuotaSortButton(
            label = stringResource(R.string.quota_metric_average),
            selected = metric == QuotaMetric.AVERAGE,
            onClick = { onSelectMetric(QuotaMetric.AVERAGE) },
        )
    }
}

@Composable
private fun QuotaSortButton(label: String, selected: Boolean, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
        if (selected) {
            Icon(
                imageVector = HugeIcons.ArrowDown01,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun QuotaWeeklyUsage(ui: QuotaUiState, modifier: Modifier = Modifier) {
    val today = remember { LocalDate.now() }
    var selectedDate by remember(ui.range) { mutableStateOf(today.minusDays(1)) }
    val days = ui.daily
    if (days.isEmpty()) return
    val selected = days.firstOrNull { it.date == selectedDate } ?: days.last()
    val maxValue = days.maxOfOrNull { metricValue(it, ui.metric) }?.coerceAtLeast(0.000001) ?: 0.000001
    val dateFormatter = remember { DateTimeFormatter.ofPattern("M/d") }

    @Composable
    fun dayLabel(day: QuotaDailyItem): String = when (day.date) {
        today -> stringResource(R.string.quota_week_today)
        today.minusDays(1) -> stringResource(R.string.quota_week_yesterday)
        else -> day.date.format(dateFormatter)
    }

    val siteRows = ui.sites.map { site ->
        Triple(site, site.dailySpend[selected.date] ?: 0.0, site.dailyCalls[selected.date] ?: 0)
    }.filter { it.second > 0.0 || it.third > 0 }
        .sortedWith(
            when (ui.metric) {
                QuotaMetric.SPEND -> compareByDescending { it.second }
                QuotaMetric.CALLS -> compareByDescending { it.third }
                QuotaMetric.AVERAGE -> compareByDescending {
                    if (it.third > 0) it.second / it.third else 0.0
                }
            }
        )

    Card(modifier = modifier.fillMaxWidth(), colors = CustomColors.cardColorsOnSurfaceContainer) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.quota_week_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = selected.date.format(dateFormatter),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().height(132.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                days.forEach { day ->
                    val fraction = (metricValue(day, ui.metric) / maxValue).coerceIn(0.0, 1.0).toFloat()
                    val isSelected = day.date == selected.date
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable { selectedDate = day.date },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.62f)
                                    .fillMaxHeight(if (fraction <= 0f) 0.02f else fraction)
                                    .background(
                                        color = if (isSelected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                                        shape = RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp),
                                    ),
                            )
                        }
                        Text(
                            text = dayLabel(day),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
            Text(
                text = stringResource(
                    R.string.quota_week_selected,
                    dayLabel(selected),
                    formatMoney(selected.spend),
                    formatCalls(selected.calls),
                ),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = stringResource(R.string.quota_week_by_site),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (siteRows.isEmpty()) {
                Text(
                    text = stringResource(R.string.quota_week_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                siteRows.take(6).forEach { (site, spend, calls) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = site.providerNames.joinToString(" · ").ifBlank { site.host },
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = stringResource(
                                R.string.quota_week_site_row,
                                formatMoney(spend),
                                formatCalls(calls),
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

private fun metricValue(day: QuotaDailyItem, metric: QuotaMetric): Double = when (metric) {
    QuotaMetric.SPEND -> day.spend
    QuotaMetric.CALLS -> day.calls.toDouble()
    QuotaMetric.AVERAGE -> day.average ?: 0.0
}

@Composable
private fun QuotaSummary(ui: QuotaUiState, modifier: Modifier = Modifier) {
    Card(modifier = modifier.fillMaxWidth(), colors = CustomColors.cardColorsOnSurfaceContainer) {
        Column(
            modifier = Modifier.padding(horizontal = 17.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(
                        when (ui.range) {
                            QuotaRange.TODAY -> R.string.quota_summary_today
                            QuotaRange.WEEK -> R.string.quota_summary_week
                            QuotaRange.MONTH -> R.string.quota_summary_month
                            QuotaRange.ALL -> R.string.quota_summary_all
                        }
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(R.string.quota_summary_currency),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SummaryCell(
                    label = stringResource(R.string.quota_summary_wallet),
                    value = formatMoney(ui.totalWallet),
                    highlighted = true,
                    modifier = Modifier.weight(1f),
                )
                SummaryCell(
                    label = stringResource(R.string.quota_summary_spend),
                    value = formatMoney(ui.totalSpend),
                    modifier = Modifier.weight(1f),
                )
                SummaryCell(
                    label = stringResource(R.string.quota_summary_calls),
                    value = formatCalls(ui.totalCalls),
                    modifier = Modifier.weight(1f),
                )
                SummaryCell(
                    label = stringResource(R.string.quota_summary_average),
                    value = formatAverage(ui.totalAverage),
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                text = stringResource(
                    R.string.quota_summary_sites,
                    ui.configuredCount,
                    ui.sites.size,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SummaryCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = if (highlighted) MaterialTheme.colorScheme.primary else Color.Unspecified,
            maxLines = 1,
        )
    }
}

@Composable
private fun QuotaSiteCard(
    rank: Int,
    item: QuotaSiteItem,
    onConfigure: () -> Unit,
    onOpenSite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(modifier = modifier.fillMaxWidth(), colors = CustomColors.cardColorsOnSurfaceContainer) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 15.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    text = rank.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 7.dp),
                )
                Spacer(Modifier.size(9.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onOpenSite),
                ) {
                    Text(
                        text = item.providerNames.joinToString(" · ").ifBlank { item.host },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 1.dp),
                    ) {
                        Text(
                            text = item.host,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Icon(
                            imageVector = HugeIcons.Link01,
                            contentDescription = null,
                            modifier = Modifier.padding(start = 4.dp).size(11.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = onConfigure, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = HugeIcons.Settings03,
                        contentDescription = stringResource(R.string.quota_configure),
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (!item.configured) {
                Text(
                    text = item.error ?: stringResource(R.string.quota_unconfigured),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (item.error != null) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (item.error != null) {
                Text(
                    text = item.error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    SiteMetric(
                        label = stringResource(R.string.quota_site_balance_label),
                        value = formatMoney(item.wallet),
                        valueStyle = MaterialTheme.typography.headlineSmall,
                        color = if (item.lowBalance) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.primary,
                        low = item.lowBalance,
                        modifier = Modifier.weight(1f),
                    )
                    SiteMetric(
                        label = stringResource(R.string.quota_site_spend_label),
                        value = formatMoney(item.periodSpend),
                        valueStyle = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    SiteMetric(
                        label = stringResource(R.string.quota_site_calls_label),
                        value = formatCalls(item.periodCalls),
                        valueStyle = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    SiteMetric(
                        label = stringResource(R.string.quota_site_avg_label),
                        value = formatAverage(item.periodAverage),
                        valueStyle = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    text = stringResource(
                        R.string.quota_site_cumulative,
                        formatMoney(item.allSpend),
                        formatCalls(item.allCalls),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun SiteMetric(
    label: String,
    value: String,
    valueStyle: androidx.compose.ui.text.TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    low: Boolean = false,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            if (low) {
                Icon(
                    imageVector = HugeIcons.AlertCircle,
                    contentDescription = null,
                    modifier = Modifier.padding(start = 2.dp).size(10.dp),
                    tint = MaterialTheme.colorScheme.error,
                )
                Text(
                    text = stringResource(R.string.quota_site_low),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        Text(
            text = value,
            style = valueStyle,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SiteConfigDialog(
    item: QuotaSiteItem,
    existing: QuotaSiteConfig?,
    onDismiss: () -> Unit,
    onSave: (token: String, userId: String, username: String, password: String, rate: Double?) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var token by remember(item.origin) { mutableStateOf("") }
    var userId by remember(item.origin) { mutableStateOf(existing?.userId.orEmpty()) }
    var siteUsername by remember(item.origin) { mutableStateOf(existing?.username.orEmpty()) }
    var sitePassword by remember(item.origin) { mutableStateOf("") }
    var rateText by remember(item.origin) {
        mutableStateOf(((existing?.displayRate ?: 1.0).takeIf { it != 1.0 })?.toString().orEmpty())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.quota_config_title, item.host)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.quota_config_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = siteUsername,
                    onValueChange = { siteUsername = it },
                    label = { Text(stringResource(R.string.quota_config_site_username)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = sitePassword,
                    onValueChange = { sitePassword = it },
                    label = { Text(stringResource(R.string.quota_config_site_password)) },
                    placeholder = {
                        Text(stringResource(R.string.quota_config_token_keep))
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = userId,
                    onValueChange = { userId = it },
                    label = { Text(stringResource(R.string.quota_config_user_id)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = rateText,
                    onValueChange = { rateText = it },
                    label = { Text(stringResource(R.string.quota_config_rate)) },
                    placeholder = { Text("1.0") },
                    supportingText = { Text(stringResource(R.string.quota_config_rate_hint)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text(stringResource(R.string.quota_config_token)) },
                    placeholder = {
                        Text(
                            stringResource(
                                if (existing != null) R.string.quota_config_token_keep
                                else R.string.quota_config_token_hint
                            )
                        )
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            val hasSavedSitePassword = !existing?.password.isNullOrBlank()
            val siteLoginReady = siteUsername.isNotBlank() &&
                (sitePassword.isNotBlank() || hasSavedSitePassword)
            val tokenLoginReady = userId.isNotBlank() && (token.isNotBlank() || existing != null)
            TextButton(
                enabled = siteLoginReady || tokenLoginReady,
                onClick = {
                    onSave(
                        token,
                        userId,
                        siteUsername,
                        sitePassword,
                        rateText.trim().toDoubleOrNull()?.takeIf { it > 0 },
                    )
                },
            ) {
                Text(stringResource(R.string.quota_config_save))
            }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text(stringResource(R.string.quota_config_delete))
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.quota_config_cancel))
                }
            }
        },
    )
}

private fun openQuotaSite(context: Context, origin: String) {
    val url = origin.trim().trimEnd('/') + "/"
    if (!url.startsWith("http://") && !url.startsWith("https://")) return
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    if (context !is Activity) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }.onFailure {
        Toast.makeText(
            context,
            context.getString(R.string.quota_site_open_failed),
            Toast.LENGTH_SHORT,
        ).show()
    }
}

private fun formatMoney(value: Double?): String =
    value?.let { String.format(Locale.getDefault(), "%.2f", it) } ?: "—"

private fun formatCalls(value: Int?): String =
    value?.toString() ?: "—"

private fun formatAverage(value: Double?): String =
    value?.let { String.format(Locale.US, "%.3f", it) } ?: "—"
