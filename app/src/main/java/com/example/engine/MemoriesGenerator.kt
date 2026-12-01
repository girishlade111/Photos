package com.example.engine

import com.example.data.local.LuminaDatabase
import com.example.data.local.MemoryCollectionEntity
import com.example.data.local.MemoryMediaCrossRef
import com.example.data.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object MemoriesGenerator {

    suspend fun refreshAutomaticMemories(
        database: LuminaDatabase,
        media: List<MediaItem>,
        excludedBuckets: Set<String>,
        excludedPersonMediaIds: Set<Long>,
        enabled: Boolean
    ) = withContext(Dispatchers.Default) {
        if (!enabled) return@withContext
        val dao = database.galleryDao()

        val eligible = media.filter { item ->
            !item.isTrashed && !item.isHidden && !item.isArchived &&
                !item.isScreenshot && item.bucketId !in excludedBuckets &&
                item.id !in excludedPersonMediaIds
        }.sortedByDescending { it.effectiveDateMillis }

        if (eligible.isEmpty()) return@withContext

        val now = Calendar.getInstance()
        val nowMillis = now.timeInMillis
        val dayMs = 86_400_000L

        val candidates = mutableListOf<Triple<MemoryCollectionEntity, List<MediaItem>, String>>()

        fun addMemory(id: String, title: String, subtitle: String, kind: String, items: List<MediaItem>) {
            if (items.isEmpty()) return
            val picked = items.take(24)
            val start = picked.minOf { it.effectiveDateMillis }
            val end = picked.maxOf { it.effectiveDateMillis }
            val cover = picked.firstOrNull { !it.isVideo }?.id ?: picked.first().id
            candidates.add(
                Triple(
                    MemoryCollectionEntity(
                        id = id,
                        title = title,
                        subtitle = subtitle,
                        memoryKind = kind,
                        startMillis = start,
                        endMillis = end,
                        coverMediaId = cover,
                        isCustom = false
                    ),
                    picked,
                    id
                )
            )
        }

        // Time-based memories
        val startOfToday = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val todayItems = eligible.filter { it.effectiveDateMillis >= startOfToday }
        addMemory("mem_today", "Today's Moments", "Captured today", "TIME", todayItems)

        val yesterdayItems = eligible.filter { it.effectiveDateMillis in (startOfToday - dayMs) until startOfToday }
        addMemory("mem_yesterday", "Yesterday", "Looking back at yesterday", "TIME", yesterdayItems)

        val thisWeekItems = eligible.filter { it.effectiveDateMillis >= nowMillis - 7 * dayMs }
        addMemory("mem_this_week", "This Week's Highlights", "Past 7 days", "TIME", thisWeekItems)

        val lastWeekItems = eligible.filter { it.effectiveDateMillis in (nowMillis - 14 * dayMs) until (nowMillis - 7 * dayMs) }
        addMemory("mem_last_week", "Last Week", "7–14 days ago", "TIME", lastWeekItems)

        val weekendItems = eligible.filter { item ->
            val c = Calendar.getInstance().apply { timeInMillis = item.effectiveDateMillis }
            val dow = c.get(Calendar.DAY_OF_WEEK)
            (dow == Calendar.SATURDAY || dow == Calendar.SUNDAY) && item.effectiveDateMillis >= nowMillis - 14 * dayMs
        }
        addMemory("mem_weekend", "Weekend Memories", "Recent weekend highlights", "TIME", weekendItems)

        val thisMonthItems = eligible.filter { item ->
            val c = Calendar.getInstance().apply { timeInMillis = item.effectiveDateMillis }
            c.get(Calendar.YEAR) == now.get(Calendar.YEAR) && c.get(Calendar.MONTH) == now.get(Calendar.MONTH)
        }
        val monthName = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(nowMillis))
        addMemory("mem_this_month", "$monthName Highlights", "Monthly collection", "TIME", thisMonthItems)

        val lastMonthCal = Calendar.getInstance().apply { add(Calendar.MONTH, -1) }
        val lastMonthItems = eligible.filter { item ->
            val c = Calendar.getInstance().apply { timeInMillis = item.effectiveDateMillis }
            c.get(Calendar.YEAR) == lastMonthCal.get(Calendar.YEAR) && c.get(Calendar.MONTH) == lastMonthCal.get(Calendar.MONTH)
        }
        val lastMonthName = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(lastMonthCal.time)
        addMemory("mem_last_month", lastMonthName, "Last month's highlights", "TIME", lastMonthItems)

        // On This Day (1, 2, 3+ years ago)
        for (yearsBack in 1..3) {
            val targetYear = now.get(Calendar.YEAR) - yearsBack
            val onThisDay = eligible.filter { item ->
                val c = Calendar.getInstance().apply { timeInMillis = item.effectiveDateMillis }
                c.get(Calendar.YEAR) == targetYear &&
                    c.get(Calendar.MONTH) == now.get(Calendar.MONTH) &&
                    abs(c.get(Calendar.DAY_OF_MONTH) - now.get(Calendar.DAY_OF_MONTH)) <= 2
            }
            addMemory(
                "mem_otd_$yearsBack",
                if (yearsBack == 1) "1 Year Ago Today" else "$yearsBack Years Ago Today",
                "On This Day in $targetYear",
                "ON_THIS_DAY",
                onThisDay
            )
        }

        // Year in Review
        val thisYear = now.get(Calendar.YEAR)
        val thisYearItems = eligible.filter {
            Calendar.getInstance().apply { timeInMillis = it.effectiveDateMillis }.get(Calendar.YEAR) == thisYear
        }
        addMemory("mem_year_$thisYear", "$thisYear in Review", "Annual highlights", "ANNUAL", thisYearItems)

        // Collection-based memories
        val favItems = eligible.filter { it.isFavorite }
        addMemory("mem_favorites", "Favorite Moments", "Your starred photos & videos", "COLLECTION", favItems)

        val camItems = eligible.filter { it.isCameraPhoto }
        addMemory("mem_camera", "Camera Highlights", "Best shots from your lens", "COLLECTION", camItems)

        if (candidates.isEmpty()) {
            addMemory("mem_recent_all", "Recent Highlights", "Your latest gallery captures", "COLLECTION", eligible)
        }

        // Persist without deleting user-hidden flags or custom memories
        candidates.forEach { (entity, items, memId) ->
            dao.upsertMemory(entity)
            dao.clearMemoryMedia(memId)
            items.forEachIndexed { idx, mediaItem ->
                dao.insertMemoryMediaRef(MemoryMediaCrossRef(memoryId = memId, mediaId = mediaItem.id, sortOrder = idx))
            }
        }
    }

    private fun abs(v: Int): Int = if (v < 0) -v else v
}
