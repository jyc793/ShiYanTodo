package com.asentence.todo.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.asentence.todo.R
import com.asentence.todo.data.model.ExtractedLink
import com.asentence.todo.domain.time.UrgencyTier
import com.asentence.todo.ui.theme.LocalASentenceColors
import com.asentence.todo.ui.theme.urgencyGradientColors

/**
 * Floating dynamic frosted glass window for reading or editing the full raw notification message.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RawContentReaderDialog(
    title: String,
    initialText: String,
    links: List<ExtractedLink>,
    editable: Boolean,
    onDismiss: () -> Unit,
    onOpenLink: (String) -> Unit,
    onRequestClipboardPaste: (() -> String?)? = null,
    onConfirmEdit: ((String) -> Unit)? = null,
    onEditTask: (() -> Unit)? = null,
) {
    val colors = LocalASentenceColors.current
    val context = LocalContext.current
    var draftText by remember(initialText) { mutableStateOf(initialText) }
    var copiedNotice by remember { mutableStateOf(false) }
    val tierColors = urgencyGradientColors(UrgencyTier.SOON, colors)

    DynamicGlassModal(onDismiss = onDismiss, urgencyTier = UrgencyTier.SOON) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title.ifBlank { "通知原文" },
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (editable && onRequestClipboardPaste != null) {
                    TextButton(
                        onClick = {
                            val clip = onRequestClipboardPaste().orEmpty()
                            if (clip.isNotBlank()) {
                                draftText = clip
                            }
                        },
                    ) {
                        Text("粘贴", color = colors.accentPrimary)
                    }
                }
                TextButton(
                    onClick = {
                        val textToCopy = if (editable) draftText else initialText
                        if (textToCopy.isNotBlank()) {
                            val cm = context.getSystemService(ClipboardManager::class.java)
                            cm?.setPrimaryClip(ClipData.newPlainText("拾言原文", textToCopy))
                            copiedNotice = true
                        }
                    },
                ) {
                    Text(
                        text = if (copiedNotice) "已复制" else "复制",
                        color = if (copiedNotice) colors.upcomingColor else colors.accentPrimary,
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "关闭",
                        tint = colors.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        if (editable) {
            OutlinedTextField(
                value = draftText,
                onValueChange = { draftText = it },
                minLines = 5,
                maxLines = 10,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accentPrimary,
                    unfocusedBorderColor = colors.glassBorderEnd,
                    focusedTextColor = colors.textPrimary,
                    unfocusedTextColor = colors.textPrimary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 140.dp, max = 320.dp),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 90.dp, max = 360.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.canvasBase.copy(alpha = if (colors.isDark) 0.50f else 0.65f))
                    .border(BorderStroke(1.dp, colors.glassBorderEnd), RoundedCornerShape(16.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
            ) {
                Text(
                    text = initialText,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = MaterialTheme.typography.bodyMedium.fontSize * 1.05f,
                        lineHeight = MaterialTheme.typography.bodyMedium.lineHeight * 1.12f,
                    ),
                    color = colors.textPrimary,
                )
            }
        }

        if (links.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                links.forEach { link ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.accentPrimary.copy(alpha = 0.16f))
                            .border(BorderStroke(1.dp, colors.accentPrimary.copy(alpha = 0.35f)), RoundedCornerShape(10.dp))
                            .clickable { onOpenLink(link.url) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_link),
                            contentDescription = null,
                            tint = colors.accentPrimary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "打开 ${link.label}",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.accentPrimary,
                        )
                    }
                }
            }
        }

        if (editable && onConfirmEdit != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) {
                    Text("取消", color = colors.textMuted)
                }
                Spacer(Modifier.width(8.dp))
                GradientPillButton(
                    text = "确定并识别",
                    gradient = Brush.linearGradient(tierColors),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp),
                    onClick = { onConfirmEdit(draftText) },
                )
            }
        } else if (!editable && onEditTask != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) {
                    Text("关闭", color = colors.textMuted)
                }
                Spacer(Modifier.width(8.dp))
                GradientPillButton(
                    text = "编辑待办",
                    iconRes = R.drawable.ic_edit,
                    gradient = Brush.linearGradient(tierColors),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    onClick = onEditTask,
                )
            }
        }
    }
}
