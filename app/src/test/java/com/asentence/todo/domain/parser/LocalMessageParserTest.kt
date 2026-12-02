package com.asentence.todo.domain.parser

import com.asentence.todo.data.local.CategoryEntity
import com.asentence.todo.data.model.CategoryColorToken
import com.asentence.todo.data.model.RepeatRule
import com.asentence.todo.data.prefs.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class LocalMessageParserTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    // Fixed instant: Saturday, 2026-11-28 14:00:00 Asia/Shanghai
    private val fixedInstant = LocalDateTime.of(2026, 11, 28, 14, 0).atZone(zone).toInstant()
    private val parser = LocalMessageParser(Clock.fixed(fixedInstant, zone))

    private val categories = listOf(
        CategoryEntity(
            id = 1L,
            name = "群任务",
            colorToken = CategoryColorToken.CYAN_INDIGO.name,
            keywordsCsv = "通知,群,接龙,填表,问卷,@所有人",
            sortOrder = 0,
            isDefault = true,
        ),
        CategoryEntity(
            id = 2L,
            name = "课程",
            colorToken = CategoryColorToken.AMBER_CORAL.name,
            keywordsCsv = "课程,作业,实验,高数,报告,学习通,考试",
            sortOrder = 1,
            isDefault = true,
        ),
        CategoryEntity(
            id = 3L,
            name = "个人",
            colorToken = CategoryColorToken.EMERALD_TEAL.name,
            keywordsCsv = "快递,预约,买",
            sortOrder = 2,
            isDefault = true,
        ),
    )

    @Test
    fun parsesGroupCourseDeadlineWithUrl() {
        val msg = "【通知】请各位同学于12月4日晚20:00前提交实验报告至学习通 https://mooc1.chaoxing.com/work/123 @所有人"
        val result = parser.parse(msg, categories, AppSettings.DEFAULT_STRONG_KEYWORDS)

        assertTrue(result.isDeadline)
        assertNotNull(result.detectedTriggerAtMillis)
        val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(result.detectedTriggerAtMillis!!), zone)
        assertEquals(2026, dt.year)
        assertEquals(12, dt.monthValue)
        assertEquals(4, dt.dayOfMonth)
        assertEquals(20, dt.hour)
        assertEquals(0, dt.minute)

        assertEquals(2L, result.suggestedCategoryId)
        assertEquals(1, result.extractedLinks.size)
        assertEquals("学习通", result.extractedLinks.first().label)
        assertFalse(result.suggestedTitle.contains("【通知】"))
        assertFalse(result.suggestedTitle.contains("@所有人"))
    }

    @Test
    fun parsesRelativeHourOffsetAndStrongAlarmKeyword() {
        val msg = "2小时后抢课，记得提前登录教务系统！"
        val result = parser.parse(msg, categories, AppSettings.DEFAULT_STRONG_KEYWORDS)

        assertNotNull(result.detectedTriggerAtMillis)
        val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(result.detectedTriggerAtMillis!!), zone)
        assertEquals(16, dt.hour)
        assertEquals(0, dt.minute)
        assertTrue(result.suggestStrongAlarm)
        assertFalse(result.isDeadline)
    }

    @Test
    fun parsesTomorrowAfternoonTime() {
        val msg = "明天下午3点半实验室开组会"
        val result = parser.parse(msg, categories, AppSettings.DEFAULT_STRONG_KEYWORDS)

        assertNotNull(result.detectedTriggerAtMillis)
        val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(result.detectedTriggerAtMillis!!), zone)
        assertEquals(29, dt.dayOfMonth)
        assertEquals(15, dt.hour)
        assertEquals(30, dt.minute)
    }

    @Test
    fun parsesNextWeekdayEarlyEightAndLinkLabel() {
        val msg = "下周三早八高数考试并填表 https://www.wjx.cn/vm/abc.aspx"
        val result = parser.parse(msg, categories, AppSettings.DEFAULT_STRONG_KEYWORDS)

        assertNotNull(result.detectedTriggerAtMillis)
        val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(result.detectedTriggerAtMillis!!), zone)
        // Nov 28 2026 is Saturday; next week's Wednesday is Dec 2 2026
        assertEquals(12, dt.monthValue)
        assertEquals(2, dt.dayOfMonth)
        assertEquals(8, dt.hour)
        assertEquals(0, dt.minute)
        assertTrue(result.suggestStrongAlarm)
        assertEquals("问卷星", result.extractedLinks.first().label)
    }

    @Test
    fun parsesRepeatDailyWeeklyAndMonthlyRules() {
        val daily = parser.parse("每天早8点吃维生素", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        assertEquals(RepeatRule.DAILY, daily.repeatRule)
        assertNotNull(daily.detectedTriggerAtMillis)
        val dailyDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(daily.detectedTriggerAtMillis!!), zone)
        assertEquals(29, dailyDt.dayOfMonth)
        assertEquals(8, dailyDt.hour)

        val weekly = parser.parse("每周三交实验周报", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        assertEquals(RepeatRule.WEEKLY, weekly.repeatRule)
        val weeklyDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(weekly.detectedTriggerAtMillis!!), zone)
        assertEquals(12, weeklyDt.monthValue)
        assertEquals(2, weeklyDt.dayOfMonth)

        val monthly = parser.parse("每月15号交房租", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        assertEquals(RepeatRule.MONTHLY, monthly.repeatRule)
        val monthlyDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(monthly.detectedTriggerAtMillis!!), zone)
        assertEquals(12, monthlyDt.monthValue)
        assertEquals(15, monthlyDt.dayOfMonth)
    }

    @Test
    fun parsesExtendedChineseDateExpressions() {
        val threeDays = parser.parse("3天后下午4点体检", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val threeDaysDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(threeDays.detectedTriggerAtMillis!!), zone)
        assertEquals(12, threeDaysDt.monthValue)
        assertEquals(1, threeDaysDt.dayOfMonth)
        assertEquals(16, threeDaysDt.hour)

        val monthEnd = parser.parse("月底前提交报销单", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val monthEndDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(monthEnd.detectedTriggerAtMillis!!), zone)
        assertEquals(11, monthEndDt.monthValue)
        assertEquals(30, monthEndDt.dayOfMonth)
        assertEquals(20, monthEndDt.hour)
        assertTrue(monthEnd.isDeadline)

        val nextMonthDay = parser.parse("下个月5号还信用卡", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val nextMonthDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(nextMonthDay.detectedTriggerAtMillis!!), zone)
        assertEquals(12, nextMonthDt.monthValue)
        assertEquals(5, nextMonthDt.dayOfMonth)

        val todayNoon = parser.parse("今天中午12点半取快递", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val todayNoonDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(todayNoon.detectedTriggerAtMillis!!), zone)
        assertEquals(28, todayNoonDt.dayOfMonth)
        assertEquals(12, todayNoonDt.hour)
        assertEquals(30, todayNoonDt.minute)

        val tomorrowNoon = parser.parse("明中午实验室聚餐", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val tomorrowNoonDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(tomorrowNoon.detectedTriggerAtMillis!!), zone)
        assertEquals(29, tomorrowNoonDt.dayOfMonth)
        assertEquals(12, tomorrowNoonDt.hour)
        assertEquals(0, tomorrowNoonDt.minute)
    }

    @Test
    fun extractsMultipleTimeCandidatesAndMergesCommaDateWithTime() {
        val multi = parser.parse("下周一前交开题报告，下周三上午9点答辩", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        assertEquals(2, multi.candidateTimes.size)
        val c1 = multi.candidateTimes[0]
        val c2 = multi.candidateTimes[1]
        assertTrue(c1.isDeadline)
        assertFalse(c2.isDeadline)
        val dt1 = LocalDateTime.ofInstant(Instant.ofEpochMilli(c1.triggerAtMillis), zone)
        val dt2 = LocalDateTime.ofInstant(Instant.ofEpochMilli(c2.triggerAtMillis), zone)
        assertEquals(30, dt1.dayOfMonth)
        assertEquals(20, dt1.hour)
        assertEquals(2, dt2.dayOfMonth)
        assertEquals(9, dt2.hour)

        val mergedSingle = parser.parse("明天，下午3点前提交反馈", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        assertEquals(1, mergedSingle.candidateTimes.size)
        val mergedDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(mergedSingle.detectedTriggerAtMillis!!), zone)
        assertEquals(29, mergedDt.dayOfMonth)
        assertEquals(15, mergedDt.hour)
        assertTrue(mergedSingle.isDeadline)
    }

    @Test
    fun parsesExtendedChineseNumbersAndIgnoresUrlDatesOrNumericNoise() {
        val lateNight = parser.parse("明天二十一点十分提交日志", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        assertNotNull(lateNight.detectedTriggerAtMillis)
        val lateDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(lateNight.detectedTriggerAtMillis!!), zone)
        assertEquals(21, lateDt.hour)
        assertEquals(10, lateDt.minute)

        val twentyFiveMin = parser.parse("明天八点二十五分签到", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val tfDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(twentyFiveMin.detectedTriggerAtMillis!!), zone)
        assertEquals(8, tfDt.hour)
        assertEquals(25, tfDt.minute)

        val zeroFiveMin = parser.parse("明天八点零五分集合", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val zfDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(zeroFiveMin.detectedTriggerAtMillis!!), zone)
        assertEquals(8, zfDt.hour)
        assertEquals(5, zfDt.minute)

        val urlWithDate = parser.parse("查看文档 https://docs.qq.com/form/2026-12-05/12:30", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        assertEquals(null, urlWithDate.detectedTriggerAtMillis)

        val pointsNoise = parser.parse("兑换120点积分，消费1.5小时后券", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        assertEquals(null, pointsNoise.detectedTriggerAtMillis)
    }

    @Test
    fun keepsDistinctTasksSharingSameTimestampAndHandlesSundayNextWeekend() {
        val sameTs = parser.parse("周五20:00前交高数作业，周五20:00前填完问卷", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        assertEquals(2, sameTs.candidateTimes.size)

        // Monthly repeat on today (Nov 28, 14:00) at 09:00 already passed -> Dec 28
        val monthlyPassed = parser.parse("每月28号早9点交房租", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val mDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(monthlyPassed.detectedTriggerAtMillis!!), zone)
        assertEquals(12, mDt.monthValue)
        assertEquals(28, mDt.dayOfMonth)

        // On Sunday 2026-11-29, "下周末" should be Saturday 2026-12-05 (not Dec 12)
        val sundayInstant = LocalDateTime.of(2026, 11, 29, 10, 0).atZone(zone).toInstant()
        val sundayParser = LocalMessageParser(Clock.fixed(sundayInstant, zone))
        val nextWeekend = sundayParser.parse("下周末大扫除", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val nwDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(nextWeekend.detectedTriggerAtMillis!!), zone)
        assertEquals(12, nwDt.monthValue)
        assertEquals(5, nwDt.dayOfMonth)
    }

    @Test
    fun correctsCommonTyposAndDotClockTimesWithoutBreakingDates() {
        val typo = parser.parse("明夫下午3典拌前交高数报告", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        assertNotNull(typo.detectedTriggerAtMillis)
        assertTrue(typo.wasAutoCorrected)
        assertTrue(typo.isDeadline)
        val typoDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(typo.detectedTriggerAtMillis!!), zone)
        assertEquals(29, typoDt.dayOfMonth)
        assertEquals(15, typoDt.hour)
        assertEquals(30, typoDt.minute)
        assertEquals("明夫下午3典拌前交高数报告", typo.suggestedTitle)

        val dotTime = parser.parse("明早8.30实验室组会", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        assertTrue(dotTime.wasAutoCorrected)
        val dotDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(dotTime.detectedTriggerAtMillis!!), zone)
        assertEquals(29, dotDt.dayOfMonth)
        assertEquals(8, dotDt.hour)
        assertEquals(30, dotDt.minute)

        val semiColonTime = parser.parse("明天19；45提交作业", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        assertTrue(semiColonTime.wasAutoCorrected)
        val semiDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(semiColonTime.detectedTriggerAtMillis!!), zone)
        assertEquals(19, semiDt.hour)
        assertEquals(45, semiDt.minute)

        val dotDate = parser.parse("12.15交毕业论文初稿", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val dotDateDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(dotDate.detectedTriggerAtMillis!!), zone)
        assertEquals(12, dotDateDt.monthValue)
        assertEquals(15, dotDateDt.dayOfMonth)

        val dotDateShort = parser.parse("12.5填报信息", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val dotShortDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(dotDateShort.detectedTriggerAtMillis!!), zone)
        assertEquals(12, dotShortDt.monthValue)
        assertEquals(5, dotShortDt.dayOfMonth)
    }

    @Test
    fun parsesMidnightBarePeriodChineseDatesAndExpandedDeadlines() {
        val midnightColon = parser.parse("明天24:00前提交实验报告", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val mDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(midnightColon.detectedTriggerAtMillis!!), zone)
        assertEquals(29, mDt.dayOfMonth)
        assertEquals(23, mDt.hour)
        assertEquals(59, mDt.minute)
        assertTrue(midnightColon.isDeadline)

        val tonightTwelve = parser.parse("今晚12点交高数作业", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val tDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(tonightTwelve.detectedTriggerAtMillis!!), zone)
        assertEquals(28, tDt.dayOfMonth)
        assertEquals(23, tDt.hour)
        assertEquals(59, tDt.minute)

        val bareHour = parser.parse("明晚8实验室打卡", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val bDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(bareHour.detectedTriggerAtMillis!!), zone)
        assertEquals(29, bDt.dayOfMonth)
        assertEquals(20, bDt.hour)
        assertEquals(0, bDt.minute)

        val cnDate = parser.parse("十二月五号交实验报告", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val cnDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(cnDate.detectedTriggerAtMillis!!), zone)
        assertEquals(12, cnDt.monthValue)
        assertEquals(5, cnDt.dayOfMonth)

        val compactDate = parser.parse("20261210答辩", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val cmpDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(compactDate.detectedTriggerAtMillis!!), zone)
        assertEquals(2026, cmpDt.year)
        assertEquals(12, cmpDt.monthValue)
        assertEquals(10, cmpDt.dayOfMonth)

        val twoDigitYear = parser.parse("26年12月8日提交", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val tdyDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(twoDigitYear.detectedTriggerAtMillis!!), zone)
        assertEquals(2026, tdyDt.year)
        assertEquals(12, tdyDt.monthValue)
        assertEquals(8, tdyDt.dayOfMonth)

        val fridayBefore = parser.parse("周五前搞定PPT", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        assertTrue(fridayBefore.isDeadline)
        val fbDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(fridayBefore.detectedTriggerAtMillis!!), zone)
        assertEquals(12, fbDt.monthValue)
        assertEquals(4, fbDt.dayOfMonth)
        assertEquals(20, fbDt.hour)

        val latestWed = parser.parse("最晚周三完成总结", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val lwDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(latestWed.detectedTriggerAtMillis!!), zone)
        assertTrue(latestWed.isDeadline)
        assertEquals(20, lwDt.hour)

        val clampFeb = parser.parse("2月30号提交", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        assertTrue(clampFeb.wasAutoCorrected)
        val cfDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(clampFeb.detectedTriggerAtMillis!!), zone)
        assertEquals(2, cfDt.monthValue)
        assertEquals(28, cfDt.dayOfMonth)
    }

    @Test
    fun parsesRangesRelativeWeeksAndSmartPastTimePromotion() {
        val ddlRange = parser.parse("12月1日至12月5日填报问卷", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val drDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(ddlRange.detectedTriggerAtMillis!!), zone)
        assertEquals(12, drDt.monthValue)
        assertEquals(5, drDt.dayOfMonth)

        val eventRange = parser.parse("明天14:00-16:00实验室开会", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val erDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(eventRange.detectedTriggerAtMillis!!), zone)
        assertEquals(29, erDt.dayOfMonth)
        assertEquals(14, erDt.hour)
        assertEquals(0, erDt.minute)

        val ddlClockRange = parser.parse("明天下午2点到4点前提交代码", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val dcrDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(ddlClockRange.detectedTriggerAtMillis!!), zone)
        assertEquals(29, dcrDt.dayOfMonth)
        assertEquals(16, dcrDt.hour)
        assertTrue(ddlClockRange.isDeadline)

        val twoWeeksWithin = parser.parse("两周内完成大作业", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        assertTrue(twoWeeksWithin.isDeadline)
        val twDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(twoWeeksWithin.detectedTriggerAtMillis!!), zone)
        assertEquals(12, twDt.monthValue)
        assertEquals(12, twDt.dayOfMonth)

        val halfMonth = parser.parse("半个月后检查进度", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val hmDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(halfMonth.detectedTriggerAtMillis!!), zone)
        assertEquals(12, hmDt.monthValue)
        assertEquals(13, hmDt.dayOfMonth)

        val oneAndHalfHours = parser.parse("1个半小时后答辩", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val ohDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(oneAndHalfHours.detectedTriggerAtMillis!!), zone)
        assertEquals(15, ohDt.hour)
        assertEquals(30, ohDt.minute)

        // At 14:00, bare "8点开会" without period promotes 08:00 -> 20:00 today instead of tomorrow 08:00
        val eveningMeeting = parser.parse("8点开会", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val emDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(eveningMeeting.detectedTriggerAtMillis!!), zone)
        assertEquals(28, emDt.dayOfMonth)
        assertEquals(20, emDt.hour)

        // At 10:00, "今天3点交材料" promotes 03:00 -> 15:00 today
        val morningInstant = LocalDateTime.of(2026, 11, 28, 10, 0).atZone(zone).toInstant()
        val morningParser = LocalMessageParser(Clock.fixed(morningInstant, zone))
        val todayThreePm = morningParser.parse("今天3点交材料", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val tpDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(todayThreePm.detectedTriggerAtMillis!!), zone)
        assertEquals(28, tpDt.dayOfMonth)
        assertEquals(15, tpDt.hour)

        // At 14:00, implicit "今天下午写完作业" advances past 14:00 so it doesn't save already overdue
        val todayAfternoon = parser.parse("今天下午写完作业", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val taDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(todayAfternoon.detectedTriggerAtMillis!!), zone)
        assertEquals(28, taDt.dayOfMonth)
        assertTrue(taDt.isAfter(LocalDateTime.of(2026, 11, 28, 14, 0)))

        val englishTomorrow = parser.parse("Submit report tomorrow 8pm", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val enDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(englishTomorrow.detectedTriggerAtMillis!!), zone)
        assertEquals(29, enDt.dayOfMonth)
        assertEquals(20, enDt.hour)
    }
}
