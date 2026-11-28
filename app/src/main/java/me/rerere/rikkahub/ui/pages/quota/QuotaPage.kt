package me.rerere.rikkahub.ui.pages.quota

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Refresh01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.repository.QuotaSiteConfig
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.ConnectedChoiceButtons
import me.rerere.rikkahub.ui.components.ui.ConnectedChoiceLabel
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.utils.plus
import androidx.compose.ui.res.stringResource
import org.koin.androidx.compose.koinViewModel
import java.util.Locale

@Composable
fun QuotaPage(vm: QuotaVM = koinViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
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
                QuotaMetricSelector(
                    metric = ui.metric,
                    onSelect = vm::selectMetric,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
            item {
                Text(
                    text = stringResource(
                        R.string.quota_ranking_header,
                        quotaRangeLabel(ui.range),
                        quotaMetricLabel(ui.metric),
                    ),
                    style = MaterialTheme.typography.titleSmall,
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
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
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
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.quota_login_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = if (username != null) {
                        stringResource(R.string.quota_login_logged_in, username)
                    } else {
                        stringResource(R.string.quota_login_desc)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onLogin) {
                Text(
                    stringResource(
                        if (username != null) R.string.quota_login_relogin
                        else R.string.quota_login_button
                    )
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
    }
)

@Composable
private fun QuotaRangeSelector(
    range: QuotaRange,
    onSelect: (QuotaRange) -> Unit,
    modifier: Modifier = Modifier,
) {
    ConnectedChoiceButtons(
        options = QuotaRange.entries,
        selected = range,
        onSelect = onSelect,
        modifier = modifier,
    ) { option, selected ->
        ConnectedChoiceLabel(
            text = stringResource(
                when (option) {
                    QuotaRange.TODAY -> R.string.quota_range_today
                    QuotaRange.WEEK -> R.string.quota_range_week
                    QuotaRange.MONTH -> R.string.quota_range_month
                    QuotaRange.ALL -> R.string.quota_range_all
                }
            ),
            selected = selected,
        )
    }
}

@Composable
private fun QuotaMetricSelector(
    metric: QuotaMetric,
    onSelect: (QuotaMetric) -> Unit,
    modifier: Modifier = Modifier,
) {
    ConnectedChoiceButtons(
        options = QuotaMetric.entries,
        selected = metric,
        onSelect = onSelect,
        modifier = modifier,
    ) { option, selected ->
        ConnectedChoiceLabel(
            text = stringResource(
                when (option) {
                    QuotaMetric.SPEND -> R.string.quota_metric_spend
                    QuotaMetric.CALLS -> R.string.quota_metric_calls
                }
            ),
            selected = selected,
        )
    }
}

@Composable
private fun QuotaSummary(ui: QuotaUiState, modifier: Modifier = Modifier) {
    Card(modifier = modifier.fillMaxWidth(), colors = CustomColors.cardColorsOnSurfaceContainer) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
                    label = stringResource(R.string.quota_summary_wallet),
                    value = formatMoney(ui.totalWallet),
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                text = stringResource(
                    R.string.quota_summary_sites,
                    ui.configuredCount,
                    ui.sites.size,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SummaryCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(text = value, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun QuotaSiteCard(
    rank: Int,
    item: QuotaSiteItem,
    onConfigure: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(modifier = modifier.fillMaxWidth(), colors = CustomColors.cardColorsOnSurfaceContainer) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "#" + rank,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.providerNames.joinToString(" · ").ifBlank { item.host },
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = item.host,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (item.lowBalance) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Text(
                            text = stringResource(R.string.quota_low_balance),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
                TextButton(onClick = onConfigure) {
                    Text(stringResource(R.string.quota_configure))
                }
            }

            if (!item.configured) {
                Text(
                    text = stringResource(R.string.quota_unconfigured),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    MetricBlock(
                        label = stringResource(R.string.quota_site_balance_label),
                        value = formatMoney(item.wallet),
                        modifier = Modifier.weight(1f),
                    )
                    MetricBlock(
                        label = stringResource(R.string.quota_site_spend_label),
                        value = formatMoney(item.periodSpend),
                        modifier = Modifier.weight(1f),
                    )
                    MetricBlock(
                        label = stringResource(R.string.quota_site_calls_label),
                        value = formatCalls(item.periodCalls),
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    text = stringResource(
                        R.string.quota_site_all,
                        formatMoney(item.allSpend),
                        formatCalls(item.allCalls),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun MetricBlock(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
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
            val canSave = (siteUsername.isNotBlank() && sitePassword.isNotBlank()) ||
                (userId.isNotBlank() && (token.isNotBlank() || existing != null))
            TextButton(
                enabled = canSave,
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

private fun formatMoney(value: Double?): String =
    value?.let { String.format(Locale.getDefault(), "%.2f", it) } ?: "—"

private fun formatCalls(value: Int?): String =
    value?.toString() ?: "—"
