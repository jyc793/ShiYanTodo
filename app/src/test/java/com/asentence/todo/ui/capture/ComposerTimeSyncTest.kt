package com.asentence.todo.ui.capture

import com.asentence.todo.data.local.CategoryEntity
import com.asentence.todo.data.model.CategoryColorToken
import com.asentence.todo.data.prefs.AppSettings
import com.asentence.todo.domain.parser.LocalMessageParser
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId

class ComposerTimeSyncTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    private val fixedInstant = LocalDateTime.of(2026, 11, 28, 14, 0).atZone(zone).toInstant()
    private val parser = LocalMessageParser(Clock.fixed(fixedInstant, zone))
    private val categories = listOf(
        CategoryEntity(
            id = 1L,
            name = "课程",
            colorToken = CategoryColorToken.AMBER_CORAL.name,
            keywordsCsv = "作业,报告",
            sortOrder = 0,
            isDefault = true,
        ),
    )

    @Test
    fun editExistingTaskAppliesNewTimeAndPreservesTimeWhenTweakingNonTimeWords() {
        val oldTitle = "周五交高数作业"
        val oldSig = parsedTimeSignatureOf(parser.parse(oldTitle, categories, AppSettings.DEFAULT_STRONG_KEYWORDS))

        // Tweaking non-time word keeps existing time untouched (e.g. preserving manual override before edit)
        val tweakParsed = parser.parse("周五交线性代数作业", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val tweakDecision = evaluateComposerTimeSync(
            text = "周五交线性代数作业",
            parsed = tweakParsed,
            fromTitleInput = true,
            isEditingExisting = true,
            rawSyncedWithTitle = true,
            forceUnlockTime = false,
            userLockedTime = false,
            lockedAtTimeSignature = null,
            lockedAtTimePhrase = null,
            lastTitleTimeSignature = oldSig,
            lastParsedTitleText = oldTitle,
        )
        assertFalse(tweakDecision.shouldApplyDetectedTime)

        // Changing title time expression updates deadline immediately
        val changedParsed = parser.parse("明天下午3点交高数作业", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val changedDecision = evaluateComposerTimeSync(
            text = "明天下午3点交高数作业",
            parsed = changedParsed,
            fromTitleInput = true,
            isEditingExisting = true,
            rawSyncedWithTitle = true,
            forceUnlockTime = false,
            userLockedTime = false,
            lockedAtTimeSignature = null,
            lockedAtTimePhrase = null,
            lastTitleTimeSignature = oldSig,
            lastParsedTitleText = oldTitle,
        )
        assertTrue(changedDecision.shouldApplyDetectedTime)

        // Deleting time keywords in edit mode keeps existing deadline instead of wiping it
        val strippedParsed = parser.parse("交高数作业", categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val strippedDecision = evaluateComposerTimeSync(
            text = "交高数作业",
            parsed = strippedParsed,
            fromTitleInput = true,
            isEditingExisting = true,
            rawSyncedWithTitle = true,
            forceUnlockTime = false,
            userLockedTime = false,
            lockedAtTimeSignature = null,
            lockedAtTimePhrase = null,
            lastTitleTimeSignature = oldSig,
            lastParsedTitleText = oldTitle,
        )
        assertFalse(strippedDecision.shouldClearTimeWhenEmpty)
    }

    @Test
    fun manualOverrideRespectsBackspacingOldPhraseAndUnlocksOnNewTimePhrase() {
        val initialTitle = "明天下午3点交实验"
        val initialParsed = parser.parse(initialTitle, categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val initialSig = parsedTimeSignatureOf(initialParsed)

        // User backspaces "3点" out of the already-overridden title -> stays locked
        val backspacedText = "明天下午交实验"
        val backspacedParsed = parser.parse(backspacedText, categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val backspaceDecision = evaluateComposerTimeSync(
            text = backspacedText,
            parsed = backspacedParsed,
            fromTitleInput = true,
            isEditingExisting = false,
            rawSyncedWithTitle = true,
            forceUnlockTime = false,
            userLockedTime = true,
            lockedAtTimeSignature = initialSig,
            lockedAtTimePhrase = initialParsed.matchedTimePhrase,
            lastTitleTimeSignature = initialSig,
            lastParsedTitleText = initialTitle,
        )
        assertTrue(backspaceDecision.nextUserLockedTime)
        assertFalse(backspaceDecision.shouldApplyDetectedTime)

        // User replaces time with "下周三交实验" -> unlocks and applies new time
        val replacedText = "下周三交实验"
        val replacedParsed = parser.parse(replacedText, categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val replaceDecision = evaluateComposerTimeSync(
            text = replacedText,
            parsed = replacedParsed,
            fromTitleInput = true,
            isEditingExisting = false,
            rawSyncedWithTitle = true,
            forceUnlockTime = false,
            userLockedTime = true,
            lockedAtTimeSignature = initialSig,
            lockedAtTimePhrase = initialParsed.matchedTimePhrase,
            lastTitleTimeSignature = initialSig,
            lastParsedTitleText = initialTitle,
        )
        assertFalse(replaceDecision.nextUserLockedTime)
        assertNull(replaceDecision.nextLockedAtTimeSignature)
        assertTrue(replaceDecision.shouldApplyDetectedTime)
    }

    @Test
    fun clipboardPrefillPreservesTimeWhenTweakingShortTitleAndUpdatesOnTimeEdit() {
        val clipTitle = "通知：下周三开组会"
        val clipParsed = parser.parse(clipTitle, categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val clipSig = parsedTimeSignatureOf(clipParsed)

        // Shortening non-time words while long rawText already exists does not clobber raw deadline
        val editNonTime = "下周三开组会（带电脑）"
        val editNonTimeParsed = parser.parse(editNonTime, categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val keepDecision = evaluateComposerTimeSync(
            text = editNonTime,
            parsed = editNonTimeParsed,
            fromTitleInput = true,
            isEditingExisting = false,
            rawSyncedWithTitle = false,
            forceUnlockTime = false,
            userLockedTime = false,
            lockedAtTimeSignature = null,
            lockedAtTimePhrase = null,
            lastTitleTimeSignature = clipSig,
            lastParsedTitleText = clipTitle,
        )
        assertFalse(keepDecision.shouldApplyDetectedTime)

        // Modifying the time inside title explicitly overrides with the new time
        val newTimeText = "明天晚8点开组会"
        val newTimeParsed = parser.parse(newTimeText, categories, AppSettings.DEFAULT_STRONG_KEYWORDS)
        val updateDecision = evaluateComposerTimeSync(
            text = newTimeText,
            parsed = newTimeParsed,
            fromTitleInput = true,
            isEditingExisting = false,
            rawSyncedWithTitle = false,
            forceUnlockTime = false,
            userLockedTime = false,
            lockedAtTimeSignature = null,
            lockedAtTimePhrase = null,
            lastTitleTimeSignature = clipSig,
            lastParsedTitleText = editNonTime,
        )
        assertTrue(updateDecision.shouldApplyDetectedTime)
    }
}
