package com.asentence.todo.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.asentence.todo.data.model.AppThemeMode
import com.asentence.todo.data.model.CategoryColorToken
import com.asentence.todo.domain.time.TaskTimeBucket
import com.asentence.todo.domain.time.UrgencyTier

data class ASentenceColors(
    val isDark: Boolean,
    val canvasBase: Color,
    val auroraA: Color,
    val auroraB: Color,
    val auroraC: Color,
    val auroraD: Color,
    val glassSurface: Color,
    val glassSurfaceElevated: Color,
    val glassBorderStart: Color,
    val glassBorderEnd: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accentPrimary: Color,
    val accentSecondary: Color,
    val accentTertiary: Color,
    val overdueColor: Color,
    val criticalColor: Color,
    val soonColor: Color,
    val upcomingColor: Color,
    val alarmGlowA: Color,
    val alarmGlowB: Color,
    val overdueGradient: List<Color>,
    val criticalGradient: List<Color>,
    val soonGradient: List<Color>,
    val upcomingGradient: List<Color>,
    val unscheduledGradient: List<Color>,
)

private val DarkASentenceColors = ASentenceColors(
    isDark = true,
    canvasBase = Color(0xFF060914),
    auroraA = Color(0xFF0EA5E9),
    auroraB = Color(0xFF7C3AED),
    auroraC = Color(0xFF14B8A6),
    auroraD = Color(0xFFEC4899),
    glassSurface = Color(0xB810192D),
    glassSurfaceElevated = Color(0xEC111B30),
    glassBorderStart = Color(0x66FFFFFF),
    glassBorderEnd = Color(0x2E94A3B8),
    textPrimary = Color(0xFFF8FAFC),
    textSecondary = Color(0xFFCBD5E1),
    textMuted = Color(0xFFA3B3C6),
    accentPrimary = Color(0xFF38BDF8),
    accentSecondary = Color(0xFFA78BFA),
    accentTertiary = Color(0xFFF472B6),
    overdueColor = Color(0xFFFB7185),
    criticalColor = Color(0xFFF59E0B),
    soonColor = Color(0xFF38BDF8),
    upcomingColor = Color(0xFF34D399),
    alarmGlowA = Color(0xFFF43F5E),
    alarmGlowB = Color(0xFFF59E0B),
    overdueGradient = listOf(Color(0xFFFB7185), Color(0xFFF43F5E), Color(0xFFC084FC)),
    criticalGradient = listOf(Color(0xFFFBBF24), Color(0xFFF97316), Color(0xFFFB7185)),
    soonGradient = listOf(Color(0xFF38BDF8), Color(0xFF818CF8), Color(0xFFE879F9)),
    upcomingGradient = listOf(Color(0xFF34D399), Color(0xFF2DD4BF), Color(0xFF38BDF8)),
    unscheduledGradient = listOf(Color(0xFF94A3B8), Color(0xFF64748B), Color(0xFF818CF8)),
)

private val LightASentenceColors = ASentenceColors(
    isDark = false,
    canvasBase = Color(0xFFEFF5FE),
    auroraA = Color(0xFF67E8F9),
    auroraB = Color(0xFFC084FC),
    auroraC = Color(0xFF6EE7B7),
    auroraD = Color(0xFFF9A8D4),
    glassSurface = Color(0xD4FFFFFF),
    glassSurfaceElevated = Color(0xF5FFFFFF),
    glassBorderStart = Color(0xFFFFFFFF),
    glassBorderEnd = Color(0x5C64748B),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF334155),
    textMuted = Color(0xFF475569),
    accentPrimary = Color(0xFF0284C7),
    accentSecondary = Color(0xFF6366F1),
    accentTertiary = Color(0xFFDB2777),
    overdueColor = Color(0xFFE11D48),
    criticalColor = Color(0xFFD97706),
    soonColor = Color(0xFF0284C7),
    upcomingColor = Color(0xFF059669),
    alarmGlowA = Color(0xFFE11D48),
    alarmGlowB = Color(0xFFD97706),
    overdueGradient = listOf(Color(0xFFE11D48), Color(0xFFDB2777), Color(0xFF9333EA)),
    criticalGradient = listOf(Color(0xFFD97706), Color(0xFFEA580C), Color(0xFFE11D48)),
    soonGradient = listOf(Color(0xFF0284C7), Color(0xFF4F46E5), Color(0xFFA855F7)),
    upcomingGradient = listOf(Color(0xFF059669), Color(0xFF0D9488), Color(0xFF0284C7)),
    unscheduledGradient = listOf(Color(0xFF64748B), Color(0xFF475569), Color(0xFF6366F1)),
)

val LocalASentenceColors = staticCompositionLocalOf { DarkASentenceColors }

private val DarkMaterialScheme = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF051824),
    secondary = Color(0xFFA78BFA),
    onSecondary = Color(0xFF140F38),
    background = Color(0xFF060914),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF10192D),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF1B2740),
    onSurfaceVariant = Color(0xFFCBD5E1),
    error = Color(0xFFFB7185),
)

private val LightMaterialScheme = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color.White,
    secondary = Color(0xFF6366F1),
    onSecondary = Color.White,
    background = Color(0xFFEFF5FE),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = Color(0xFF334155),
    error = Color(0xFFE11D48),
)

private val AppTypography = Typography(
    headlineLarge = TextStyle(
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp,
    ),
    headlineSmall = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleMedium = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
    ),
)

fun urgencyGradientColors(tier: UrgencyTier, colors: ASentenceColors): List<Color> = when (tier) {
    UrgencyTier.OVERDUE -> colors.overdueGradient
    UrgencyTier.CRITICAL -> colors.criticalGradient
    UrgencyTier.SOON -> colors.soonGradient
    UrgencyTier.UPCOMING -> colors.upcomingGradient
    UrgencyTier.UNSCHEDULED -> colors.unscheduledGradient
}

fun bucketGradientColors(bucket: TaskTimeBucket, colors: ASentenceColors): List<Color> = when (bucket) {
    TaskTimeBucket.OVERDUE -> colors.overdueGradient
    TaskTimeBucket.UNDER_1_DAY -> if (colors.isDark) {
        listOf(Color(0xFFFF9F1C), Color(0xFFFF5E3A), Color(0xFFFF2E63))
    } else {
        listOf(Color(0xFFEA580C), Color(0xFFE11D48), Color(0xFFD97706))
    }
    TaskTimeBucket.WITHIN_3_DAYS -> if (colors.isDark) {
        listOf(Color(0xFFFBBF24), Color(0xFFF59E0B), Color(0xFFC084FC))
    } else {
        listOf(Color(0xFFD97706), Color(0xFFEA580C), Color(0xFF9333EA))
    }
    TaskTimeBucket.WITHIN_1_WEEK -> colors.soonGradient
    TaskTimeBucket.WITHIN_2_WEEKS -> if (colors.isDark) {
        listOf(Color(0xFFA78BFA), Color(0xFF818CF8), Color(0xFFE879F9))
    } else {
        listOf(Color(0xFF6366F1), Color(0xFF7C3AED), Color(0xFFC026D3))
    }
    TaskTimeBucket.WITHIN_1_MONTH -> colors.upcomingGradient
    TaskTimeBucket.OVER_1_MONTH -> if (colors.isDark) {
        listOf(Color(0xFF64748B), Color(0xFF38BDF8), Color(0xFF475569))
    } else {
        listOf(Color(0xFF475569), Color(0xFF0284C7), Color(0xFF64748B))
    }
    TaskTimeBucket.UNSCHEDULED -> colors.unscheduledGradient
}

fun categoryGradientColors(tokenName: String, isDark: Boolean): Pair<Color, Color> {
    val token = runCatching { CategoryColorToken.valueOf(tokenName) }
        .getOrDefault(CategoryColorToken.CYAN_INDIGO)
    return when (token) {
        CategoryColorToken.CYAN_INDIGO -> if (isDark) {
            Color(0xFF38BDF8) to Color(0xFFA78BFA)
        } else {
            Color(0xFF0284C7) to Color(0xFF6366F1)
        }
        CategoryColorToken.AMBER_CORAL -> if (isDark) {
            Color(0xFFFBBF24) to Color(0xFFFB7185)
        } else {
            Color(0xFFD97706) to Color(0xFFE11D48)
        }
        CategoryColorToken.EMERALD_TEAL -> if (isDark) {
            Color(0xFF34D399) to Color(0xFF22D3EE)
        } else {
            Color(0xFF059669) to Color(0xFF0891B2)
        }
        CategoryColorToken.VIOLET_ROSE -> if (isDark) {
            Color(0xFFC084FC) to Color(0xFFF472B6)
        } else {
            Color(0xFF9333EA) to Color(0xFFDB2777)
        }
        CategoryColorToken.SKY_MINT -> if (isDark) {
            Color(0xFF60A5FA) to Color(0xFF2DD4BF)
        } else {
            Color(0xFF2563EB) to Color(0xFF0D9488)
        }
    }
}

fun resolveIsDarkTheme(mode: AppThemeMode, systemDark: Boolean): Boolean =
    when (mode) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }

@Composable
fun ASentenceTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val customColors = if (darkTheme) DarkASentenceColors else LightASentenceColors
    val materialScheme = if (darkTheme) DarkMaterialScheme else LightMaterialScheme

    CompositionLocalProvider(LocalASentenceColors provides customColors) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = AppTypography,
            content = content,
        )
    }
}
