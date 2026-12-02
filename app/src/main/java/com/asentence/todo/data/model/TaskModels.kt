package com.asentence.todo.data.model

enum class TaskStatus {
    ACTIVE,
    COMPLETED,
}

enum class RepeatRule(val label: String) {
    NONE("不重复"),
    DAILY("每天"),
    WEEKLY("每周"),
    MONTHLY("每月"),
}

enum class AppThemeMode(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("深色"),
}

enum class CustomQuickTimeMode {
    HOURS,
    CLOCK,
}

data class TaskCompletionOutcome(
    val completedTaskId: Long,
    val spawnedNextTaskId: Long?,
)

enum class ReminderKind {
    ADVANCE_1D,
    ADVANCE_2H,
    CUSTOM_ADVANCE,
    DAILY_STRONG_ALARM,
    DEADLINE_POINT,
    EXACT_POINT,
    SNOOZE,
    OVERDUE_NAG,
}

enum class CategoryColorToken(val label: String) {
    CYAN_INDIGO("极光青蓝"),
    AMBER_CORAL("琥珀珊瑚"),
    EMERALD_TEAL("翡翠青绿"),
    VIOLET_ROSE("暮紫玫瑰"),
    SKY_MINT("晴空薄荷"),
}

data class ExtractedLink(
    val url: String,
    val label: String,
)

object LinkSerializer {
    private const val RECORD_SEP = "\n"
    private const val FIELD_SEP = "\t"

    fun encode(links: List<ExtractedLink>): String =
        links.joinToString(RECORD_SEP) { link ->
            val safeLabel = link.label.replace(FIELD_SEP, " ").replace(RECORD_SEP, " ")
            val safeUrl = link.url.replace(FIELD_SEP, "").replace(RECORD_SEP, "")
            "$safeLabel$FIELD_SEP$safeUrl"
        }

    fun decode(raw: String): List<ExtractedLink> {
        if (raw.isBlank()) return emptyList()
        return raw.lineSequence()
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val idx = line.indexOf(FIELD_SEP)
                if (idx <= 0) {
                    null
                } else {
                    ExtractedLink(
                        label = line.substring(0, idx),
                        url = line.substring(idx + 1),
                    )
                }
            }
            .toList()
    }
}
