package com.asentence.todo.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider as DayNightColorProvider
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.asentence.todo.ASentenceApplication
import com.asentence.todo.R
import com.asentence.todo.data.local.TaskWithDetails
import com.asentence.todo.data.model.AppThemeMode
import com.asentence.todo.data.model.CategoryColorToken
import com.asentence.todo.data.model.RepeatRule
import com.asentence.todo.domain.time.CountdownFormatter
import com.asentence.todo.domain.time.TaskTimeBucket
import com.asentence.todo.domain.time.UrgencyTier
import com.asentence.todo.reminder.NotificationHelper
import com.asentence.todo.ui.capture.QuickCaptureActivity
import com.asentence.todo.ui.confirm.TaskConfirmActionActivity
import com.asentence.todo.ui.main.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow

class CountdownWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CountdownGlanceWidget()
}

private enum class WidgetLayoutMode {
    STRIP,
    COMPACT,
    STANDARD,
    WIDE_TWO_COL,
}

private class WidgetThemeTokens(val mode: AppThemeMode) {

    fun pick(light: Color, dark: Color): ColorProvider = when (mode) {
        AppThemeMode.LIGHT -> ColorProvider(light)
        AppThemeMode.DARK -> ColorProvider(dark)
        AppThemeMode.SYSTEM -> DayNightColorProvider(day = light, night = dark)
    }

    val containerBgRes: Int = when (mode) {
        AppThemeMode.LIGHT -> R.drawable.widget_bg_light
        AppThemeMode.DARK -> R.drawable.widget_bg_dark
        AppThemeMode.SYSTEM -> R.drawable.widget_bg_auto
    }

    fun cardBgRes(tier: UrgencyTier): Int = when (mode) {
        AppThemeMode.LIGHT -> when (tier) {
            UrgencyTier.OVERDUE -> R.drawable.widget_card_overdue_light
            UrgencyTier.CRITICAL -> R.drawable.widget_card_critical_light
            UrgencyTier.SOON -> R.drawable.widget_card_soon_light
            UrgencyTier.UPCOMING -> R.drawable.widget_card_upcoming_light
            UrgencyTier.UNSCHEDULED -> R.drawable.widget_card_unscheduled_light
        }
        AppThemeMode.DARK -> when (tier) {
            UrgencyTier.OVERDUE -> R.drawable.widget_card_overdue_dark
            UrgencyTier.CRITICAL -> R.drawable.widget_card_critical_dark
            UrgencyTier.SOON -> R.drawable.widget_card_soon_dark
            UrgencyTier.UPCOMING -> R.drawable.widget_card_upcoming_dark
            UrgencyTier.UNSCHEDULED -> R.drawable.widget_card_unscheduled_dark
        }
        AppThemeMode.SYSTEM -> when (tier) {
            UrgencyTier.OVERDUE -> R.drawable.widget_card_overdue_auto
            UrgencyTier.CRITICAL -> R.drawable.widget_card_critical_auto
            UrgencyTier.SOON -> R.drawable.widget_card_soon_auto
            UrgencyTier.UPCOMING -> R.drawable.widget_card_upcoming_auto
            UrgencyTier.UNSCHEDULED -> R.drawable.widget_card_unscheduled_auto
        }
    }

    fun bucketCardBgRes(bucket: TaskTimeBucket): Int = when (mode) {
        AppThemeMode.LIGHT -> when (bucket) {
            TaskTimeBucket.OVERDUE -> R.drawable.widget_card_overdue_light
            TaskTimeBucket.UNDER_1_DAY -> R.drawable.widget_card_under1d_light
            TaskTimeBucket.WITHIN_3_DAYS -> R.drawable.widget_card_within3d_light
            TaskTimeBucket.WITHIN_1_WEEK -> R.drawable.widget_card_soon_light
            TaskTimeBucket.WITHIN_2_WEEKS -> R.drawable.widget_card_within2w_light
            TaskTimeBucket.WITHIN_1_MONTH -> R.drawable.widget_card_upcoming_light
            TaskTimeBucket.OVER_1_MONTH, TaskTimeBucket.UNSCHEDULED -> R.drawable.widget_card_unscheduled_light
        }
        AppThemeMode.DARK -> when (bucket) {
            TaskTimeBucket.OVERDUE -> R.drawable.widget_card_overdue_dark
            TaskTimeBucket.UNDER_1_DAY -> R.drawable.widget_card_under1d_dark
            TaskTimeBucket.WITHIN_3_DAYS -> R.drawable.widget_card_within3d_dark
            TaskTimeBucket.WITHIN_1_WEEK -> R.drawable.widget_card_soon_dark
            TaskTimeBucket.WITHIN_2_WEEKS -> R.drawable.widget_card_within2w_dark
            TaskTimeBucket.WITHIN_1_MONTH -> R.drawable.widget_card_upcoming_dark
            TaskTimeBucket.OVER_1_MONTH, TaskTimeBucket.UNSCHEDULED -> R.drawable.widget_card_unscheduled_dark
        }
        AppThemeMode.SYSTEM -> when (bucket) {
            TaskTimeBucket.OVERDUE -> R.drawable.widget_card_overdue_auto
            TaskTimeBucket.UNDER_1_DAY -> R.drawable.widget_card_under1d_auto
            TaskTimeBucket.WITHIN_3_DAYS -> R.drawable.widget_card_within3d_auto
            TaskTimeBucket.WITHIN_1_WEEK -> R.drawable.widget_card_soon_auto
            TaskTimeBucket.WITHIN_2_WEEKS -> R.drawable.widget_card_within2w_auto
            TaskTimeBucket.WITHIN_1_MONTH -> R.drawable.widget_card_upcoming_auto
            TaskTimeBucket.OVER_1_MONTH, TaskTimeBucket.UNSCHEDULED -> R.drawable.widget_card_unscheduled_auto
        }
    }

    val title = pick(Color(0xFF0F172A), Color(0xFFF8FAFC))
    val secondary = pick(Color(0xFF334155), Color(0xFFCBD5E1))
    val muted = pick(Color(0xFF475569), Color(0xFFA3B3C6))
    val accentPrimary = pick(Color(0xFF0284C7), Color(0xFF38BDF8))
    val accentSecondary = pick(Color(0xFF6366F1), Color(0xFFA78BFA))
    val ringCenter = pick(Color(0xFFFFFFFF), Color(0xFF0F172C))
    val chipSurface = pick(Color(0x160F172A), Color(0x26FFFFFF))
    val overduePillBg = pick(Color(0x22E11D48), Color(0x36FB7185))
    val overdueText = pick(Color(0xFFE11D48), Color(0xFFFB7185))
    val under1dPillBg = pick(Color(0x24EA580C), Color(0x38FF5E3A))
    val under1dText = pick(Color(0xFFEA580C), Color(0xFFFF9F1C))
    val under1dAccent = pick(Color(0xFFE11D48), Color(0xFFFF5E3A))
    val todayPillBg = pick(Color(0x1E0284C7), Color(0x2C38BDF8))

    fun bucketColor(bucket: TaskTimeBucket): ColorProvider = when (bucket) {
        TaskTimeBucket.OVERDUE -> pick(Color(0xFFE11D48), Color(0xFFFB7185))
        TaskTimeBucket.UNDER_1_DAY -> pick(Color(0xFFEA580C), Color(0xFFFF9F1C))
        TaskTimeBucket.WITHIN_3_DAYS -> pick(Color(0xFFD97706), Color(0xFFFBBF24))
        TaskTimeBucket.WITHIN_1_WEEK -> pick(Color(0xFF0284C7), Color(0xFF38BDF8))
        TaskTimeBucket.WITHIN_2_WEEKS -> pick(Color(0xFF6366F1), Color(0xFFA78BFA))
        TaskTimeBucket.WITHIN_1_MONTH -> pick(Color(0xFF059669), Color(0xFF34D399))
        TaskTimeBucket.OVER_1_MONTH -> pick(Color(0xFF475569), Color(0xFF94A3B8))
        TaskTimeBucket.UNSCHEDULED -> pick(Color(0xFF64748B), Color(0xFF64748B))
    }

    fun bucketPillBg(bucket: TaskTimeBucket): ColorProvider = when (bucket) {
        TaskTimeBucket.OVERDUE -> pick(Color(0x20E11D48), Color(0x30FB7185))
        TaskTimeBucket.UNDER_1_DAY -> pick(Color(0x24EA580C), Color(0x34FF5E3A))
        TaskTimeBucket.WITHIN_3_DAYS -> pick(Color(0x1ED97706), Color(0x2CF59E0B))
        TaskTimeBucket.WITHIN_1_WEEK -> pick(Color(0x1A0284C7), Color(0x2838BDF8))
        TaskTimeBucket.WITHIN_2_WEEKS -> pick(Color(0x1A6366F1), Color(0x28A78BFA))
        TaskTimeBucket.WITHIN_1_MONTH -> pick(Color(0x1A059669), Color(0x2634D399))
        TaskTimeBucket.OVER_1_MONTH, TaskTimeBucket.UNSCHEDULED -> pick(Color(0x1664748B), Color(0x2294A3B8))
    }

    fun tierColor(tier: UrgencyTier): ColorProvider = when (tier) {
        UrgencyTier.OVERDUE -> pick(Color(0xFFE11D48), Color(0xFFFB7185))
        UrgencyTier.CRITICAL -> pick(Color(0xFFD97706), Color(0xFFFBBF24))
        UrgencyTier.SOON -> pick(Color(0xFF0284C7), Color(0xFF38BDF8))
        UrgencyTier.UPCOMING -> pick(Color(0xFF059669), Color(0xFF34D399))
        UrgencyTier.UNSCHEDULED -> pick(Color(0xFF475569), Color(0xFF94A3B8))
    }

    fun tierPillBg(tier: UrgencyTier): ColorProvider = when (tier) {
        UrgencyTier.OVERDUE -> pick(Color(0x20E11D48), Color(0x30FB7185))
        UrgencyTier.CRITICAL -> pick(Color(0x1ED97706), Color(0x2CF59E0B))
        UrgencyTier.SOON -> pick(Color(0x1A0284C7), Color(0x2838BDF8))
        UrgencyTier.UPCOMING -> pick(Color(0x1A059669), Color(0x2634D399))
        UrgencyTier.UNSCHEDULED -> pick(Color(0x1664748B), Color(0x2294A3B8))
    }

    fun categoryColor(tokenName: String?, fallback: ColorProvider): ColorProvider {
        if (tokenName.isNullOrBlank()) return fallback
        return when (runCatching { CategoryColorToken.valueOf(tokenName) }.getOrNull()) {
            CategoryColorToken.CYAN_INDIGO -> pick(Color(0xFF0284C7), Color(0xFF38BDF8))
            CategoryColorToken.AMBER_CORAL -> pick(Color(0xFFD97706), Color(0xFFFBBF24))
            CategoryColorToken.EMERALD_TEAL -> pick(Color(0xFF059669), Color(0xFF34D399))
            CategoryColorToken.VIOLET_ROSE -> pick(Color(0xFF9333EA), Color(0xFFC084FC))
            CategoryColorToken.SKY_MINT -> pick(Color(0xFF2563EB), Color(0xFF60A5FA))
            null -> fallback
        }
    }
}

class CountdownGlanceWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override fun onCompositionError(
        context: Context,
        glanceId: GlanceId,
        appWidgetId: Int,
        throwable: Throwable,
    ) {
        val fallback = RemoteViews(context.packageName, R.layout.widget_error_fallback)
        AppWidgetManager.getInstance(context).updateAppWidget(appWidgetId, fallback)
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as ASentenceApplication
        app.container.repository.ensureSeedCategories()
        val initialNow = System.currentTimeMillis()
        val initialTasks = CountdownFormatter.sortActiveTasks(
            app.container.repository.getActiveTasksOnce(),
            nowMillis = initialNow,
        )
        val initialSettings = app.container.prefs.getSettings()

        provideContent {
            val tasks by app.container.repository.observeActiveTasksSorted()
                .collectAsState(initial = initialTasks)
            val settings by app.container.prefs.settingsFlow
                .collectAsState(initial = initialSettings)
            val surfaceTick by surfaceTickFlow.collectAsState()
            val prefs = currentState<Preferences>()
            val refreshTick = prefs[REFRESH_TICK_KEY] ?: 0L
            val nowMillis = remember(tasks, settings, refreshTick, surfaceTick) {
                maxOf(System.currentTimeMillis(), refreshTick, surfaceTick)
            }

            WidgetContent(
                context = context,
                tasks = tasks,
                themeMode = settings.themeMode,
                nowMillis = nowMillis,
            )
        }
    }

    @Composable
    private fun WidgetContent(
        context: Context,
        tasks: List<TaskWithDetails>,
        themeMode: AppThemeMode,
        nowMillis: Long,
    ) {
        val size = LocalSize.current
        val layoutMode = when {
            size.height < 95.dp -> WidgetLayoutMode.STRIP
            size.width < 200.dp -> WidgetLayoutMode.COMPACT
            size.width >= 420.dp && size.height >= 115.dp -> WidgetLayoutMode.WIDE_TWO_COL
            else -> WidgetLayoutMode.STANDARD
        }

        val theme = remember(themeMode) { WidgetThemeTokens(themeMode) }
        val buckets = remember(tasks, nowMillis) {
            CountdownFormatter.groupActiveTasksByBucket(tasks, nowMillis)
        }
        val overdueCount = buckets.firstOrNull { it.bucket == TaskTimeBucket.OVERDUE }?.items?.size ?: 0
        val under1dCount = buckets.firstOrNull { it.bucket == TaskTimeBucket.UNDER_1_DAY }?.items?.size ?: 0

        val openMainAction = actionStartActivity<MainActivity>()
        val quickCaptureAction = actionStartActivity(
            Intent(context, QuickCaptureActivity::class.java).apply {
                action = QuickCaptureActivity.ACTION_QUICK_CAPTURE
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
        )
        val displayTasks = remember(tasks) { tasks.take(MAX_WIDGET_ITEMS) }
        val displayBuckets = remember(displayTasks, nowMillis) {
            CountdownFormatter.groupActiveTasksByBucket(displayTasks, nowMillis)
        }

        if (layoutMode == WidgetLayoutMode.STRIP) {
            WidgetStripBar(
                widthDp = size.width.value,
                tasks = displayTasks,
                overdueCount = overdueCount,
                under1dCount = under1dCount,
                nowMillis = nowMillis,
                theme = theme,
                openMainAction = openMainAction,
                quickCaptureAction = quickCaptureAction,
            )
            return
        }

        val compact = layoutMode == WidgetLayoutMode.COMPACT
        val hPad = if (compact) 8.dp else 10.dp
        val vPad = if (compact) 7.dp else 8.dp
        val outerRadius = if (compact) 18.dp else 20.dp
        val slotWidthDp = if (layoutMode == WidgetLayoutMode.WIDE_TWO_COL) {
            ((size.width.value - hPad.value * 2f - 5f) * 0.5f).coerceAtLeast(120f)
        } else {
            (size.width.value - hPad.value * 2f).coerceAtLeast(120f)
        }
        val padXDp = if (compact) 11f else 14f
        val padYDp = if (compact) 10f else 12f
        val slotHeightDp = if (compact) 60f else 69f
        val branchScale = if (compact) 0.80f else 0.94f
        val isDark = when (themeMode) {
            AppThemeMode.LIGHT -> false
            AppThemeMode.DARK -> true
            AppThemeMode.SYSTEM -> {
                (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                    Configuration.UI_MODE_NIGHT_YES
            }
        }
        val renderDensity = context.resources.displayMetrics.density.coerceIn(1.5f, 2.0f)
        val frameBitmaps = remember(
            displayBuckets,
            slotWidthDp,
            slotHeightDp,
            padXDp,
            padYDp,
            branchScale,
            renderDensity,
            isDark,
        ) {
            displayBuckets.mapNotNull { section ->
                if (!WidgetBotanicalFrameRenderer.supportsBotanicalFrame(section.bucket)) {
                    null
                } else {
                    section.bucket to WidgetBotanicalFrameRenderer.renderCardFrame(
                        bucket = section.bucket,
                        slotWidthDp = slotWidthDp,
                        slotHeightDp = slotHeightDp,
                        padXDp = padXDp,
                        padYDp = padYDp,
                        cornerRadiusDp = 13f,
                        branchScale = branchScale,
                        renderDensity = renderDensity,
                        isDark = isDark,
                    )
                }
            }.toMap()
        }

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(ImageProvider(theme.containerBgRes))
                .cornerRadius(outerRadius)
                .padding(horizontal = hPad, vertical = vPad),
        ) {
            WidgetHeader(
                layoutMode = layoutMode,
                widthDp = size.width.value,
                totalCount = tasks.size,
                overdueCount = overdueCount,
                under1dCount = under1dCount,
                theme = theme,
                openMainAction = openMainAction,
                quickCaptureAction = quickCaptureAction,
            )

            Spacer(GlanceModifier.height(5.dp))

            if (displayTasks.isEmpty()) {
                WidgetEmptyState(
                    theme = theme,
                    openMainAction = openMainAction,
                    quickCaptureAction = quickCaptureAction,
                )
            } else {
                val listItems = remember(displayBuckets, layoutMode) {
                    buildList {
                        displayBuckets.forEach { section ->
                            add(WidgetListItem.Divider(section.bucket, section.items.size))
                            if (layoutMode == WidgetLayoutMode.WIDE_TWO_COL) {
                                section.items.chunked(2).forEach { pair ->
                                    add(
                                        WidgetListItem.PairRow(
                                            left = pair[0],
                                            right = pair.getOrNull(1),
                                            bucket = section.bucket,
                                        ),
                                    )
                                }
                            } else {
                                section.items.forEach { details ->
                                    add(WidgetListItem.SingleTask(details, section.bucket))
                                }
                            }
                        }
                    }
                }
                LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(
                        items = listItems,
                        itemId = { entry ->
                            when (entry) {
                                is WidgetListItem.Divider -> -1_000_000L - entry.bucket.ordinal
                                is WidgetListItem.SingleTask -> entry.details.task.id
                                is WidgetListItem.PairRow -> entry.left.task.id
                            }
                        },
                    ) { entry ->
                        when (entry) {
                            is WidgetListItem.Divider -> {
                                WidgetBucketDivider(
                                    bucket = entry.bucket,
                                    count = entry.count,
                                    compact = layoutMode == WidgetLayoutMode.COMPACT,
                                    theme = theme,
                                )
                            }
                            is WidgetListItem.PairRow -> {
                                val frameBitmap = frameBitmaps[entry.bucket]
                                Column(modifier = GlanceModifier.fillMaxWidth()) {
                                    Row(modifier = GlanceModifier.fillMaxWidth()) {
                                        Box(modifier = GlanceModifier.defaultWeight()) {
                                            WidgetTaskCard(
                                                details = entry.left,
                                                bucket = entry.bucket,
                                                nowMillis = nowMillis,
                                                compact = false,
                                                theme = theme,
                                                frameBitmap = frameBitmap,
                                                slotHeightDp = slotHeightDp,
                                                padXDp = padXDp,
                                                padYDp = padYDp,
                                            )
                                        }
                                        Spacer(GlanceModifier.width(5.dp))
                                        Box(modifier = GlanceModifier.defaultWeight()) {
                                            if (entry.right != null) {
                                                WidgetTaskCard(
                                                    details = entry.right,
                                                    bucket = entry.bucket,
                                                    nowMillis = nowMillis,
                                                    compact = false,
                                                    theme = theme,
                                                    frameBitmap = frameBitmap,
                                                    slotHeightDp = slotHeightDp,
                                                    padXDp = padXDp,
                                                    padYDp = padYDp,
                                                )
                                            }
                                        }
                                    }
                                    if (frameBitmap == null) {
                                        Spacer(GlanceModifier.height(4.dp))
                                    }
                                }
                            }
                            is WidgetListItem.SingleTask -> {
                                val frameBitmap = frameBitmaps[entry.bucket]
                                Column(modifier = GlanceModifier.fillMaxWidth()) {
                                    WidgetTaskCard(
                                        details = entry.details,
                                        bucket = entry.bucket,
                                        nowMillis = nowMillis,
                                        compact = compact,
                                        theme = theme,
                                        frameBitmap = frameBitmap,
                                        slotHeightDp = slotHeightDp,
                                        padXDp = padXDp,
                                        padYDp = padYDp,
                                    )
                                    if (frameBitmap == null) {
                                        Spacer(GlanceModifier.height(if (compact) 3.dp else 4.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun WidgetHeader(
        layoutMode: WidgetLayoutMode,
        widthDp: Float,
        totalCount: Int,
        overdueCount: Int,
        under1dCount: Int,
        theme: WidgetThemeTokens,
        openMainAction: Action,
        quickCaptureAction: Action,
    ) {
        val isCompact = layoutMode == WidgetLayoutMode.COMPACT
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(openMainAction),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = GlanceModifier
                        .width(3.dp)
                        .height(14.dp)
                        .background(theme.accentPrimary)
                        .cornerRadius(2.dp),
                ) {}
                Spacer(GlanceModifier.width(5.dp))
                Text(
                    text = "拾言",
                    style = TextStyle(
                        color = theme.title,
                        fontSize = if (isCompact) 13.5.sp else 14.5.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.width(5.dp))

                if (overdueCount > 0) {
                    HeaderCountPill(
                        text = if (isCompact) "逾$overdueCount" else "逾期 $overdueCount",
                        bgColor = theme.overduePillBg,
                        textColor = theme.overdueText,
                    )
                    Spacer(GlanceModifier.width(4.dp))
                }
                if (under1dCount > 0 && (!isCompact || overdueCount == 0)) {
                    HeaderCountPill(
                        text = if (isCompact) "24h·$under1dCount" else "24h内 $under1dCount",
                        bgColor = theme.under1dPillBg,
                        textColor = theme.under1dText,
                    )
                    Spacer(GlanceModifier.width(4.dp))
                }
                if (!isCompact && widthDp >= 260f) {
                    Text(
                        text = "共${totalCount}项",
                        style = TextStyle(
                            color = theme.muted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                }
            }

            if (!isCompact) {
                Box(
                    modifier = GlanceModifier
                        .size(24.dp)
                        .background(theme.chipSurface)
                        .cornerRadius(12.dp)
                        .clickable(actionRunCallback<RefreshWidgetAction>()),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_refresh),
                        contentDescription = "刷新倒计时",
                        colorFilter = ColorFilter.tint(theme.secondary),
                        modifier = GlanceModifier.size(13.dp),
                    )
                }
                Spacer(GlanceModifier.width(5.dp))
            }

            val showTextCta = !isCompact && widthDp >= 300f
            Row(
                modifier = GlanceModifier
                    .height(if (isCompact) 24.dp else 26.dp)
                    .background(ImageProvider(R.drawable.widget_pill_add))
                    .cornerRadius(999.dp)
                    .padding(horizontal = if (showTextCta) 9.dp else 6.dp)
                    .clickable(quickCaptureAction),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_add),
                    contentDescription = "快速记一句",
                    colorFilter = ColorFilter.tint(ColorProvider(Color.White)),
                    modifier = GlanceModifier.size(13.dp),
                )
                if (showTextCta) {
                    Spacer(GlanceModifier.width(3.dp))
                    Text(
                        text = "记一句",
                        style = TextStyle(
                            color = ColorProvider(Color.White),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }

    @Composable
    private fun HeaderCountPill(
        text: String,
        bgColor: ColorProvider,
        textColor: ColorProvider,
    ) {
        Box(
            modifier = GlanceModifier
                .background(bgColor)
                .cornerRadius(999.dp)
                .padding(horizontal = 6.dp, vertical = 1.5.dp),
        ) {
            Text(
                text = text,
                style = TextStyle(
                    color = textColor,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
        }
    }

    @Composable
    private fun WidgetStripBar(
        widthDp: Float,
        tasks: List<TaskWithDetails>,
        overdueCount: Int,
        under1dCount: Int,
        nowMillis: Long,
        theme: WidgetThemeTokens,
        openMainAction: Action,
        quickCaptureAction: Action,
    ) {
        val topTask = tasks.firstOrNull()
        Row(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(ImageProvider(theme.containerBgRes))
                .cornerRadius(16.dp)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (widthDp >= 220f) {
                Row(
                    modifier = GlanceModifier.clickable(openMainAction),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "拾言",
                        style = TextStyle(
                            color = theme.title,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                    if (overdueCount > 0) {
                        Spacer(GlanceModifier.width(4.dp))
                        HeaderCountPill("逾$overdueCount", theme.overduePillBg, theme.overdueText)
                    } else if (under1dCount > 0) {
                        Spacer(GlanceModifier.width(4.dp))
                        HeaderCountPill("24h·$under1dCount", theme.under1dPillBg, theme.under1dText)
                    }
                }
                Spacer(GlanceModifier.width(8.dp))
            }

            if (topTask == null) {
                Text(
                    text = "暂无待办 · 点右侧记一句",
                    style = TextStyle(
                        color = theme.muted,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    modifier = GlanceModifier
                        .defaultWeight()
                        .clickable(openMainAction),
                    maxLines = 1,
                )
            } else {
                val isDeadline = topTask.task.deadlineAtMillis != null
                val cd = CountdownFormatter.format(topTask.task.targetTimeMillis, isDeadline, nowMillis)
                val tierColor = theme.tierColor(cd.tier)
                val clock = topTask.task.targetTimeMillis?.let {
                    CountdownFormatter.formatWidgetDeadlineClock(it, nowMillis)
                }

                Box(
                    modifier = GlanceModifier
                        .size(22.dp)
                        .clickable(
                            actionRunCallback<CompleteTaskWidgetAction>(
                                actionParametersOf(CompleteTaskWidgetAction.TASK_ID_KEY to topTask.task.id),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = GlanceModifier
                            .size(14.dp)
                            .background(tierColor)
                            .cornerRadius(7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = GlanceModifier
                                .size(9.dp)
                                .background(theme.ringCenter)
                                .cornerRadius(5.dp),
                        ) {}
                    }
                }

                Spacer(GlanceModifier.width(4.dp))

                Row(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .clickable(openTaskAction(topTask.task.id)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HeaderCountPill(
                        text = CountdownFormatter.formatCompactRemaining(cd),
                        bgColor = theme.tierPillBg(cd.tier),
                        textColor = tierColor,
                    )
                    if (clock != null) {
                        Spacer(GlanceModifier.width(4.dp))
                        val clockBg = when {
                            cd.tier == UrgencyTier.OVERDUE -> theme.tierPillBg(cd.tier)
                            isDeadline -> theme.todayPillBg
                            else -> theme.chipSurface
                        }
                        val clockFg = when {
                            cd.tier == UrgencyTier.OVERDUE -> tierColor
                            isDeadline -> theme.accentPrimary
                            else -> theme.secondary
                        }
                        HeaderCountPill(
                            text = clock,
                            bgColor = clockBg,
                            textColor = clockFg,
                        )
                    }
                    Spacer(GlanceModifier.width(5.dp))
                    Text(
                        text = topTask.task.title,
                        style = TextStyle(
                            color = theme.title,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        modifier = GlanceModifier.defaultWeight(),
                        maxLines = 1,
                    )
                }
            }

            Spacer(GlanceModifier.width(6.dp))
            Box(
                modifier = GlanceModifier
                    .size(24.dp)
                    .background(ImageProvider(R.drawable.widget_pill_add))
                    .cornerRadius(12.dp)
                    .clickable(quickCaptureAction),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_add),
                    contentDescription = "快速记一句",
                    colorFilter = ColorFilter.tint(ColorProvider(Color.White)),
                    modifier = GlanceModifier.size(13.dp),
                )
            }
        }
    }

    @Composable
    private fun WidgetBucketDivider(
        bucket: TaskTimeBucket,
        count: Int,
        compact: Boolean,
        theme: WidgetThemeTokens,
    ) {
        val bucketColor = theme.bucketColor(bucket)
        val bucketPillBg = theme.bucketPillBg(bucket)
        val symbol = when (bucket) {
            TaskTimeBucket.OVERDUE -> "▲"
            TaskTimeBucket.UNDER_1_DAY -> "✦"
            TaskTimeBucket.WITHIN_3_DAYS -> "◆"
            TaskTimeBucket.WITHIN_1_WEEK -> "●"
            TaskTimeBucket.WITHIN_2_WEEKS -> "○"
            TaskTimeBucket.WITHIN_1_MONTH -> "·"
            TaskTimeBucket.OVER_1_MONTH, TaskTimeBucket.UNSCHEDULED -> "—"
        }
        val label = if (compact) "${bucket.shortBadge}·$count" else "$symbol ${bucket.title} · $count"

        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .padding(top = 2.dp, bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WidgetDividerWing(bucket = bucket, isLeft = true, bucketColor = bucketColor, modifier = GlanceModifier.defaultWeight())
            Spacer(GlanceModifier.width(6.dp))
            Box(
                modifier = GlanceModifier
                    .background(bucketPillBg)
                    .cornerRadius(999.dp)
                    .padding(horizontal = if (compact) 5.dp else 7.dp, vertical = 1.5.dp),
            ) {
                Text(
                    text = label,
                    style = TextStyle(
                        color = bucketColor,
                        fontSize = if (compact) 8.5.sp else 9.5.sp,
                        fontWeight = if (bucket == TaskTimeBucket.UNDER_1_DAY || bucket == TaskTimeBucket.OVERDUE) {
                            FontWeight.Bold
                        } else {
                            FontWeight.Medium
                        },
                    ),
                    maxLines = 1,
                )
            }
            Spacer(GlanceModifier.width(6.dp))
            WidgetDividerWing(bucket = bucket, isLeft = false, bucketColor = bucketColor, modifier = GlanceModifier.defaultWeight())
        }
    }

    @Composable
    private fun WidgetDividerWing(
        bucket: TaskTimeBucket,
        isLeft: Boolean,
        bucketColor: ColorProvider,
        modifier: GlanceModifier = GlanceModifier,
    ) {
        when (bucket) {
            TaskTimeBucket.OVERDUE -> {
                val res = if (isLeft) R.drawable.widget_divider_overdue_left else R.drawable.widget_divider_overdue_right
                Box(modifier = modifier.height(1.5.dp).background(ImageProvider(res))) {}
            }
            TaskTimeBucket.UNDER_1_DAY -> {
                val res = if (isLeft) R.drawable.widget_divider_under1d_left else R.drawable.widget_divider_under1d_right
                Box(modifier = modifier.height(4.dp).background(ImageProvider(res))) {}
            }
            TaskTimeBucket.WITHIN_3_DAYS -> {
                val res = if (isLeft) R.drawable.widget_divider_within3d_left else R.drawable.widget_divider_within3d_right
                Box(modifier = modifier.height(1.5.dp).background(ImageProvider(res))) {}
            }
            TaskTimeBucket.WITHIN_1_WEEK -> {
                val res = if (isLeft) R.drawable.widget_divider_within1w_left else R.drawable.widget_divider_within1w_right
                Box(modifier = modifier.height(1.dp).background(ImageProvider(res))) {}
            }
            TaskTimeBucket.WITHIN_2_WEEKS -> {
                Row(
                    modifier = modifier,
                    horizontalAlignment = if (isLeft) Alignment.End else Alignment.Start,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(5) { idx ->
                        if (idx > 0) Spacer(GlanceModifier.width(3.dp))
                        Box(
                            modifier = GlanceModifier
                                .width(6.dp)
                                .height(1.5.dp)
                                .background(bucketColor)
                                .cornerRadius(1.dp),
                        ) {}
                    }
                }
            }
            TaskTimeBucket.WITHIN_1_MONTH -> {
                Row(
                    modifier = modifier,
                    horizontalAlignment = if (isLeft) Alignment.End else Alignment.Start,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(6) { idx ->
                        if (idx > 0) Spacer(GlanceModifier.width(4.dp))
                        Box(
                            modifier = GlanceModifier
                                .size(2.5.dp)
                                .background(bucketColor)
                                .cornerRadius(2.dp),
                        ) {}
                    }
                }
            }
            TaskTimeBucket.OVER_1_MONTH, TaskTimeBucket.UNSCHEDULED -> {
                Box(modifier = modifier.height(1.dp).background(bucketColor)) {}
            }
        }
    }

    private sealed interface WidgetListItem {
        data class Divider(val bucket: TaskTimeBucket, val count: Int) : WidgetListItem
        data class SingleTask(val details: TaskWithDetails, val bucket: TaskTimeBucket) : WidgetListItem
        data class PairRow(val left: TaskWithDetails, val right: TaskWithDetails?, val bucket: TaskTimeBucket) : WidgetListItem
    }

    @Composable
    private fun WidgetTaskCard(
        details: TaskWithDetails,
        bucket: TaskTimeBucket,
        nowMillis: Long,
        compact: Boolean,
        theme: WidgetThemeTokens,
        frameBitmap: Bitmap?,
        slotHeightDp: Float,
        padXDp: Float,
        padYDp: Float,
    ) {
        val task = details.task
        val isDeadline = task.deadlineAtMillis != null
        val countdown = CountdownFormatter.format(
            targetMillis = task.targetTimeMillis,
            isDeadline = isDeadline,
            nowMillis = nowMillis,
        )
        val isUnder1d = bucket == TaskTimeBucket.UNDER_1_DAY
        val isWithin3d = bucket == TaskTimeBucket.WITHIN_3_DAYS
        val tierColor = when {
            isUnder1d -> theme.under1dText
            isWithin3d -> theme.bucketColor(TaskTimeBucket.WITHIN_3_DAYS)
            else -> theme.tierColor(countdown.tier)
        }
        val tierPillBg = when {
            isUnder1d -> theme.under1dPillBg
            isWithin3d -> theme.bucketPillBg(TaskTimeBucket.WITHIN_3_DAYS)
            else -> theme.tierPillBg(countdown.tier)
        }
        val categoryColor = theme.categoryColor(details.category?.colorToken, tierColor)
        val compactRemaining = CountdownFormatter.formatCompactRemaining(countdown)
        val compactClock = task.targetTimeMillis?.let {
            CountdownFormatter.formatWidgetDeadlineClock(it, nowMillis)
        }
        val links = task.extractedLinks()
        val hasDistinctRaw = task.rawContent.isNotBlank() && task.rawContent.trim() != task.title.trim()

        val slotPaddingModifier = if (frameBitmap != null) {
            GlanceModifier.fillMaxWidth()
        } else {
            GlanceModifier.fillMaxWidth().padding(horizontal = padXDp.dp, vertical = 2.dp)
        }
        val cardOuterModifier = if (frameBitmap != null) {
            GlanceModifier
                .fillMaxWidth()
                .height(slotHeightDp.dp)
                .background(ImageProvider(frameBitmap))
        } else {
            GlanceModifier
                .fillMaxWidth()
                .background(ImageProvider(theme.bucketCardBgRes(bucket)))
                .cornerRadius(13.dp)
        }
        val innerRowModifier = if (frameBitmap != null) {
            GlanceModifier
                .fillMaxSize()
                .padding(
                    horizontal = (padXDp + if (compact) 7f else 9f).dp,
                    vertical = (padYDp + 2f).dp,
                )
        } else {
            GlanceModifier
                .fillMaxWidth()
                .padding(horizontal = if (compact) 7.dp else 9.dp, vertical = if (compact) 4.5.dp else 5.dp)
        }

        Box(modifier = slotPaddingModifier) {
            Box(modifier = cardOuterModifier) {
                Row(
                    modifier = innerRowModifier,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
            if (isUnder1d) {
                Box(
                    modifier = GlanceModifier
                        .width(3.5.dp)
                        .height(if (compact) 24.dp else 28.dp)
                        .background(ImageProvider(R.drawable.widget_bar_under1d))
                        .cornerRadius(2.dp),
                ) {}
                Spacer(GlanceModifier.width(if (compact) 4.dp else 5.dp))
            } else if (isWithin3d) {
                Box(
                    modifier = GlanceModifier
                        .width(2.5.dp)
                        .height(if (compact) 22.dp else 26.dp)
                        .background(ImageProvider(R.drawable.widget_bar_within3d))
                        .cornerRadius(2.dp),
                ) {}
                Spacer(GlanceModifier.width(if (compact) 3.dp else 4.dp))
            }

            // Complete ring -> opens standalone translucent aurora confirmation overlay directly over desktop
            Box(
                modifier = GlanceModifier
                    .size(if (compact) 22.dp else 24.dp)
                    .clickable(confirmCompleteTaskAction(task.id)),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = GlanceModifier
                        .size(if (compact) 14.dp else 15.dp)
                        .background(tierColor)
                        .cornerRadius(8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = GlanceModifier
                            .size(if (compact) 9.dp else 10.dp)
                            .background(theme.ringCenter)
                            .cornerRadius(5.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isUnder1d) {
                            Box(
                                modifier = GlanceModifier
                                    .size(4.dp)
                                    .background(theme.under1dAccent)
                                    .cornerRadius(2.dp),
                            ) {}
                        }
                    }
                }
            }

            Spacer(GlanceModifier.width(if (compact) 3.dp else 4.dp))

            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(openTaskAction(task.id)),
            ) {
                // Row 1: Highlighted countdown + exact deadline + alarm / repeat / category
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val pillModifier = if (isUnder1d) {
                        GlanceModifier
                            .background(ImageProvider(R.drawable.widget_pill_under1d))
                            .cornerRadius(999.dp)
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    } else {
                        GlanceModifier
                            .background(tierPillBg)
                            .cornerRadius(999.dp)
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    }
                    Box(modifier = pillModifier) {
                        Text(
                            text = compactRemaining,
                            style = TextStyle(
                                color = if (isUnder1d) ColorProvider(Color.White) else tierColor,
                                fontSize = if (compact) 9.sp else 9.5.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            maxLines = 1,
                        )
                    }

                    if (compactClock != null) {
                        Spacer(GlanceModifier.width(4.dp))
                        val clockBg = when {
                            countdown.tier == UrgencyTier.OVERDUE -> tierPillBg
                            isDeadline -> theme.todayPillBg
                            else -> theme.chipSurface
                        }
                        val clockFg = when {
                            countdown.tier == UrgencyTier.OVERDUE -> tierColor
                            isDeadline -> theme.accentPrimary
                            else -> theme.secondary
                        }
                        Box(
                            modifier = GlanceModifier
                                .background(clockBg)
                                .cornerRadius(999.dp)
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        ) {
                            Text(
                                text = compactClock,
                                style = TextStyle(
                                    color = clockFg,
                                    fontSize = if (compact) 9.sp else 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                                maxLines = 1,
                            )
                        }
                    }

                    Spacer(GlanceModifier.defaultWeight())

                    if (isDeadline && (task.isStrongAlarm || task.hasDailyStrongAlarm())) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_alarm),
                            contentDescription = "强闹钟",
                            colorFilter = ColorFilter.tint(theme.overdueText),
                            modifier = GlanceModifier.size(10.dp),
                        )
                        Spacer(GlanceModifier.width(3.dp))
                    }

                    if (!compact && isDeadline && task.hasDailyStrongAlarm()) {
                        Text(
                            text = "每日${task.dailyStrongAlarmLabel()}",
                            style = TextStyle(
                                color = theme.overdueText,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            maxLines = 1,
                        )
                        Spacer(GlanceModifier.width(4.dp))
                    } else if (!compact && !isDeadline && task.repeatRule != RepeatRule.NONE) {
                        Text(
                            text = task.repeatRule.label,
                            style = TextStyle(
                                color = theme.accentSecondary,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            maxLines = 1,
                        )
                        Spacer(GlanceModifier.width(4.dp))
                    }

                    if (!compact) {
                        details.category?.let { cat ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = GlanceModifier
                                        .size(5.dp)
                                        .background(categoryColor)
                                        .cornerRadius(3.dp),
                                ) {}
                                Spacer(GlanceModifier.width(3.dp))
                                Text(
                                    text = cat.name,
                                    style = TextStyle(
                                        color = categoryColor,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                Spacer(GlanceModifier.height(1.5.dp))

                // Row 2: Crisp title + link / note pill
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = task.title,
                        maxLines = 1,
                        style = TextStyle(
                            color = theme.title,
                            fontSize = if (compact) 11.5.sp else 12.5.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        modifier = GlanceModifier.defaultWeight(),
                    )

                    if (!compact && links.isNotEmpty()) {
                        Spacer(GlanceModifier.width(4.dp))
                        Box(
                            modifier = GlanceModifier
                                .background(theme.todayPillBg)
                                .cornerRadius(5.dp)
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                        ) {
                            Text(
                                text = "链接${links.size}",
                                style = TextStyle(
                                    color = theme.accentPrimary,
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                maxLines = 1,
                            )
                        }
                    } else if (!compact && hasDistinctRaw) {
                        Spacer(GlanceModifier.width(4.dp))
                        Box(
                            modifier = GlanceModifier
                                .background(theme.chipSurface)
                                .cornerRadius(5.dp)
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                        ) {
                            Text(
                                text = "详情",
                                style = TextStyle(
                                    color = theme.accentSecondary,
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
        }
        }
    }

    @Composable
    private fun WidgetEmptyState(
        theme: WidgetThemeTokens,
        openMainAction: Action,
        quickCaptureAction: Action,
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(ImageProvider(theme.cardBgRes(UrgencyTier.SOON)))
                .cornerRadius(14.dp)
                .clickable(openMainAction)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_tile_capture),
                contentDescription = null,
                colorFilter = ColorFilter.tint(theme.accentPrimary),
                modifier = GlanceModifier.size(24.dp),
            )
            Spacer(GlanceModifier.height(6.dp))
            Text(
                text = "当前暂无待办",
                style = TextStyle(
                    color = theme.title,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Spacer(GlanceModifier.height(2.dp))
            Text(
                text = "点击这里查看详情或记一句",
                style = TextStyle(
                    color = theme.muted,
                    fontSize = 10.sp,
                ),
                modifier = GlanceModifier.clickable(quickCaptureAction),
            )
        }
    }

    private fun openTaskAction(taskId: Long): Action =
        actionStartActivity<MainActivity>(
            actionParametersOf(TASK_ID_PARAM to taskId),
        )

    private fun confirmCompleteTaskAction(taskId: Long): Action =
        actionStartActivity<TaskConfirmActionActivity>(
            actionParametersOf(TASK_ID_PARAM to taskId),
        )

    companion object {
        private const val MAX_WIDGET_ITEMS = 32
        val REFRESH_TICK_KEY = longPreferencesKey("widget_refresh_tick")
        private val TASK_ID_PARAM = ActionParameters.Key<Long>(NotificationHelper.EXTRA_TASK_ID)
        private val surfaceTickFlow = MutableStateFlow(0L)

        fun notifySurfaceTick(nowMillis: Long = System.currentTimeMillis()) {
            surfaceTickFlow.value = nowMillis
        }
    }
}
