package com.asentence.todo.domain.time

import com.asentence.todo.data.local.TaskWithDetails
import com.asentence.todo.data.model.CustomQuickTimeMode
import com.asentence.todo.data.model.RepeatRule
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

enum class UrgencyTier {
    OVERDUE,
    CRITICAL,
    SOON,
    UPCOMING,
    UNSCHEDULED,
}

data class CountdownDisplay(
    val text: String,
    val tier: UrgencyTier,
    val formattedTargetTime: String?,
)

enum class TaskTimeBucket(
    val title: String,
    val shortBadge: String,
) {
    OVERDUE("已逾期", "逾期"),
    UNDER_1_DAY("不到 1 天", "≤ 24H"),
    WITHIN_3_DAYS("3 天内", "≤ 3D"),
    WITHIN_1_WEEK("一周内", "≤ 7D"),
    WITHIN_2_WEEKS("两周内", "≤ 14D"),
    WITHIN_1_MONTH("一月内", "≤ 30D"),
    OVER_1_MONTH("一月以上", "> 30D"),
    UNSCHEDULED("未定时间", "待定"),
}

data class TaskBucketSection(
    val bucket: TaskTimeBucket,
    val items: List<TaskWithDetails>,
)

object CountdownFormatter {

    private val sameYearFormatter = DateTimeFormatter.ofPattern("M月d日 HH:mm")
    private val crossYearFormatter = DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm")
    private val todayFormatter = DateTimeFormatter.ofPattern("今天 HH:mm")
    private val tomorrowFormatter = DateTimeFormatter.ofPattern("明天 HH:mm")

    fun sortActiveTasks(
        tasks: List<TaskWithDetails>,
        nowMillis: Long = System.currentTimeMillis(),
    ): List<TaskWithDetails> {
        return tasks.sortedWith(
            compareBy<TaskWithDetails>(
                { it.task.targetTimeMillis == null },
                { it.task.targetTimeMillis ?: Long.MAX_VALUE },
                { -it.task.updatedAtMillis },
            ),
        )
    }

    private const val DAY_MILLIS = 24L * 3_600_000L

    fun resolveTimeBucket(
        targetMillis: Long?,
        nowMillis: Long = System.currentTimeMillis(),
    ): TaskTimeBucket {
        if (targetMillis == null) return TaskTimeBucket.UNSCHEDULED
        val diff = targetMillis - nowMillis
        return when {
            diff < 0L -> TaskTimeBucket.OVERDUE
            diff <= DAY_MILLIS -> TaskTimeBucket.UNDER_1_DAY
            diff <= 3L * DAY_MILLIS -> TaskTimeBucket.WITHIN_3_DAYS
            diff <= 7L * DAY_MILLIS -> TaskTimeBucket.WITHIN_1_WEEK
            diff <= 14L * DAY_MILLIS -> TaskTimeBucket.WITHIN_2_WEEKS
            diff <= 30L * DAY_MILLIS -> TaskTimeBucket.WITHIN_1_MONTH
            else -> TaskTimeBucket.OVER_1_MONTH
        }
    }

    fun groupActiveTasksByBucket(
        tasks: List<TaskWithDetails>,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<TaskBucketSection> {
        if (tasks.isEmpty()) return emptyList()
        val sorted = sortActiveTasks(tasks, nowMillis)
        val buckets = linkedMapOf<TaskTimeBucket, MutableList<TaskWithDetails>>()

        for (item in sorted) {
            val bucket = resolveTimeBucket(item.task.targetTimeMillis, nowMillis)
            buckets.getOrPut(bucket) { mutableListOf() }.add(item)
        }

        return TaskTimeBucket.entries.mapNotNull { bucket ->
            val list = buckets[bucket]
            if (list.isNullOrEmpty()) null else TaskBucketSection(bucket, list)
        }
    }

    private val BUCKET_OFFSET_BOUNDARIES_MILLIS = longArrayOf(
        30L * DAY_MILLIS,
        14L * DAY_MILLIS,
        7L * DAY_MILLIS,
        3L * DAY_MILLIS,
        DAY_MILLIS,
        0L,
    )

    /**
     * Computes the earliest future timestamp (+50ms buffer so `resolveTimeBucket` strictly crosses
     * into the new tier, e.g. `WITHIN_3_DAYS` -> `UNDER_1_DAY` at 24h remaining) at which any
     * active scheduled task moves to a higher urgency bucket.
     */
    fun computeNextSurfaceTransitionMillis(
        tasks: List<TaskWithDetails>,
        nowMillis: Long = System.currentTimeMillis(),
    ): Long? {
        var earliest: Long? = null
        for (item in tasks) {
            val target = item.task.targetTimeMillis ?: continue
            for (offset in BUCKET_OFFSET_BOUNDARIES_MILLIS) {
                val boundary = target - offset + 50L
                if (boundary > nowMillis && (earliest == null || boundary < earliest)) {
                    earliest = boundary
                }
            }
        }
        return earliest
    }

    /**
     * Aligns main-screen UI updates to minute boundaries and exact bucket transition instants so
     * tasks moving from `3天内` into `不到1天` switch tier, animations, and countdowns instantaneously.
     */
    fun computeNextMainUiTickDelayMillis(
        tasks: List<TaskWithDetails>,
        nowMillis: Long = System.currentTimeMillis(),
    ): Long {
        val nextMinuteMillis = (nowMillis / 60_000L + 1L) * 60_000L + 50L
        val nextTransition = computeNextSurfaceTransitionMillis(tasks, nowMillis)
        val candidateMillis = if (nextTransition != null && nextTransition < nextMinuteMillis) {
            nextTransition
        } else {
            nextMinuteMillis
        }
        return (candidateMillis - nowMillis).coerceIn(250L, 30_000L)
    }

    /**
     * Compact state fingerprint capturing sorted tasks, buckets, compact countdown text, and theme
     * polarity so background minute ticks avoid redundant RemoteViews / Glance redraws unless changed.
     */
    fun buildSurfaceSyncSignature(
        tasks: List<TaskWithDetails>,
        nowMillis: Long,
        isDarkTheme: Boolean,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val sorted = sortActiveTasks(tasks, nowMillis)
        return buildString {
            append(if (isDarkTheme) 'D' else 'L')
            append('|')
            append(sorted.size)
            for (item in sorted.take(16)) {
                val task = item.task
                val bucket = resolveTimeBucket(task.targetTimeMillis, nowMillis)
                val cd = format(task.targetTimeMillis, task.deadlineAtMillis != null, nowMillis, zoneId)
                append('|')
                append(task.id)
                append(':')
                append(bucket.ordinal)
                append(':')
                append(formatCompactRemaining(cd))
            }
        }
    }

    fun format(
        targetMillis: Long?,
        isDeadline: Boolean,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): CountdownDisplay {
        if (targetMillis == null) {
            return CountdownDisplay(
                text = "未定时间",
                tier = UrgencyTier.UNSCHEDULED,
                formattedTargetTime = null,
            )
        }

        val diffMillis = targetMillis - nowMillis
        val absMinutes = abs(diffMillis) / 60_000L
        val formattedTime = formatDateTimeLabel(targetMillis, nowMillis, zoneId)

        if (diffMillis < 0) {
            val overdueLabel = when {
                absMinutes < 1 -> "刚刚逾期"
                absMinutes < 60 -> "已逾期 ${absMinutes} 分钟"
                absMinutes < 1440 -> {
                    val hours = absMinutes / 60
                    val mins = absMinutes % 60
                    if (mins == 0L) "已逾期 ${hours} 小时" else "已逾期 ${hours} 小时 ${mins} 分"
                }
                else -> {
                    val days = absMinutes / 1440
                    val hours = (absMinutes % 1440) / 60
                    if (hours == 0L) "已逾期 ${days} 天" else "已逾期 ${days} 天 ${hours} 小时"
                }
            }
            return CountdownDisplay(
                text = overdueLabel,
                tier = UrgencyTier.OVERDUE,
                formattedTargetTime = formattedTime,
            )
        }

        val prefix = if (isDeadline) "距截止还剩" else "还剩"
        val remainingText = when {
            absMinutes < 1 -> "不到 1 分钟"
            absMinutes < 60 -> "$prefix ${absMinutes} 分钟"
            absMinutes < 1440 -> {
                val hours = absMinutes / 60
                val mins = absMinutes % 60
                if (mins == 0L) "$prefix ${hours} 小时" else "$prefix ${hours} 小时 ${mins} 分"
            }
            else -> {
                val days = absMinutes / 1440
                val hours = (absMinutes % 1440) / 60
                if (hours == 0L) "$prefix ${days} 天" else "$prefix ${days} 天 ${hours} 小时"
            }
        }

        val tier = when {
            absMinutes <= 120 -> UrgencyTier.CRITICAL
            absMinutes <= 1440 -> UrgencyTier.SOON
            else -> UrgencyTier.UPCOMING
        }

        return CountdownDisplay(
            text = remainingText,
            tier = tier,
            formattedTargetTime = formattedTime,
        )
    }

    fun formatDateTimeLabel(
        targetMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val targetDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(targetMillis), zoneId)
        val nowDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zoneId)
        return when {
            targetDt.toLocalDate() == nowDt.toLocalDate() -> targetDt.format(todayFormatter)
            targetDt.toLocalDate() == nowDt.toLocalDate().plusDays(1) -> targetDt.format(tomorrowFormatter)
            targetDt.year == nowDt.year -> targetDt.format(sameYearFormatter)
            else -> targetDt.format(crossYearFormatter)
        }
    }

    fun computeNextCycleMillis(
        currentMillis: Long,
        rule: RepeatRule,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        anchorDayOfMonth: Int? = null,
    ): Long? {
        if (rule == RepeatRule.NONE) return null
        val start = LocalDateTime.ofInstant(Instant.ofEpochMilli(currentMillis), zoneId)
        val now = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zoneId)
        val targetAnchorDay = (anchorDayOfMonth ?: start.dayOfMonth).coerceIn(1, 31)
        var step = 0L
        var next: LocalDateTime
        do {
            step += 1L
            next = when (rule) {
                RepeatRule.DAILY -> start.plusDays(step)
                RepeatRule.WEEKLY -> start.plusWeeks(step)
                RepeatRule.MONTHLY -> {
                    val ym = YearMonth.from(start).plusMonths(step)
                    val clampedDay = targetAnchorDay.coerceAtMost(ym.lengthOfMonth())
                    LocalDateTime.of(ym.year, ym.month, clampedDay, start.hour, start.minute, start.second, start.nano)
                }
                RepeatRule.NONE -> return null
            }
        } while (!next.isAfter(now) && step < 10_000L)
        if (!next.isAfter(now)) {
            next = when (rule) {
                RepeatRule.DAILY -> LocalDateTime.of(now.toLocalDate().plusDays(1), start.toLocalTime())
                RepeatRule.WEEKLY -> LocalDateTime.of(now.toLocalDate().plusWeeks(1), start.toLocalTime())
                RepeatRule.MONTHLY -> {
                    val ym = YearMonth.from(now).plusMonths(1)
                    LocalDateTime.of(ym.year, ym.month, targetAnchorDay.coerceAtMost(ym.lengthOfMonth()), start.hour, start.minute, start.second, start.nano)
                }
                RepeatRule.NONE -> return null
            }
        }
        return next.atZone(zoneId).toInstant().toEpochMilli()
    }

    fun formatAdvanceOffsetLabel(offsetMinutes: Int): String {
        val mins = offsetMinutes.coerceAtLeast(1)
        if (mins % 1440 == 0) {
            return "提前${mins / 1440}天"
        }
        val days = mins / 1440
        val remAfterDays = mins % 1440
        val hours = remAfterDays / 60
        val remMins = remAfterDays % 60
        return buildString {
            append("提前")
            if (days > 0) append("${days}天")
            if (hours > 0) append("${hours}小时")
            if (remMins > 0) append("${remMins}分")
        }
    }

    fun formatTimeOfDay(minuteOfDay: Int): String {
        val clamped = minuteOfDay.coerceIn(0, 1439)
        return String.format(Locale.getDefault(), "%02d:%02d", clamped / 60, clamped % 60)
    }

    /**
     * Computes the next daily strong alarm timestamp strictly before [deadlineAtMillis].
     * Returns null when the next occurrence is at or after [deadlineAtMillis].
     */
    fun computeNextDailyStrongAlarmMillis(
        dailyMinuteOfDay: Int,
        deadlineAtMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long? {
        if (dailyMinuteOfDay !in 0..1439) return null
        val alarmTime = LocalTime.of(dailyMinuteOfDay / 60, dailyMinuteOfDay % 60)
        val nowDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zoneId)
        var candidate = LocalDateTime.of(nowDt.toLocalDate(), alarmTime)
        var candidateMillis = candidate.atZone(zoneId).toInstant().toEpochMilli()
        if (candidateMillis <= nowMillis) {
            candidate = candidate.plusDays(1)
            candidateMillis = candidate.atZone(zoneId).toInstant().toEpochMilli()
        }
        return if (candidateMillis < deadlineAtMillis) candidateMillis else null
    }

    fun filterUpcomingAdvanceOffsets(
        offsetsMinutes: List<Int>,
        deadlineAtMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
    ): List<Int> = offsetsMinutes
        .asSequence()
        .filter { it > 0 }
        .distinct()
        .sortedDescending()
        .filter { offsetMin ->
            deadlineAtMillis - TimeUnit.MINUTES.toMillis(offsetMin.toLong()) > nowMillis + 5_000L
        }
        .toList()

    fun resolveCustomQuickTimeMillis(
        mode: CustomQuickTimeMode?,
        value: Int?,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long? {
        if (mode == null || value == null) return null
        return when (mode) {
            CustomQuickTimeMode.HOURS -> nowMillis + TimeUnit.HOURS.toMillis(value.coerceIn(1, 24).toLong())
            CustomQuickTimeMode.CLOCK -> {
                val safeTotalMins = value.coerceIn(0, 23 * 60 + 59)
                val time = LocalTime.of(safeTotalMins / 60, safeTotalMins % 60)
                val nowDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zoneId)
                var targetDt = LocalDateTime.of(nowDt.toLocalDate(), time)
                if (!targetDt.isAfter(nowDt)) {
                    targetDt = targetDt.plusDays(1)
                }
                targetDt.atZone(zoneId).toInstant().toEpochMilli()
            }
        }
    }

    fun formatCompactRemaining(display: CountdownDisplay): String = when (display.text) {
        "未定时间" -> "待定"
        "不到 1 分钟" -> "<1分"
        "刚刚逾期" -> "刚逾期"
        else -> display.text
            .replace("距截止还剩 ", "剩")
            .replace("还剩 ", "剩")
            .replace("已逾期 ", "逾期")
            .replace(" 分钟", "分")
            .replace(" 小时 ", "时")
            .replace(" 小时", "小时")
            .replace(" 分", "分")
            .replace(" 天 ", "天")
            .replace(" 天", "天")
    }

    fun formatCompactClock(
        targetMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        prefixToday: Boolean = false,
    ): String {
        val targetDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(targetMillis), zoneId)
        val nowDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zoneId)
        val hhmm = "%02d:%02d".format(targetDt.hour, targetDt.minute)
        return when {
            targetDt.toLocalDate() == nowDt.toLocalDate() -> if (prefixToday) "今天$hhmm" else hhmm
            targetDt.toLocalDate() == nowDt.toLocalDate().plusDays(1) -> "明$hhmm"
            targetDt.year == nowDt.year -> "${targetDt.monthValue}/${targetDt.dayOfMonth} $hhmm"
            else -> "${targetDt.year}/${targetDt.monthValue}/${targetDt.dayOfMonth} $hhmm"
        }
    }

    fun formatChineseWeekday(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
        DayOfWeek.MONDAY -> "周一"
        DayOfWeek.TUESDAY -> "周二"
        DayOfWeek.WEDNESDAY -> "周三"
        DayOfWeek.THURSDAY -> "周四"
        DayOfWeek.FRIDAY -> "周五"
        DayOfWeek.SATURDAY -> "周六"
        DayOfWeek.SUNDAY -> "周日"
    }

    fun formatWidgetDeadlineClock(
        targetMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val targetDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(targetMillis), zoneId)
        val nowDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zoneId)
        val hhmm = "%02d:%02d".format(targetDt.hour, targetDt.minute)
        val weekday = formatChineseWeekday(targetDt.dayOfWeek)
        return when {
            targetDt.toLocalDate() == nowDt.toLocalDate() -> "今天 $weekday$hhmm"
            targetDt.toLocalDate() == nowDt.toLocalDate().plusDays(1) -> "明 $weekday$hhmm"
            targetDt.year == nowDt.year -> "${targetDt.monthValue}/${targetDt.dayOfMonth} $weekday$hhmm"
            else -> "${targetDt.year}/${targetDt.monthValue}/${targetDt.dayOfMonth} $weekday$hhmm"
        }
    }

    fun formatDeadlineLeadBadge(
        targetMillis: Long?,
        isDeadline: Boolean,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        compact: Boolean = false,
    ): String {
        if (targetMillis == null) return if (compact) "未定" else "未定截止"
        val clock = formatCompactClock(
            targetMillis = targetMillis,
            nowMillis = nowMillis,
            zoneId = zoneId,
            prefixToday = !compact,
        )
        return when {
            compact -> if (isDeadline) "截$clock" else clock
            isDeadline -> "截止 $clock"
            else -> "提醒 $clock"
        }
    }
}
