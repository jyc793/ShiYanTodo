package com.asentence.todo.domain.parser

import com.asentence.todo.data.local.CategoryEntity
import com.asentence.todo.data.model.ExtractedLink
import com.asentence.todo.data.model.RepeatRule
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

data class ParsedTimeCandidate(
    val triggerAtMillis: Long,
    val isDeadline: Boolean,
    val matchedPhrase: String,
    val suggestedTitle: String,
    val contextSnippet: String,
    val repeatRule: RepeatRule = RepeatRule.NONE,
    val wasAutoCorrected: Boolean = false,
    val correctionNote: String? = null,
)

data class ParsedTaskDraft(
    val suggestedTitle: String,
    val rawContent: String,
    val detectedTriggerAtMillis: Long?,
    val isDeadline: Boolean,
    val matchedTimePhrase: String?,
    val suggestedCategoryId: Long?,
    val suggestStrongAlarm: Boolean,
    val extractedLinks: List<ExtractedLink>,
    val repeatRule: RepeatRule = RepeatRule.NONE,
    val candidateTimes: List<ParsedTimeCandidate> = emptyList(),
    val wasAutoCorrected: Boolean = false,
    val correctionNote: String? = null,
)

/**
 * Fully offline natural-language task/deadline extractor with broad Chinese/numeric
 * format support and non-destructive typo auto-correction.
 */
class LocalMessageParser(
    private val clock: Clock = Clock.systemDefaultZone(),
) {
    fun parse(
        rawText: String,
        categories: List<CategoryEntity>,
        strongAlarmKeywords: List<String>,
    ): ParsedTaskDraft {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) {
            return ParsedTaskDraft(
                suggestedTitle = "",
                rawContent = "",
                detectedTriggerAtMillis = null,
                isDeadline = false,
                matchedTimePhrase = null,
                suggestedCategoryId = categories.firstOrNull()?.id,
                suggestStrongAlarm = false,
                extractedLinks = emptyList(),
                repeatRule = RepeatRule.NONE,
                candidateTimes = emptyList(),
            )
        }

        val links = extractLinks(trimmed)
        val norm = normalizeForTimeParsing(trimmed)
        val timeText = norm.normalized
        val isDeadlineGlobal = DEADLINE_CUE_REGEX.containsMatchIn(timeText)
        val now = LocalDateTime.now(clock)
        val globalRepeatRule = extractRepeatRule(timeText)
        val candidateTimes = extractTimeCandidates(timeText, now, globalRepeatRule, norm)
        val suggestedCategoryId = matchCategoryId(trimmed, categories)
        val suggestStrongAlarm = strongAlarmKeywords.any { kw ->
            kw.isNotBlank() && (trimmed.contains(kw, ignoreCase = true) || timeText.contains(kw, ignoreCase = true))
        }
        val title = extractHeadline(trimmed)

        return if (candidateTimes.size > 1) {
            val primary = candidateTimes.first()
            ParsedTaskDraft(
                suggestedTitle = title,
                rawContent = trimmed,
                detectedTriggerAtMillis = primary.triggerAtMillis,
                isDeadline = primary.isDeadline,
                matchedTimePhrase = primary.matchedPhrase,
                suggestedCategoryId = suggestedCategoryId,
                suggestStrongAlarm = suggestStrongAlarm,
                extractedLinks = links,
                repeatRule = primary.repeatRule,
                candidateTimes = candidateTimes,
                wasAutoCorrected = primary.wasAutoCorrected,
                correctionNote = primary.correctionNote,
            )
        } else {
            val singleCandidate = candidateTimes.singleOrNull()
            val timeMatch = if (singleCandidate == null) {
                extractDateTime(timeText, now, isDeadlineGlobal, globalRepeatRule, norm)
            } else {
                null
            }
            val triggerMillis = singleCandidate?.triggerAtMillis
                ?: timeMatch?.dateTime?.atZone(clock.zone)?.toInstant()?.toEpochMilli()
            val resolvedDeadline = singleCandidate?.isDeadline
                ?: (timeMatch != null && (isDeadlineGlobal || timeMatch.impliesDeadline))
            val resolvedPhrase = singleCandidate?.matchedPhrase ?: timeMatch?.matchedPhrase
            val wasCorrected = singleCandidate?.wasAutoCorrected ?: timeMatch?.wasAutoCorrected ?: false
            val corrNote = singleCandidate?.correctionNote ?: timeMatch?.correctionNote

            ParsedTaskDraft(
                suggestedTitle = title,
                rawContent = trimmed,
                detectedTriggerAtMillis = triggerMillis,
                isDeadline = resolvedDeadline,
                matchedTimePhrase = resolvedPhrase,
                suggestedCategoryId = suggestedCategoryId,
                suggestStrongAlarm = suggestStrongAlarm,
                extractedLinks = links,
                repeatRule = singleCandidate?.repeatRule ?: globalRepeatRule,
                candidateTimes = candidateTimes,
                wasAutoCorrected = wasCorrected,
                correctionNote = corrNote,
            )
        }
    }

    private data class NormalizationResult(
        val normalized: String,
        val appliedCorrections: List<String>,
    )

    /**
     * Normalizes typos, full-width digits/colons, and clock separator typos strictly for time extraction,
     * keeping URL spans untouched so URL segments are never mistaken for dates/times.
     */
    private fun normalizeForTimeParsing(text: String): NormalizationResult {
        val urlPlaceholders = mutableListOf<String>()
        val protected = URL_REGEX.replace(text) { m ->
            val idx = urlPlaceholders.size
            urlPlaceholders += m.value
            "__AS_URL_${idx}__"
        }

        val corrections = linkedSetOf<String>()
        var current = toHalfWidthDigitsAndColons(protected)

        for ((typoRegex, replacement, label) in TYPO_REPLACEMENTS) {
            if (typoRegex.containsMatchIn(current)) {
                current = typoRegex.replace(current, replacement)
                corrections += label
            }
        }

        if (CONTEXTUAL_DIAN_TYPO_REGEX.containsMatchIn(current)) {
            current = CONTEXTUAL_DIAN_TYPO_REGEX.replace(current) { m -> "${m.groupValues[1]}点" }
            corrections += "典→点"
        }
        if (CONTEXTUAL_BAN_TYPO_REGEX.containsMatchIn(current)) {
            current = CONTEXTUAL_BAN_TYPO_REGEX.replace(current) { m -> "${m.groupValues[1]}半" }
            corrections += "拌→半"
        }
        if (CONTEXTUAL_KE_TYPO_REGEX.containsMatchIn(current)) {
            current = CONTEXTUAL_KE_TYPO_REGEX.replace(current) { m -> "${m.groupValues[1]}刻" }
            corrections += "可→刻"
        }

        if (SEPARATOR_TYPO_CLOCK_REGEX.containsMatchIn(current)) {
            current = SEPARATOR_TYPO_CLOCK_REGEX.replace(current) { m ->
                val h = m.groupValues[1].toIntOrNull()
                val mm = m.groupValues[3].toIntOrNull()
                if (h != null && h in 0..24 && mm != null && mm in 0..59 && !(h == 24 && mm > 0)) {
                    corrections += "${m.groupValues[2]}→:"
                    "${m.groupValues[1]}:${m.groupValues[3]}"
                } else {
                    m.value
                }
            }
        }

        val restored = if (urlPlaceholders.isEmpty()) {
            current
        } else {
            Regex("""__AS_URL_(\d+)__""").replace(current) { m ->
                val idx = m.groupValues[1].toIntOrNull()
                if (idx != null && idx in urlPlaceholders.indices) urlPlaceholders[idx] else m.value
            }
        }
        return NormalizationResult(
            normalized = restored,
            appliedCorrections = corrections.toList(),
        )
    }

    private fun toHalfWidthDigitsAndColons(input: String): String {
        var changed = false
        for (ch in input) {
            if (ch in '\uFF10'..'\uFF19' || ch == '：') {
                changed = true
                break
            }
        }
        if (!changed) return input
        return buildString(input.length) {
            for (ch in input) {
                when (ch) {
                    in '\uFF10'..'\uFF19' -> append(('0'.code + (ch.code - '\uFF10'.code)).toChar())
                    '：' -> append(':')
                    else -> append(ch)
                }
            }
        }
    }

    private fun extractHeadline(text: String): String {
        var cleaned = URL_REGEX.replace(text, " ")
        cleaned = MENTION_REGEX.replace(cleaned, " ")
        cleaned = PREFIX_TAG_REGEX.replace(cleaned, " ")
        cleaned = GREETING_PREFIX_REGEX.replace(cleaned, " ")

        val firstMeaningfulLine = cleaned
            .lineSequence()
            .map { it.trim().trim('：', ':', '-', '*', '•', '·', ' ') }
            .firstOrNull { it.isNotEmpty() }
            ?: text.lineSequence().firstOrNull()?.trim().orEmpty()

        val firstClause = firstMeaningfulLine
            .split(Regex("[。！？!?；;\n]"))
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?: firstMeaningfulLine

        return if (firstClause.length > 36) {
            firstClause.take(35).trimEnd() + "…"
        } else {
            firstClause.ifBlank { text.take(30) }
        }
    }

    private fun extractLinks(text: String): List<ExtractedLink> {
        val seen = linkedSetOf<String>()
        val results = mutableListOf<ExtractedLink>()
        for (match in URL_REGEX.findAll(text)) {
            val url = match.value.trimEnd('.', ',', ';', ')', ']', '>', '"', '\'')
            if (url.isNotEmpty() && seen.add(url)) {
                results += ExtractedLink(
                    url = url,
                    label = resolveLinkLabel(url),
                )
            }
        }
        return results
    }

    private fun resolveLinkLabel(url: String): String {
        val lower = url.lowercase()
        return when {
            "docs.qq.com" in lower -> "腾讯文档"
            "wjx." in lower -> "问卷星"
            "wenjuan.com" in lower -> "问卷网"
            "chaoxing.com" in lower -> "学习通"
            "f.wps.cn" in lower || "kdocs.cn" in lower -> "金山文档"
            "feishu.cn" in lower -> "飞书文档"
            "shimo.im" in lower -> "石墨文档"
            "jinshuju.net" in lower -> "金数据"
            "dingtalk.com" in lower -> "钉钉链接"
            "yuketang.cn" in lower -> "雨课堂"
            "icourse163.org" in lower -> "慕课"
            else -> {
                val host = lower.removePrefix("https://").removePrefix("http://")
                    .substringBefore('/')
                    .removePrefix("www.")
                host.ifBlank { "打开链接" }
            }
        }
    }

    private fun matchCategoryId(text: String, categories: List<CategoryEntity>): Long? {
        if (categories.isEmpty()) return null
        var bestCategory: CategoryEntity? = null
        var bestScore = 0
        for (category in categories) {
            val score = category.keywordList().count { kw ->
                text.contains(kw, ignoreCase = true)
            }
            if (score > bestScore) {
                bestScore = score
                bestCategory = category
            }
        }
        return bestCategory?.id
            ?: categories.firstOrNull { it.name == "个人" }?.id
            ?: categories.first().id
    }

    private data class DateResolution(
        val date: LocalDate,
        val phrase: String,
        val fromRepeatEvery: Boolean = false,
        val isMonthlyRepeat: Boolean = false,
        val wasAutoCorrected: Boolean = false,
        val correctionNote: String? = null,
        val impliesDeadline: Boolean = false,
        val isImplicitWeekOrMonth: Boolean = false,
    )

    private data class ClockResolution(
        val time: LocalTime,
        val phrase: String,
        val hasExplicitHour: Boolean,
        val period: String,
        val isExplicitEndOfDay: Boolean = false,
    )

    private data class DateTimeMatch(
        val dateTime: LocalDateTime,
        val matchedPhrase: String,
        val hasExplicitDate: Boolean,
        val hasExplicitTime: Boolean,
        val impliesDeadline: Boolean = false,
        val wasAutoCorrected: Boolean = false,
        val correctionNote: String? = null,
    )

    private fun extractRepeatRule(text: String): RepeatRule = when {
        DAILY_REPEAT_REGEX.containsMatchIn(text) -> RepeatRule.DAILY
        WEEKLY_REPEAT_REGEX.containsMatchIn(text) -> RepeatRule.WEEKLY
        MONTHLY_REPEAT_REGEX.containsMatchIn(text) -> RepeatRule.MONTHLY
        else -> RepeatRule.NONE
    }

    private fun extractTimeCandidates(
        text: String,
        now: LocalDateTime,
        globalRepeatRule: RepeatRule,
        norm: NormalizationResult,
    ): List<ParsedTimeCandidate> {
        val rawSegments = text
            .split(Regex("""[\n。！？!?；;]+"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val clauses = mutableListOf<String>()
        for (segment in rawSegments) {
            val subClauses = segment
                .split(Regex("""[，,]+"""))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            if (subClauses.size <= 1) {
                clauses += segment
                continue
            }
            val merged = mutableListOf<String>()
            var idx = 0
            while (idx < subClauses.size) {
                val cur = subClauses[idx]
                val next = subClauses.getOrNull(idx + 1)
                if (next != null) {
                    val curRepeat = extractRepeatRule(cur)
                    val nextRepeat = extractRepeatRule(next)
                    val curMatch = extractDateTime(cur, now, DEADLINE_CUE_REGEX.containsMatchIn(cur), curRepeat, norm)
                    val nextMatch = extractDateTime(next, now, DEADLINE_CUE_REGEX.containsMatchIn(next), nextRepeat, norm)
                    val shouldMergeDateWithClock = curMatch != null && nextMatch != null &&
                        curMatch.hasExplicitDate && !curMatch.hasExplicitTime &&
                        !nextMatch.hasExplicitDate && nextMatch.hasExplicitTime
                    val curHasTime = curMatch != null
                    val nextHasTime = nextMatch != null
                    if (shouldMergeDateWithClock) {
                        merged += "$cur，$next"
                        idx += 2
                        continue
                    } else if (!curHasTime && nextHasTime) {
                        merged += "$cur，$next"
                        idx += 2
                        continue
                    } else if (curHasTime && !nextHasTime && idx == subClauses.lastIndex - 1) {
                        merged += "$cur，$next"
                        idx += 2
                        continue
                    }
                }
                merged += cur
                idx += 1
            }
            clauses += merged
        }

        val seenKeys = linkedSetOf<Triple<Long, Boolean, String>>()
        val candidates = mutableListOf<ParsedTimeCandidate>()
        for (clause in clauses) {
            val cleanClause = CLAUSE_LEAD_REGEX.replace(clause, "").trim().ifBlank { clause }
            val clauseRepeat = extractRepeatRule(cleanClause).let {
                if (it != RepeatRule.NONE) it else if (clauses.size == 1) globalRepeatRule else RepeatRule.NONE
            }
            val clauseDeadline = DEADLINE_CUE_REGEX.containsMatchIn(cleanClause)
            val match = extractDateTime(cleanClause, now, clauseDeadline, clauseRepeat, norm) ?: continue
            val resolvedDeadline = clauseDeadline || match.impliesDeadline
            val millis = match.dateTime.atZone(clock.zone).toInstant().toEpochMilli()
            val candidateTitle = extractHeadline(cleanClause)
            if (seenKeys.add(Triple(millis, resolvedDeadline, candidateTitle))) {
                candidates += ParsedTimeCandidate(
                    triggerAtMillis = millis,
                    isDeadline = resolvedDeadline,
                    matchedPhrase = match.matchedPhrase,
                    suggestedTitle = candidateTitle,
                    contextSnippet = cleanClause,
                    repeatRule = clauseRepeat,
                    wasAutoCorrected = match.wasAutoCorrected,
                    correctionNote = match.correctionNote,
                )
            }
        }
        return candidates
    }

    private fun extractDateTime(
        text: String,
        now: LocalDateTime,
        isDeadline: Boolean,
        repeatRule: RepeatRule = RepeatRule.NONE,
        norm: NormalizationResult? = null,
    ): DateTimeMatch? {
        val cleanText = URL_REGEX.replace(text, " ")
        var extraDeadline = false
        var autoCorrected = norm?.appliedCorrections?.isNotEmpty() == true
        val corrNotes = linkedSetOf<String>().apply {
            norm?.appliedCorrections?.forEach { add(it) }
        }

        // 1a. Compound hour offsets: "1个半小时后", "一个半小时内", "两小时半后"
        COMPOUND_HALF_HOUR_OFFSET_REGEX.find(cleanText)?.let { match ->
            val hours = parseChineseOrArabicNumber(match.groupValues[1])
            val isWithin = match.groupValues[2].contains("内")
            if (hours in 1..48) {
                val mins = hours * 60L + 30L
                return DateTimeMatch(
                    dateTime = now.plusMinutes(mins).withSecond(0).withNano(0),
                    matchedPhrase = match.value,
                    hasExplicitDate = true,
                    hasExplicitTime = true,
                    impliesDeadline = isWithin,
                    wasAutoCorrected = autoCorrected,
                    correctionNote = corrNotes.takeIf { it.isNotEmpty() }?.joinToString("、"),
                )
            }
        }

        // 1b. Quarter-hour & half-day relative offsets: "一刻钟后", "三刻钟内", "半天后"
        QUARTER_OR_HALFDAY_OFFSET_REGEX.find(cleanText)?.let { match ->
            val token = match.groupValues[1]
            val isWithin = match.groupValues[2].contains("内")
            val mins = when {
                token.startsWith("一刻钟") -> 15L
                token.startsWith("三刻钟") -> 45L
                token.startsWith("半天") -> 12L * 60L
                else -> 0L
            }
            if (mins > 0L) {
                return DateTimeMatch(
                    dateTime = now.plusMinutes(mins).withSecond(0).withNano(0),
                    matchedPhrase = match.value,
                    hasExplicitDate = true,
                    hasExplicitTime = true,
                    impliesDeadline = isWithin,
                    wasAutoCorrected = autoCorrected,
                    correctionNote = corrNotes.takeIf { it.isNotEmpty() }?.joinToString("、"),
                )
            }
        }

        // 1c. Standard relative offsets: "30分钟后", "2小时后", "半小时内", "2小时之内"
        RELATIVE_OFFSET_REGEX.find(cleanText)?.let { match ->
            val amountRaw = match.groupValues[1]
            val unit = match.groupValues[2]
            val tail = match.groupValues[3]
            val isWithin = tail.contains("内")
            val minutes = when {
                amountRaw == "半" && unit.contains("小时") -> 30L
                unit.contains("小时") -> parseChineseOrArabicNumber(amountRaw).toLong() * 60L
                else -> parseChineseOrArabicNumber(amountRaw).toLong()
            }
            if (minutes > 0) {
                return DateTimeMatch(
                    dateTime = now.plusMinutes(minutes).withSecond(0).withNano(0),
                    matchedPhrase = match.value,
                    hasExplicitDate = true,
                    hasExplicitTime = true,
                    impliesDeadline = isWithin,
                    wasAutoCorrected = autoCorrected,
                    correctionNote = corrNotes.takeIf { it.isNotEmpty() }?.joinToString("、"),
                )
            }
        }

        val today = now.toLocalDate()
        val hasSemanticDeadline = isDeadline || RANGE_DEADLINE_CONTEXT_REGEX.containsMatchIn(cleanText)

        // 2. Preprocess dot-separated clock tokens (e.g. "明天8.30", "14.30", "早8.30")
        // so numeric M.D parser won't misclassify "8.30" as August 30.
        val hasStrongDateBeforeDot = hasNonDotDateToken(cleanText)
        val dotResolvedText = normalizeContextualDotClockTimes(
            text = cleanText,
            hasOtherDateInClause = hasStrongDateBeforeDot,
            corrections = corrNotes,
        ).also {
            if (corrNotes.isNotEmpty()) autoCorrected = true
        }

        // 3. Extract date range or single date
        var workingTextForClock = dotResolvedText
        val dateRange = extractDateRange(dotResolvedText, today, pickEnd = hasSemanticDeadline)
        val dateResolution = if (dateRange != null) {
            workingTextForClock = dateRange.textAfterStrippingUnusedBound
            dateRange.selected
        } else {
            resolveDate(dotResolvedText, today, isDeadline)
        }

        if (dateResolution != null) {
            if (dateResolution.wasAutoCorrected) autoCorrected = true
            dateResolution.correctionNote?.let { corrNotes += it }
            if (dateResolution.impliesDeadline) extraDeadline = true
        }

        // 4. Extract clock time range or single clock time
        val timeMatch = extractClockTime(
            text = workingTextForClock,
            isDeadline = isDeadline || extraDeadline,
            preferRangeEnd = hasSemanticDeadline,
            hasResolvedDate = dateResolution != null,
        )

        if (dateResolution == null && timeMatch == null) {
            if (repeatRule == RepeatRule.DAILY) {
                var dailyCandidate = LocalDateTime.of(today, defaultTimeFor(cleanText, isDeadline))
                if (!dailyCandidate.isAfter(now)) {
                    dailyCandidate = dailyCandidate.plusDays(1)
                }
                return DateTimeMatch(
                    dateTime = dailyCandidate,
                    matchedPhrase = "每天",
                    hasExplicitDate = false,
                    hasExplicitTime = false,
                    wasAutoCorrected = autoCorrected,
                    correctionNote = corrNotes.takeIf { it.isNotEmpty() }?.joinToString("、"),
                )
            }
            return null
        }

        val finalDate = dateResolution?.date ?: today
        val finalTime = timeMatch?.time ?: defaultTimeFor(cleanText, isDeadline || extraDeadline)
        var candidate = LocalDateTime.of(finalDate, finalTime)

        if (timeMatch?.hasExplicitHour == true) {
            // Smart AM->PM promotion for un-prefixed 12h clock on today when morning hour already passed
            if (timeMatch.period.isEmpty() && !timeMatch.isExplicitEndOfDay &&
                finalDate == today && finalTime.hour in 1..11 && !candidate.isAfter(now)
            ) {
                val pmCandidate = candidate.plusHours(12)
                if (pmCandidate.isAfter(now)) {
                    candidate = pmCandidate
                } else if (dateResolution == null) {
                    candidate = candidate.plusDays(1)
                }
            } else if (dateResolution == null && !candidate.isAfter(now)) {
                candidate = candidate.plusDays(1)
            } else if (dateResolution?.fromRepeatEvery == true && !candidate.isAfter(now)) {
                candidate = advanceRepeatCandidate(candidate, dateResolution.isMonthlyRepeat)
            }
        } else {
            // Period-only or pure date fallback: keep today's tasks out of immediate overdue if still today
            if (dateResolution == null && !candidate.isAfter(now)) {
                val bumped = bumpImplicitTodayTimeForward(now, timeMatch?.period.orEmpty(), isDeadline || extraDeadline)
                candidate = if (bumped != null) LocalDateTime.of(today, bumped) else candidate.plusDays(1)
            } else if (dateResolution != null && finalDate == today && !candidate.isAfter(now) &&
                !dateResolution.isImplicitWeekOrMonth
            ) {
                if (dateResolution.fromRepeatEvery) {
                    candidate = advanceRepeatCandidate(candidate, dateResolution.isMonthlyRepeat)
                } else {
                    val bumped = bumpImplicitTodayTimeForward(now, timeMatch?.period.orEmpty(), isDeadline || extraDeadline)
                    if (bumped != null) {
                        candidate = LocalDateTime.of(today, bumped)
                    }
                }
            } else if (dateResolution?.fromRepeatEvery == true && !candidate.isAfter(now)) {
                candidate = advanceRepeatCandidate(candidate, dateResolution.isMonthlyRepeat)
            }
        }

        val datePhrase = dateResolution?.phrase.orEmpty()
        val timePhrase = timeMatch?.phrase.orEmpty()
        val phrase = when {
            datePhrase.isBlank() -> timePhrase
            timePhrase.isBlank() || datePhrase.contains(timePhrase) -> datePhrase
            else -> "$datePhrase $timePhrase"
        }

        return DateTimeMatch(
            dateTime = candidate,
            matchedPhrase = phrase,
            hasExplicitDate = dateResolution != null,
            hasExplicitTime = timeMatch != null && timeMatch.hasExplicitHour,
            impliesDeadline = extraDeadline,
            wasAutoCorrected = autoCorrected,
            correctionNote = corrNotes.takeIf { it.isNotEmpty() }?.joinToString("、"),
        )
    }

    private fun advanceRepeatCandidate(candidate: LocalDateTime, isMonthlyRepeat: Boolean): LocalDateTime =
        if (isMonthlyRepeat) {
            val nextMonth = YearMonth.from(candidate).plusMonths(1)
            val targetDay = candidate.dayOfMonth.coerceAtMost(nextMonth.lengthOfMonth())
            LocalDateTime.of(nextMonth.year, nextMonth.month, targetDay, candidate.hour, candidate.minute)
        } else {
            candidate.plusWeeks(1)
        }

    /**
     * When the user says "今天" / "今天下午" without a specific minute, and the default slot (e.g. 09:00 or 14:00)
     * has already passed today, advance gracefully to the next sensible slot later today instead of
     * creating an already-overdue task.
     */
    private fun bumpImplicitTodayTimeForward(
        now: LocalDateTime,
        period: String,
        isDeadline: Boolean,
    ): LocalTime? {
        val current = now.toLocalTime()
        val slots = when {
            period.contains("早") || period.contains("上午") || period.contains("晨") ->
                listOf(LocalTime.of(11, 30), LocalTime.of(12, 0), LocalTime.of(18, 0), LocalTime.of(20, 0), LocalTime.of(23, 59))
            period.contains("中午") || period.contains("午间") ->
                listOf(LocalTime.of(13, 30), LocalTime.of(18, 0), LocalTime.of(20, 0), LocalTime.of(23, 59))
            period.contains("下午") || period.contains("午后") ->
                listOf(LocalTime.of(17, 30), LocalTime.of(18, 0), LocalTime.of(20, 0), LocalTime.of(22, 0), LocalTime.of(23, 59))
            period.contains("傍晚") || period.contains("黄昏") ->
                listOf(LocalTime.of(19, 30), LocalTime.of(21, 0), LocalTime.of(23, 59))
            period.contains("晚") || period.contains("夜") ->
                listOf(LocalTime.of(22, 0), LocalTime.of(23, 59))
            isDeadline ->
                listOf(LocalTime.of(20, 0), LocalTime.of(22, 0), LocalTime.of(23, 59))
            else ->
                listOf(LocalTime.of(18, 0), LocalTime.of(20, 0), LocalTime.of(22, 0), LocalTime.of(23, 59))
        }
        return slots.firstOrNull { it.isAfter(current) } ?: LocalTime.of(23, 59)
    }

    private fun hasNonDotDateToken(text: String): Boolean =
        EXPLICIT_CN_DATE_REGEX.containsMatchIn(text) ||
            COMPACT_YYYYMMDD_REGEX.containsMatchIn(text) ||
            SLASH_OR_DASH_DATE_REGEX.containsMatchIn(text) ||
            RELATIVE_DAY_REGEX.containsMatchIn(text) ||
            WEEKDAY_REGEX.containsMatchIn(text) ||
            IMPLICIT_WEEK_REGEX.containsMatchIn(text) ||
            NEXT_MONTH_END_REGEX.containsMatchIn(text) ||
            THIS_MONTH_END_REGEX.containsMatchIn(text) ||
            NEXT_MONTH_START_REGEX.containsMatchIn(text) ||
            THIS_MONTH_START_REGEX.containsMatchIn(text) ||
            MONTH_MID_REGEX.containsMatchIn(text) ||
            YEAR_END_REGEX.containsMatchIn(text) ||
            NEXT_MONTH_DAY_REGEX.containsMatchIn(text) ||
            THIS_MONTH_DAY_REGEX.containsMatchIn(text) ||
            MONTH_DAY_ONLY_REGEX.containsMatchIn(text) ||
            RELATIVE_DAYS_AFTER_REGEX.containsMatchIn(text) ||
            RELATIVE_WEEKS_AFTER_REGEX.containsMatchIn(text) ||
            HALF_MONTH_AFTER_REGEX.containsMatchIn(text) ||
            RELATIVE_MONTHS_AFTER_REGEX.containsMatchIn(text)

    private fun normalizeContextualDotClockTimes(
        text: String,
        hasOtherDateInClause: Boolean,
        corrections: MutableSet<String>,
    ): String {
        if (!text.contains('.')) return text
        val matchList = DOT_TIME_CANDIDATE_REGEX.findAll(text).toList()
        if (matchList.isEmpty()) return text
        val sb = StringBuilder(text.length)
        var lastIdx = 0
        for (match in matchList) {
            val h = match.groupValues[1].toIntOrNull()
            val mmStr = match.groupValues[2]
            val mm = mmStr.toIntOrNull()
            val prefixStart = (match.range.first - 6).coerceAtLeast(0)
            val prefixSlice = text.substring(prefixStart, match.range.first)
            val precededByPeriod = DOT_PERIOD_PREFIX_REGEX.containsMatchIn(prefixSlice)
            val isExplicitClock = h != null && mm != null && mm in 0..59 && (
                (h == 24 && mm == 0) ||
                    h == 0 ||
                    h in 13..23 ||
                    (h in 1..12 && (mm == 0 || mm > 31 || precededByPeriod || hasOtherDateInClause))
                )
            sb.append(text, lastIdx, match.range.first)
            if (isExplicitClock) {
                sb.append(match.groupValues[1]).append(':').append(mmStr)
                corrections += ".→:"
            } else {
                sb.append(match.value)
            }
            lastIdx = match.range.last + 1
        }
        sb.append(text, lastIdx, text.length)
        return sb.toString()
    }

    private data class DateRangeSelection(
        val selected: DateResolution,
        val textAfterStrippingUnusedBound: String,
    )

    private fun extractDateRange(
        text: String,
        today: LocalDate,
        pickEnd: Boolean,
    ): DateRangeSelection? {
        // A. Explicit CN date range: "12月1日至12月5日" / "12月1日-5号" / "12月1号到五号"
        CN_DATE_RANGE_REGEX.find(text)?.let { m ->
            val startText = m.groupValues[1]
            val endRaw = m.groupValues[2]
            val startRes = resolveDate(startText, today, isDeadline = pickEnd)
            if (startRes != null) {
                val endTrimmed = endRaw.trim()
                val expandedEndText = if (Regex("""^(?:\d{1,2}|[一二三]?十[一二三四五六七八九]?|廿[一二三四五六七八九]?|[一二三四五六七八九])\s*[日号]?$""").matches(endTrimmed)) {
                    val withSuffix = if (endTrimmed.endsWith("日") || endTrimmed.endsWith("号")) endTrimmed else "${endTrimmed}号"
                    "${startRes.date.monthValue}月$withSuffix"
                } else {
                    endRaw
                }
                val endRes = resolveDate(expandedEndText, startRes.date, isDeadline = pickEnd)
                    ?: resolveDate(expandedEndText, today, isDeadline = pickEnd)
                if (endRes != null) {
                    val chosen = if (pickEnd) endRes else startRes
                    val stripped = text.replaceRange(m.range, chosen.phrase)
                    return DateRangeSelection(
                        selected = chosen.copy(phrase = m.value),
                        textAfterStrippingUnusedBound = stripped,
                    )
                }
            }
        }

        // B. Numeric date range: "12.1-12.5" / "12/1~12/5"
        NUMERIC_DATE_RANGE_REGEX.find(text)?.let { m ->
            val startText = m.groupValues[1]
            val endText = m.groupValues[2]
            val startRes = resolveDate(startText, today, isDeadline = pickEnd)
            val endRes = resolveDate(endText, today, isDeadline = pickEnd)
            if (startRes != null && endRes != null) {
                val chosen = if (pickEnd) endRes else startRes
                val stripped = text.replaceRange(m.range, chosen.phrase)
                return DateRangeSelection(
                    selected = chosen.copy(phrase = m.value),
                    textAfterStrippingUnusedBound = stripped,
                )
            }
        }

        // C. Weekday or relative day range: "周三至周五" / "今天到后天" / "周五至下周一"
        RELATIVE_OR_WEEKDAY_RANGE_REGEX.find(text)?.let { m ->
            val startText = m.groupValues[1]
            val endText = m.groupValues[2]
            val startRes = resolveDate(startText, today, isDeadline = pickEnd)
            val endResRaw = resolveDate(endText, today, isDeadline = pickEnd)
            if (startRes != null && endResRaw != null) {
                val adjustedEndDate = if (endResRaw.date.isBefore(startRes.date)) {
                    endResRaw.date.plusWeeks(1)
                } else {
                    endResRaw.date
                }
                val endRes = endResRaw.copy(date = adjustedEndDate)
                val chosen = if (pickEnd) endRes else startRes
                val stripped = text.replaceRange(m.range, chosen.phrase)
                return DateRangeSelection(
                    selected = chosen.copy(phrase = m.value),
                    textAfterStrippingUnusedBound = stripped,
                )
            }
        }

        return null
    }

    private fun resolveDate(text: String, today: LocalDate, isDeadline: Boolean = false): DateResolution? {
        // 1. Compact YYYYMMDD (e.g. 20261205)
        COMPACT_YYYYMMDD_REGEX.find(text)?.let { match ->
            val year = match.groupValues[1].toIntOrNull()
            val month = match.groupValues[2].toIntOrNull()
            val day = match.groupValues[3].toIntOrNull()
            val candidate = if (year != null) safeLocalDate(year, month, day) else null
            if (candidate != null) {
                return DateResolution(candidate, match.value)
            }
        }

        // 2a. Explicit CN calendar date with Arabic or Chinese numbers:
        // "2026年12月4日", "26年12月4日", "十二月五号", "五月二十日", "12月4"
        EXPLICIT_CN_DATE_REGEX.find(text)?.let { match ->
            val yearToken = match.groupValues[1]
            val explicitYear = parseYearToken(yearToken)
            val year = explicitYear ?: today.year
            val month = parseChineseOrArabicNumber(match.groupValues[2])
            val dayToken = match.groupValues[3].ifEmpty { match.groupValues[4] }
            val day = parseChineseOrArabicNumber(dayToken)
            val resolved = resolveMonthDayWithClamp(year, month, day)
            if (resolved != null) {
                val (candidate, clamped) = resolved
                val adjusted = if (explicitYear == null && candidate.isBefore(today.minusDays(7))) {
                    resolveMonthDayWithClamp(today.year + 1, month, day)?.first ?: candidate
                } else {
                    candidate
                }
                return DateResolution(
                    date = adjusted,
                    phrase = match.value,
                    wasAutoCorrected = clamped,
                    correctionNote = if (clamped) "日期顺延至月末" else null,
                )
            }
        }

        // 2b. Numeric calendar date: 2026.12.4 / 26-12-04 / 12/04 / 12.4 / 12-04
        NUMERIC_DATE_REGEX.find(text)?.let { match ->
            val yearToken = match.groupValues[1]
            val explicitYear = if (yearToken.isNotEmpty()) parseYearToken(yearToken) else null
            if (yearToken.isEmpty() || explicitYear != null) {
                val year = explicitYear ?: today.year
                val month = match.groupValues[2].toIntOrNull()
                val day = match.groupValues[3].toIntOrNull()
                val resolved = if (month != null && day != null) resolveMonthDayWithClamp(year, month, day) else null
                if (resolved != null) {
                    val (candidate, clamped) = resolved
                    val adjusted = if (explicitYear == null && candidate.isBefore(today.minusDays(7))) {
                        resolveMonthDayWithClamp(today.year + 1, month!!, day!!)?.first ?: candidate
                    } else {
                        candidate
                    }
                    return DateResolution(
                        date = adjusted,
                        phrase = match.value,
                        wasAutoCorrected = clamped,
                        correctionNote = if (clamped) "日期顺延至月末" else null,
                    )
                }
            }
        }

        // 3. Relative N days / weeks / months: "3天后", "三天内", "两周后", "半个月后", "1个月内"
        RELATIVE_DAYS_AFTER_REGEX.find(text)?.let { match ->
            val days = parseChineseOrArabicNumber(match.groupValues[1])
            val isWithin = match.groupValues[2].contains("内")
            if (days > 0) {
                return DateResolution(
                    date = today.plusDays(days.toLong()),
                    phrase = match.value,
                    impliesDeadline = isWithin,
                )
            }
        }

        RELATIVE_WEEKS_AFTER_REGEX.find(text)?.let { match ->
            val weeks = parseChineseOrArabicNumber(match.groupValues[1])
            val isWithin = match.groupValues[2].contains("内")
            if (weeks > 0) {
                return DateResolution(
                    date = today.plusWeeks(weeks.toLong()),
                    phrase = match.value,
                    impliesDeadline = isWithin,
                )
            }
        }

        HALF_MONTH_AFTER_REGEX.find(text)?.let { match ->
            val isWithin = match.groupValues[1].contains("内")
            return DateResolution(
                date = today.plusDays(15),
                phrase = match.value,
                impliesDeadline = isWithin,
            )
        }

        RELATIVE_MONTHS_AFTER_REGEX.find(text)?.let { match ->
            val months = parseChineseOrArabicNumber(match.groupValues[1])
            val isWithin = match.groupValues[2].contains("内")
            if (months > 0) {
                return DateResolution(
                    date = today.plusMonths(months.toLong()),
                    phrase = match.value,
                    impliesDeadline = isWithin,
                )
            }
        }

        // 4. Month & year boundary phrases: "下个月底", "本月底", "本月初", "下月初", "月底", "年底", "下个月5号"
        NEXT_MONTH_END_REGEX.find(text)?.let { match ->
            val nextMonth = today.plusMonths(1)
            return DateResolution(nextMonth.withDayOfMonth(nextMonth.lengthOfMonth()), match.value)
        }

        THIS_MONTH_END_REGEX.find(text)?.let { match ->
            return DateResolution(today.withDayOfMonth(today.lengthOfMonth()), match.value)
        }

        NEXT_MONTH_START_REGEX.find(text)?.let { match ->
            return DateResolution(today.plusMonths(1).withDayOfMonth(1), match.value)
        }

        THIS_MONTH_START_REGEX.find(text)?.let { match ->
            val isExplicitThis = match.value.startsWith("本") || match.value.startsWith("这")
            val candidate = today.withDayOfMonth(1)
            val resolved = if (!isExplicitThis && candidate.isBefore(today)) {
                today.plusMonths(1).withDayOfMonth(1)
            } else {
                candidate
            }
            return DateResolution(resolved, match.value)
        }

        MONTH_MID_REGEX.find(text)?.let { match ->
            val isNext = match.value.startsWith("下")
            val targetDate = if (isNext) {
                today.plusMonths(1).withDayOfMonth(15)
            } else {
                val thisMid = today.withDayOfMonth(15)
                if (!match.value.startsWith("本") && !match.value.startsWith("这") && thisMid.isBefore(today)) {
                    today.plusMonths(1).withDayOfMonth(15)
                } else {
                    thisMid
                }
            }
            return DateResolution(targetDate, match.value)
        }

        YEAR_END_REGEX.find(text)?.let { match ->
            return DateResolution(LocalDate.of(today.year, 12, 31), match.value)
        }

        NEXT_MONTH_DAY_REGEX.find(text)?.let { match ->
            val day = parseChineseOrArabicNumber(match.groupValues[1])
            if (day in 1..31) {
                val nextMonth = today.plusMonths(1)
                val target = LocalDate.of(nextMonth.year, nextMonth.monthValue, day.coerceAtMost(nextMonth.lengthOfMonth()))
                return DateResolution(target, match.value)
            }
        }

        THIS_MONTH_DAY_REGEX.find(text)?.let { match ->
            val day = parseChineseOrArabicNumber(match.groupValues[1])
            if (day in 1..31) {
                val target = LocalDate.of(today.year, today.monthValue, day.coerceAtMost(today.lengthOfMonth()))
                return DateResolution(target, match.value)
            }
        }

        // Day of month with suffix: "15号", "每月15号", "廿八号", "五日"
        MONTH_DAY_ONLY_REGEX.find(text)?.let { match ->
            val startIdx = match.range.first
            val prevChar = if (startIdx > 0) text[startIdx - 1] else null
            val startsWithEveryMonth = match.value.startsWith("每")
            if (startsWithEveryMonth || (prevChar == null || (!prevChar.isDigit() && prevChar != '月' && prevChar != '年'))) {
                val day = parseChineseOrArabicNumber(match.groupValues[1])
                if (day in 1..31) {
                    val target = resolveUpcomingDayOfMonth(today, day)
                    return DateResolution(
                        date = target,
                        phrase = match.value,
                        fromRepeatEvery = startsWithEveryMonth,
                        isMonthlyRepeat = startsWithEveryMonth,
                    )
                }
            }
        }

        // 5. Relative day words (including 今日/明日/明晨/今夜/明夜/本周末/周末/下周末)
        RELATIVE_DAY_REGEX.find(text)?.let { match ->
            val word = match.value
            val date = when {
                word.startsWith("大后天") -> today.plusDays(3)
                word.startsWith("后天") -> today.plusDays(2)
                word.startsWith("明") -> today.plusDays(1)
                word.startsWith("下周末") ->
                    today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)).plusDays(6)
                word.startsWith("本周末") || word.startsWith("这周末") || word == "周末" ->
                    if (today.dayOfWeek == DayOfWeek.SUNDAY) today else today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
                else -> today
            }
            return DateResolution(date, word)
        }

        // 6. Explicit weekday references: 本周五 / 下周三 / 星期二 / 周日 / 每周三
        WEEKDAY_REGEX.find(text)?.let { match ->
            val prefix = match.groupValues[1]
            val dow = parseDayOfWeek(match.groupValues[2])
            if (dow != null) {
                val thisWeekMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val targetInThisWeek = thisWeekMonday.plusDays((dow.value - 1).toLong())
                val date = when {
                    prefix.startsWith("下下") -> targetInThisWeek.plusWeeks(2)
                    prefix.startsWith("下") -> targetInThisWeek.plusWeeks(1)
                    prefix == "本" || prefix == "这" -> {
                        if (targetInThisWeek.isBefore(today)) targetInThisWeek.plusWeeks(1) else targetInThisWeek
                    }
                    else -> today.with(TemporalAdjusters.nextOrSame(dow))
                }
                return DateResolution(date, match.value, fromRepeatEvery = prefix.startsWith("每"))
            }
        }

        // 7. Implicit week phrases without specific weekday ("这周", "本周内", "下周")
        IMPLICIT_WEEK_REGEX.find(text)?.let { match ->
            val scope = match.groupValues[1]
            val isWithin = match.groupValues[2].contains("内")
            val thisWeekMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val date = when {
                scope.startsWith("下下") -> thisWeekMonday.plusWeeks(2)
                scope.startsWith("下") && isWithin -> thisWeekMonday.plusWeeks(1).plusDays(6)
                scope.startsWith("下") -> thisWeekMonday.plusWeeks(1)
                isWithin || isDeadline -> thisWeekMonday.plusDays(6)
                today.dayOfWeek == DayOfWeek.SUNDAY -> today
                else -> today.plusDays(1)
            }
            return DateResolution(
                date = date,
                phrase = match.value,
                impliesDeadline = isWithin,
                isImplicitWeekOrMonth = true,
            )
        }

        // 8. Implicit month fallback ("下个月", "下月") when no day is mentioned
        IMPLICIT_NEXT_MONTH_REGEX.find(text)?.let { match ->
            val nextMonth = today.plusMonths(1)
            return DateResolution(
                date = nextMonth.withDayOfMonth(1),
                phrase = match.value,
                isImplicitWeekOrMonth = true,
            )
        }

        // 9. English day/date keywords ("tomorrow", "today", "tonight", "next Mon", "due Fri")
        ENGLISH_DAY_REGEX.find(text)?.let { match ->
            val word = match.value.lowercase()
            val date = when {
                "tomorrow" in word -> today.plusDays(1)
                "today" in word || "tonight" in word -> today
                else -> {
                    val dow = parseEnglishDayOfWeek(match.groupValues[2])
                    if (dow != null) {
                        if (word.startsWith("next")) {
                            today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks(1)
                                .plusDays((dow.value - 1).toLong())
                        } else {
                            today.with(TemporalAdjusters.nextOrSame(dow))
                        }
                    } else {
                        null
                    }
                }
            }
            if (date != null) {
                return DateResolution(date, match.value)
            }
        }

        return null
    }

    private fun resolveUpcomingDayOfMonth(today: LocalDate, day: Int): LocalDate {
        val thisMonthCandidate = safeLocalDate(today.year, today.monthValue, day)
        if (thisMonthCandidate != null && !thisMonthCandidate.isBefore(today)) {
            return thisMonthCandidate
        }
        val nextMonth = today.plusMonths(1)
        val nextClamped = day.coerceAtMost(nextMonth.lengthOfMonth())
        return LocalDate.of(nextMonth.year, nextMonth.monthValue, nextClamped)
    }

    private fun resolveMonthDayWithClamp(year: Int, month: Int, day: Int): Pair<LocalDate, Boolean>? {
        if (month !in 1..12 || day !in 1..31) return null
        val ym = runCatching { YearMonth.of(year, month) }.getOrNull() ?: return null
        val maxDay = ym.lengthOfMonth()
        return if (day <= maxDay) {
            LocalDate.of(year, month, day) to false
        } else {
            LocalDate.of(year, month, maxDay) to true
        }
    }

    private fun parseYearToken(raw: String): Int? {
        if (raw.isBlank()) return null
        raw.toIntOrNull()?.let { num ->
            return when {
                raw.length == 4 && num in 2000..2099 -> num
                raw.length == 2 && num in 24..99 -> 2000 + num
                else -> null
            }
        }
        if (raw.length == 4) {
            val digits = raw.map { ch ->
                when (ch) {
                    '零', '〇' -> '0'
                    '一' -> '1'
                    '二', '两' -> '2'
                    '三' -> '3'
                    '四' -> '4'
                    '五' -> '5'
                    '六' -> '6'
                    '七' -> '7'
                    '八' -> '8'
                    '九' -> '9'
                    else -> return null
                }
            }.joinToString("")
            return digits.toIntOrNull()
        }
        return null
    }

    private fun extractClockTime(
        text: String,
        isDeadline: Boolean,
        preferRangeEnd: Boolean = false,
        hasResolvedDate: Boolean = false,
    ): ClockResolution? {
        // Check clock time range first: "14:00-16:00", "下午2点-4点", "今晚8点至10点", "8:30~9:30"
        CLOCK_RANGE_REGEX.find(text)?.let { match ->
            val leftRaw = match.groupValues[1]
            val rightRaw = match.groupValues[2]
            val leftResolved = extractSingleClockTime(leftRaw, isDeadline, inheritedPeriod = "")
            if (leftResolved != null) {
                val inherited = if (PERIOD_REGEX.containsMatchIn(rightRaw)) "" else leftResolved.period
                val rightResolved = extractSingleClockTime(rightRaw, isDeadline, inheritedPeriod = inherited)
                if (rightResolved != null) {
                    val chosen = if (preferRangeEnd) rightResolved else leftResolved
                    return chosen.copy(phrase = match.value)
                }
            }
        }

        return extractSingleClockTime(
            text = text,
            isDeadline = isDeadline,
            inheritedPeriod = "",
            allowPeriodFallback = true,
            hasResolvedDate = hasResolvedDate,
        )
    }

    private fun extractSingleClockTime(
        text: String,
        isDeadline: Boolean,
        inheritedPeriod: String = "",
        allowPeriodFallback: Boolean = false,
        hasResolvedDate: Boolean = false,
    ): ClockResolution? {
        val period = PERIOD_REGEX.find(text)?.value ?: inheritedPeriod

        // 1. Bare period + hour without "点": "早八", "早8", "晚8", "今晚8", "下午3", "上午10"
        PERIOD_BARE_HOUR_REGEX.find(text)?.let { match ->
            val p = match.groupValues[1]
            val rawHour = parseChineseOrArabicNumber(match.groupValues[2])
            if (rawHour in 1..23) {
                val resolvedHour = adjustHourWithPeriod(rawHour, p)
                return ClockResolution(
                    time = LocalTime.of(resolvedHour, 0),
                    phrase = match.value,
                    hasExplicitHour = true,
                    period = p,
                )
            }
        }

        // 2. Colon time: 20:00 / 24:00 / 8:30 / 00:30
        COLON_TIME_REGEX.find(text)?.let { match ->
            var hour = match.groupValues[1].toIntOrNull() ?: return null
            val minute = match.groupValues[2].toIntOrNull() ?: return null
            if (hour == 24 && minute == 0) {
                return ClockResolution(
                    time = LocalTime.of(23, 59),
                    phrase = match.value,
                    hasExplicitHour = true,
                    period = period,
                    isExplicitEndOfDay = true,
                )
            }
            if (hour in 0..23 && minute in 0..59) {
                if (hour == 12 && minute == 0 && isNightMidnightPeriod(period)) {
                    return ClockResolution(
                        time = LocalTime.of(23, 59),
                        phrase = match.value,
                        hasExplicitHour = true,
                        period = period,
                        isExplicitEndOfDay = true,
                    )
                }
                hour = adjustHourWithPeriod(hour, period)
                return ClockResolution(
                    time = LocalTime.of(hour, minute),
                    phrase = match.value,
                    hasExplicitHour = true,
                    period = period,
                )
            }
        }

        // 3. English AM/PM clock time: "8pm", "3:30pm", "10:15 a.m."
        ENGLISH_CLOCK_REGEX.find(text)?.let { match ->
            var hour = match.groupValues[1].toIntOrNull() ?: return null
            val minute = match.groupValues[2].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
            val ampm = match.groupValues[3].lowercase()
            if (hour in 1..12 && minute in 0..59) {
                if (ampm.startsWith("p") && hour < 12) hour += 12
                if (ampm.startsWith("a") && hour == 12) hour = 0
                return ClockResolution(
                    time = LocalTime.of(hour, minute),
                    phrase = match.value,
                    hasExplicitHour = true,
                    period = ampm,
                )
            }
        }

        // 4. Chinese dot/dian time: 下午3点半 / 晚8点 / 24点 / 今晚12点 / 零点半 / 20点30分 / 八点一刻
        DIAN_TIME_REGEX.find(text)?.let { match ->
            var hour = parseChineseOrArabicNumber(match.groupValues[1])
            val tail = match.groupValues[2]
            if (hour == 24 && tail.isEmpty()) {
                return ClockResolution(
                    time = LocalTime.of(23, 59),
                    phrase = match.value,
                    hasExplicitHour = true,
                    period = period,
                    isExplicitEndOfDay = true,
                )
            }
            if (hour !in 0..23) return null
            val minute = when {
                tail == "半" -> 30
                tail == "一刻" -> 15
                tail == "三刻" -> 45
                tail.isNotEmpty() -> {
                    val parsed = parseChineseOrArabicNumber(tail)
                    if (parsed in 0..59) parsed else return null
                }
                else -> 0
            }
            if ((hour == 12 && minute == 0 && isNightMidnightPeriod(period)) ||
                (hour == 0 && minute == 0 && isEveningEndOfDayPeriod(period))
            ) {
                return ClockResolution(
                    time = LocalTime.of(23, 59),
                    phrase = match.value,
                    hasExplicitHour = true,
                    period = period,
                    isExplicitEndOfDay = true,
                )
            }
            hour = adjustHourWithPeriod(hour, period)
            return ClockResolution(
                time = LocalTime.of(hour, minute),
                phrase = match.value,
                hasExplicitHour = true,
                period = period,
            )
        }

        // 5. Midnight words without hour ("半夜", "午夜")
        if (text.contains("半夜") || text.contains("午夜")) {
            return ClockResolution(
                time = LocalTime.of(23, 59),
                phrase = if (text.contains("午夜")) "午夜" else "半夜",
                hasExplicitHour = true,
                period = period,
                isExplicitEndOfDay = true,
            )
        }

        // 6. Period without explicit hour ("今晚提交", "明早提醒")
        if (allowPeriodFallback && period.isNotEmpty() && (hasResolvedDate || !PERIOD_REQUIRES_CONTEXT.matches(period))) {
            val fallbackHour = when {
                period.contains("早") || period.contains("上午") || period.contains("晨") -> 8
                period.contains("中午") || period.contains("午间") -> 12
                period.contains("下午") || period.contains("午后") -> 14
                period.contains("傍晚") || period.contains("黄昏") -> 18
                period.contains("晚") || period.contains("夜") -> if (isDeadline) 22 else 20
                period.contains("凌晨") -> 7
                else -> 9
            }
            return ClockResolution(
                time = LocalTime.of(fallbackHour, 0),
                phrase = period,
                hasExplicitHour = false,
                period = period,
            )
        }

        return null
    }

    private fun isNightMidnightPeriod(period: String): Boolean =
        period.contains("晚") || period.contains("夜")

    private fun isEveningEndOfDayPeriod(period: String): Boolean =
        period.contains("今晚") || period.contains("明晚") || period.contains("今夜") || period.contains("明夜") || period.contains("半夜") || period.contains("午夜")

    private fun adjustHourWithPeriod(hour: Int, period: String): Int {
        if (hour > 12) return hour
        val isPm = period.contains("下午") ||
            period.contains("午后") ||
            period.contains("傍晚") ||
            period.contains("黄昏") ||
            period.contains("晚") ||
            period.contains("夜")
        val isMiddayPm = (period.contains("中午") || period.contains("午间")) && hour in 1..4
        return when {
            (isPm || isMiddayPm) && hour in 1..11 -> hour + 12
            period.contains("凌晨") && hour == 12 -> 0
            else -> hour
        }
    }

    private fun defaultTimeFor(text: String, isDeadline: Boolean): LocalTime {
        return when {
            text.contains("今晚") || text.contains("明晚") || text.contains("今夜") || text.contains("明夜") -> LocalTime.of(20, 0)
            text.contains("今早") || text.contains("明早") || text.contains("今晨") || text.contains("明晨") -> LocalTime.of(8, 30)
            isDeadline -> LocalTime.of(20, 0)
            else -> LocalTime.of(9, 0)
        }
    }

    private fun safeLocalDate(year: Int, month: Int?, day: Int?): LocalDate? {
        if (month == null || day == null) return null
        return runCatching { LocalDate.of(year, month, day) }.getOrNull()
    }

    private fun parseDayOfWeek(token: String): DayOfWeek? = when (token) {
        "一", "1" -> DayOfWeek.MONDAY
        "二", "2" -> DayOfWeek.TUESDAY
        "三", "3" -> DayOfWeek.WEDNESDAY
        "四", "4" -> DayOfWeek.THURSDAY
        "五", "5" -> DayOfWeek.FRIDAY
        "六", "6" -> DayOfWeek.SATURDAY
        "日", "天", "7" -> DayOfWeek.SUNDAY
        else -> null
    }

    private fun parseEnglishDayOfWeek(token: String): DayOfWeek? = when (token.lowercase().take(3)) {
        "mon" -> DayOfWeek.MONDAY
        "tue" -> DayOfWeek.TUESDAY
        "wed" -> DayOfWeek.WEDNESDAY
        "thu" -> DayOfWeek.THURSDAY
        "fri" -> DayOfWeek.FRIDAY
        "sat" -> DayOfWeek.SATURDAY
        "sun" -> DayOfWeek.SUNDAY
        else -> null
    }

    private fun parseChineseOrArabicNumber(token: String): Int {
        token.toIntOrNull()?.let { return it }
        if (token.isEmpty()) return -1
        fun digit(ch: Char): Int = when (ch) {
            '零', '〇' -> 0
            '一' -> 1
            '二', '两' -> 2
            '三' -> 3
            '四' -> 4
            '五' -> 5
            '六' -> 6
            '七' -> 7
            '八' -> 8
            '九' -> 9
            else -> -1
        }
        if (token.length == 1) {
            return when (token[0]) {
                '十' -> 10
                '廿' -> 20
                else -> digit(token[0])
            }
        }
        if (token.startsWith("零") || token.startsWith("〇")) {
            val tail = token.substring(1)
            return if (tail.length == 1) digit(tail[0]) else -1
        }
        if (token.startsWith("廿")) {
            val ones = if (token.length == 2) digit(token[1]) else -1
            return if (ones in 1..9) 20 + ones else -1
        }
        val tenIdx = token.indexOf('十')
        if (tenIdx >= 0) {
            val tens = if (tenIdx == 0) 1 else digit(token[0])
            if (tens !in 1..5) return -1
            val after = token.substring(tenIdx + 1)
            if (after.isEmpty()) return tens * 10
            val ones = if (after.length == 1) digit(after[0]) else -1
            return if (ones in 1..9) tens * 10 + ones else -1
        }
        return -1
    }

    companion object {
        private val URL_REGEX = Regex("""https?://[^\s\u4e00-\u9fa5，。！？、）】>]+""", RegexOption.IGNORE_CASE)
        private val MENTION_REGEX = Regex("""@(?:所有人|全体成员|[^\s]+)""")
        private val PREFIX_TAG_REGEX = Regex("""^[\s]*([【\[]\s*[^】\]]{1,12}\s*[】\]])+""")
        private val GREETING_PREFIX_REGEX = Regex("""^(?:转发[:：]?|请各位(?:同学|老师|注意)?|各位(?:同学|老师)?|通知[:：]?)\s*""")
        private val CLAUSE_LEAD_REGEX = Regex("""^(?:以及|另外|然后|同时|还有|接着|并(?:于)?)\s*""")

        private val DEADLINE_CUE_REGEX = Regex(
            """(?:截止|截至|最晚|最迟|DDL|due|为止|(?<!提)前(?:提交|上交|交|完成|填(?:写|报)?|报(?:名|送)?|确认|打卡|发(?:给|送|到)?|写完|搞定|弄完|传|交齐)|(?:点|分|刻|半|号|日|天|周[一二三四五六日天1-7]?|星期[一二三四五六日天1-7]?|礼拜[一二三四五六日天1-7]?|月底|月末|周内|天内|小时内|分钟内)\s*(?:以?前|之前)|以内|之内|(?<![\d.])\d+\s*(?:天|周|小时|分钟)\s*内)""",
            RegexOption.IGNORE_CASE,
        )
        private val RANGE_DEADLINE_CONTEXT_REGEX = Regex(
            """(?:提交|上交|交|完成|填报|填写|报名|选课|确认|打卡|截止|截至|最晚|为止|DDL|due)""",
            RegexOption.IGNORE_CASE,
        )

        private val TYPO_REPLACEMENTS: List<Triple<Regex, String, String>> = listOf(
            Triple(Regex("""大侯天"""), "大后天", "大侯天→大后天"),
            Triple(Regex("""明夫|名天|命天|敏天|明添"""), "明天", "错别字→明天"),
            Triple(Regex("""今夫|金天|紧天|今添"""), "今天", "错别字→今天"),
            Triple(Regex("""侯天|厚天"""), "后天", "错别字→后天"),
            Triple(Regex("""明玩|名晚|明碗"""), "明晚", "错别字→明晚"),
            Triple(Regex("""今玩|金晚|今碗"""), "今晚", "错别字→今晚"),
            Triple(Regex("""名早"""), "明早", "错别字→明早"),
            Triple(Regex("""金早"""), "今早", "错别字→今早"),
            Triple(Regex("""里拜|李拜|礼白|理拜"""), "礼拜", "错别字→礼拜"),
            Triple(Regex("""星其"""), "星期", "错别字→星期"),
            Triple(Regex("""星期添"""), "星期天", "错别字→星期天"),
            Triple(Regex("""周添"""), "周天", "错别字→周天"),
            Triple(Regex("""结止|截只|截制|皆至"""), "截止", "错别字→截止"),
            Triple(Regex("""之钱|己前"""), "之前", "错别字→之前"),
            Triple(Regex("""以钱"""), "以前", "错别字→以前"),
            Triple(Regex("""月低"""), "月底", "错别字→月底"),
            Triple(Regex("""月未"""), "月末", "错别字→月末"),
            Triple(Regex("""半小诗|半小事|办小时"""), "半小时", "错别字→半小时"),
            Triple(Regex("""分中后|纷钟后"""), "分钟后", "错别字→分钟后"),
        )
        private val CONTEXTUAL_DIAN_TYPO_REGEX = Regex("""(?<![\d.])(\d{1,2}|[一二两三四五六七八九十廿零〇]{1,3})典(?=[半拌刻分0-9一二三四五六七八九十零〇前以之截交上提后])""")
        private val CONTEXTUAL_BAN_TYPO_REGEX = Regex("""(点\s*)拌""")
        private val CONTEXTUAL_KE_TYPO_REGEX = Regex("""(点\s*[一三])可""")
        private val SEPARATOR_TYPO_CLOCK_REGEX = Regex("""(?<!\d)(\d{1,2})([;；。])([0-5]\d)(?!\d|\s*[号日月年周天])""")
        private val DOT_TIME_CANDIDATE_REGEX = Regex("""(?<![\d.])(\d{1,2})\.(\d{2})(?![\d.])(?!\s*(?:小时|分钟|秒|元|块|毛|角|折|倍|斤|克|千克|公斤|kg|g|mg|cm|mm|km|GB|MB|KB|TB|万|亿|%|％|℃|度|米|岁|级|积分|人次|券))""", RegexOption.IGNORE_CASE)
        private val DOT_PERIOD_PREFIX_REGEX = Regex("""(?:凌晨|明早|今早|明晨|今晨|早上|清晨|上午|中午|午间|下午|午后|傍晚|黄昏|今晚|明晚|今夜|明夜|晚上|夜里|早|晚)\s*$""")

        private val DAILY_REPEAT_REGEX = Regex("""每\s*[天日]""")
        private val WEEKLY_REPEAT_REGEX = Regex("""每\s*(?:个?(?:星期|礼拜)|周)\s*[一二三四五六日天1-7]?""")
        private val MONTHLY_REPEAT_REGEX = Regex("""每\s*个?月\s*(?:\d{1,2}\s*[日号]?|底)?""")

        private val COMPOUND_HALF_HOUR_OFFSET_REGEX = Regex("""(?<![\d.])(\d+|一|两|二|三|四|五|六)\s*个?半\s*小时\s*(后|以?内|之内)""")
        private val QUARTER_OR_HALFDAY_OFFSET_REGEX = Regex("""(?<![\d.])(一刻钟|三刻钟|半天)\s*(后|以?内|之内)""")
        private val RELATIVE_OFFSET_REGEX = Regex("""(?<![\d.])(\d+|半|一|两|二|三|四|五|十)\s*(分钟|分|小时|个小时)\s*(后|以?内|之内)""")

        private val RELATIVE_DAYS_AFTER_REGEX = Regex("""(?<![\d.])(\d+|一|两|二|三|四|五|六|七|八|九|十|十一|十二|十五|二十|三十)\s*[天日]\s*(后|以?内|之内)""")
        private val RELATIVE_WEEKS_AFTER_REGEX = Regex("""(?<![\d.])(\d+|一|两|二|三|四|五|六)\s*(?:个?(?:星期|礼拜)|周)\s*(后|以?内|之内)""")
        private val HALF_MONTH_AFTER_REGEX = Regex("""半\s*个?月\s*(后|以?内|之内)""")
        private val RELATIVE_MONTHS_AFTER_REGEX = Regex("""(?<![\d.])(\d+|一|两|二|三|四|五|六)\s*个月\s*(后|以?内|之内)""")

        private val COMPACT_YYYYMMDD_REGEX = Regex("""(?<!\d)(20\d{2})(0[1-9]|1[0-2])(0[1-9]|[12]\d|3[01])(?!\d)""")
        private val EXPLICIT_CN_DATE_REGEX = Regex(
            """(?:(\d{2,4}|[零〇一二两三四五六七八九]{4})\s*年\s*)?(\d{1,2}|十[一二]?|[一二三四五六七八九])\s*月\s*(?:(\d{1,2})\s*[日号]?|([一二三]?十[一二三四五六七八九]?|廿[一二三四五六七八九]?|[一二三四五六七八九])\s*[日号])""",
        )
        private val SLASH_OR_DASH_DATE_REGEX = Regex("""(?<![\d.])(?:(\d{2,4})[/-])?(\d{1,2})[/-](\d{1,2})(?![\d.])""")
        private val NUMERIC_DATE_REGEX = Regex("""(?<![\d.])(?:(\d{2,4})[./-])?(\d{1,2})[./-](\d{1,2})(?![\d.])(?!\s*(?:小时|分钟|秒|元|块|毛|角|折|倍|斤|克|千克|公斤|kg|g|mg|cm|mm|km|GB|MB|KB|TB|万|亿|%|％|℃|度|米|岁|级|积分|人次|券))""", RegexOption.IGNORE_CASE)

        private val CN_DATE_RANGE_REGEX = Regex("""((?:\d{2,4}\s*年\s*)?(?:\d{1,2}|十[一二]?|[一二三四五六七八九])\s*月\s*(?:\d{1,2}\s*[日号]?|[一二三]?十[一二三四五六七八九]?[日号]|廿[一二三四五六七八九]?[日号]|[一二三四五六七八九][日号]))\s*(?:[-~～至到])\s*((?:(?:\d{2,4}\s*年\s*)?(?:\d{1,2}|十[一二]?|[一二三四五六七八九])\s*月\s*)?(?:\d{1,2}|[一二三]?十[一二三四五六七八九]?|廿[一二三四五六七八九]?|[一二三四五六七八九])\s*[日号])""")
        private val NUMERIC_DATE_RANGE_REGEX = Regex("""((?:\d{2,4}[./-])?\d{1,2}[./-]\d{1,2})\s*(?:[-~～至到])\s*((?:\d{2,4}[./-])?\d{1,2}[./-]\d{1,2})""")
        private val RELATIVE_OR_WEEKDAY_RANGE_REGEX = Regex("""(今天|明天|后天|大后天|(?:每|下下|下个?|本|这)?(?:星期|周|礼拜)[一二三四五六日天1-7])\s*(?:[-~～至到])\s*(今天|明天|后天|大后天|(?:每|下下|下个?|本|这)?(?:星期|周|礼拜)[一二三四五六日天1-7]|周末)""")

        private val NEXT_MONTH_END_REGEX = Regex("""下\s*个?\s*月\s*[底末]""")
        private val THIS_MONTH_END_REGEX = Regex("""(?:每|本|这\s*个)?\s*月\s*[底末]""")
        private val NEXT_MONTH_START_REGEX = Regex("""下\s*个?\s*月\s*初""")
        private val THIS_MONTH_START_REGEX = Regex("""(?:本|这\s*个)?\s*月\s*初""")
        private val MONTH_MID_REGEX = Regex("""(?:下\s*个?|本|这\s*个)?\s*月\s*[中旬]""")
        private val YEAR_END_REGEX = Regex("""(?:今|本)?\s*年\s*[底末]""")
        private val NEXT_MONTH_DAY_REGEX = Regex("""下\s*个?\s*月\s*(\d{1,2}|[一二三]?十[一二三四五六七八九]?|廿[一二三四五六七八九]?|[一二三四五六七八九])\s*[日号]?""")
        private val THIS_MONTH_DAY_REGEX = Regex("""(?:本|这\s*个|今)\s*月\s*(\d{1,2}|[一二三]?十[一二三四五六七八九]?|廿[一二三四五六七八九]?|[一二三四五六七八九])\s*[日号]""")
        private val MONTH_DAY_ONLY_REGEX = Regex("""(?:每\s*个?\s*月\s*)?(\d{1,2}|[一二三]?十[一二三四五六七八九]?|廿[一二三四五六七八九]?|[一二三四五六七八九])\s*[日号]""")

        private val RELATIVE_DAY_REGEX = Regex("""(?:大后天|后天|明中午|明天|明日|明早|明晨|明晚|明夜|今中午|今天|今日|今晚|今早|今晨|今夜|本周末|这周末|下周末|周末)""")
        private val WEEKDAY_REGEX = Regex("""(每个?|下下个?|下个?|本|这)?(?:星期|周|礼拜)([一二三四五六日天1-7])""")
        private val IMPLICIT_WEEK_REGEX = Regex("""(下下|下|本|这)\s*个?(?:星期|礼拜|周)(?![一二三四五六日天1-7末后])(?:\s*(之?内|以内))?""")
        private val IMPLICIT_NEXT_MONTH_REGEX = Regex("""下\s*个?\s*月(?![底末初中\d一二三四五六七八九十廿后内])""")
        private val ENGLISH_DAY_REGEX = Regex("""\b(tomorrow|today|tonight|(?:next\s+)?(mon(?:day)?|tue(?:sday)?|wed(?:nesday)?|thu(?:rsday)?|fri(?:day)?|sat(?:urday)?|sun(?:day)?))\b""", RegexOption.IGNORE_CASE)

        private val PERIOD_REGEX = Regex("""(?:凌晨|明早|今早|明晨|今晨|早上|清晨|上午|中午|午间|下午|午后|傍晚|黄昏|今晚|明晚|今夜|明夜|晚上|夜里|夜晚|半夜|午夜|(?<!最|早|迟|太)晚(?!上|间|点|餐|饭)|(?<!尽|迟|今|明)早(?!点|晚|餐|饭))""")
        private val PERIOD_REQUIRES_CONTEXT = Regex("""^(?:晚|早)$""")
        private val PERIOD_BARE_HOUR_REGEX = Regex("""(早|明早|今早|晚|今晚|明晚|下午|上午|中午|凌晨)\s*(\d{1,2}|[一二两三四五六七八九十]|十一|十二)(?!点|时|:|：|\.|/|月|号|日|天|年|个|次|元|块|分|秒|\d)""")

        private val CLOCK_ITEM_PATTERN = """(?:(?:凌晨|早上|清晨|上午|中午|午间|下午|午后|傍晚|黄昏|今晚|明晚|晚上|夜里|早|晚)\s*)?(?:\d{1,2}[:：]\d{2}|(?:\d{1,2}|[零〇一二两三四五六七八九十廿]{1,3})[点时](?:半|一刻|三刻|\d{1,2}分?|[零〇一二三四五六七八九十廿]{1,3}分?)?|\d{1,2}(?:[:：]\d{2})?\s*(?:am|pm|a\.m\.|p\.m\.))"""
        private val CLOCK_RANGE_REGEX = Regex("""($CLOCK_ITEM_PATTERN)\s*(?:[-~～至到])\s*($CLOCK_ITEM_PATTERN)""", RegexOption.IGNORE_CASE)
        private val COLON_TIME_REGEX = Regex("""(?<!\d)(\d{1,2})[:：](\d{2})(?!\d)""")
        private val ENGLISH_CLOCK_REGEX = Regex("""(?<!\d)(\d{1,2})(?::(\d{2}))?\s*(am|pm|a\.m\.|p\.m\.)\b""", RegexOption.IGNORE_CASE)
        private val DIAN_TIME_REGEX = Regex("""(?<![\d.])(\d{1,2}|[零〇一二两三四五六七八九十廿]{1,3})[点时](?:(半|一刻|三刻|\d{1,2}|[零〇一二三四五六七八九十廿]{1,3})分?)?""")
    }
}
