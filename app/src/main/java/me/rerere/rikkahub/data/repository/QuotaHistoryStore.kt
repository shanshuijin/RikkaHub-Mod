package me.rerere.rikkahub.data.repository

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate

/**
 * 中转站累计用量的每日快照，用来把 New API 的“累计已用”换算成今日/本周/本月消耗。
 *
 * New API 的 /v1/dashboard/billing/usage 只返回累计值，不按日期范围统计；
 * 这里按本地日期记下每天最后一次看到的累计值，差值就是当天消耗。
 * 存到 filesDir 的 JSON，不占 Room 版本，也不影响聊天数据库。
 */
class QuotaHistoryStore(
    context: Context,
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    private val file = File(context.filesDir, "quota_history.json")
    private val mutex = Mutex()

    suspend fun load(): Map<String, Map<String, Double>> = withContext(Dispatchers.IO) {
        mutex.withLock { read() }
    }

    suspend fun save(data: Map<String, Map<String, Double>>) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val cutoff = LocalDate.now().minusDays(KEEP_DAYS).toString()
            val pruned = data.mapValues { (_, days) ->
                days.filterKeys { day -> day >= cutoff }
            }.filterValues { it.isNotEmpty() }
            write(pruned)
        }
    }

    private fun read(): Map<String, Map<String, Double>> {
        if (!file.exists()) return emptyMap()
        return runCatching {
            json.decodeFromString<Map<String, Map<String, Double>>>(file.readText())
        }.getOrDefault(emptyMap())
    }

    private fun write(data: Map<String, Map<String, Double>>) {
        runCatching {
            val temp = File(file.parentFile, file.name + ".tmp")
            temp.writeText(json.encodeToString(data))
            if (!temp.renameTo(file)) {
                file.writeText(temp.readText())
                temp.delete()
            }
        }
    }

    private companion object {
        const val KEEP_DAYS = 180L
    }
}
