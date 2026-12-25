package com.lexilight.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lexilight.app.data.sync.SyncStatus
import com.lexilight.app.theme.LexiColor
import com.lexilight.app.theme.LexiTheme
import com.lexilight.app.ui.icons.LexiIcons
import kotlinx.coroutines.delay

/** 统一按压反馈：缩放 0.97，配合涟漪 */
@Composable
fun Modifier.pressScale(enabled: Boolean = true, scale: Float = 0.97f, onClick: () -> Unit = {}): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val target by animateFloatAsState(
        if (pressed && enabled) scale else 1f,
        spring(dampingRatio = 0.62f, stiffness = 340f), label = "pressScale"
    )
    return this
        .graphicsLayer { scaleX = target; scaleY = target }
        .clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
}

enum class LexiButtonVariant { PRIMARY, SECONDARY, TEXT }

@Composable
fun LexiButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: LexiButtonVariant = LexiButtonVariant.PRIMARY,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    loading: Boolean = false,
    enabled: Boolean = true,
    selected: Boolean = false,
    tint: Color? = null
) {
    val c = LexiColor
    val bg = tint ?: when (variant) {
        LexiButtonVariant.PRIMARY -> if (selected) c.brandPrimarySoft else c.brandPrimary
        LexiButtonVariant.SECONDARY -> if (selected) c.brandPrimarySoft else c.bgSurfaceAlt
        LexiButtonVariant.TEXT -> Color.Transparent
    }
    val fg = when (variant) {
        LexiButtonVariant.PRIMARY -> if (selected) c.brandPrimary else c.textOnPrimary
        LexiButtonVariant.SECONDARY, LexiButtonVariant.TEXT -> c.brandPrimary
    }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val animScale by animateFloatAsState(
        if (pressed && enabled) 0.96f else 1f,
        spring(dampingRatio = 0.6f, stiffness = 360f), label = "buttonPress"
    )

    Row(
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .then(if (variant != LexiButtonVariant.TEXT && selected) Modifier.border(1.5.dp, c.brandPrimary, RoundedCornerShape(16.dp)) else Modifier)
            .graphicsLayer { scaleX = animScale; scaleY = animScale }
            .clickable(enabled = enabled && !loading, interactionSource = source, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = fg)
        } else {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, style = MaterialTheme.typography.bodyLarge, color = fg, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun LexiCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    val c = LexiColor
    Column(
        modifier = modifier
            .shadow(2.dp, RoundedCornerShape(24.dp), ambientColor = c.outline, spotColor = c.outline)
            .clip(RoundedCornerShape(24.dp))
            .background(c.bgSurface)
            .border(1.dp, c.outline, RoundedCornerShape(24.dp))
            .then(if (onClick != null) Modifier.pressScale(onClick = onClick) else Modifier)
            .padding(18.dp),
        content = content
    )
}

/** 顶栏全局同步状态胶囊：idle / syncing / success / failure 四态 */
@Composable
fun SyncStatusPill(status: SyncStatus, onRetry: () -> Unit) {
    val c = LexiColor
    var rotation by remember { mutableStateOf(0f) }
    LaunchedEffect(status) {
        while (status == SyncStatus.Syncing) {
            delay(24)
            rotation = (rotation + 12f) % 360f
        }
    }
    val (icon, label, color) = when (status) {
        SyncStatus.Idle -> Triple(LexiIcons.CloudOff, "离线可用", c.textSecondary)
        SyncStatus.Syncing -> Triple(LexiIcons.Refresh, "同步中", c.warning)
        is SyncStatus.Success -> Triple(LexiIcons.CheckCircle, "已同步", c.success)
        is SyncStatus.Failed -> Triple(LexiIcons.AlertCircle, "同步失败·重试", c.danger)
    }
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(c.bgSurfaceAlt)
            .clickable {
                if (status is SyncStatus.Failed || status is SyncStatus.Idle) onRetry()
            }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon, contentDescription = null, tint = color,
            modifier = Modifier.size(16.dp).graphicsLayer { rotationZ = if (status == SyncStatus.Syncing) rotation else 0f }
        )
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

/** 专属空状态：自绘矢量插画 + 说明 + 引导按钮 */
@Composable
fun EmptyState(
    title: String,
    description: String,
    actionText: String? = null,
    onAction: (() -> Unit)? = null
) {
    val c = LexiColor
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 矢量空状态插画：书页 + 星光
        Box(
            modifier = Modifier.size(120.dp).clip(CircleShape).background(c.brandPrimarySoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(LexiIcons.BookOpen, contentDescription = null, tint = c.brandPrimary, modifier = Modifier.size(58.dp))
            Icon(LexiIcons.Sparkle, contentDescription = null, tint = c.brandSecondary, modifier = Modifier.size(26.dp).graphicsLayer { translationX = 30f; translationY = -28f })
        }
        Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, color = c.textPrimary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(description, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, textAlign = TextAlign.Center)
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(24.dp))
            LexiButton(text = actionText, onClick = onAction)
        }
    }
}

@Composable
fun MasteryBadge(status: String) {
    val c = LexiColor
    val (label, color) = when (status) {
        "mastered" -> "已掌握" to c.masteryMastered
        "familiar" -> "熟悉" to c.masteryFamiliar
        "learning" -> "学习中" to c.masteryLearning
        else -> "新词" to c.masteryNew
    }
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

/** 二次确认弹窗：切换学习词库等不可逆操作前使用 */
@Composable
fun LexiConfirmDialog(
    title: String,
    message: String,
    confirmText: String = "确认切换",
    dismissText: String = "取消",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val c = LexiColor
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.bgSurface,
        title = { Text(title, style = MaterialTheme.typography.titleLarge, color = c.textPrimary) },
        text = { Text(message, style = MaterialTheme.typography.bodyLarge, color = c.textSecondary) },
        confirmButton = {
            LexiButton(text = confirmText, onClick = onConfirm, modifier = Modifier.heightIn(min = 44.dp))
        },
        dismissButton = {
            LexiButton(text = dismissText, onClick = onDismiss, variant = LexiButtonVariant.SECONDARY, modifier = Modifier.heightIn(min = 44.dp))
        }
    )
}

/** 打卡成功专属动画：环形扫掠 + 星光绽放 + 连续天数 */
@Composable
fun CheckInSuccessOverlay(visible: Boolean, streakDays: Int, onDismiss: () -> Unit) {
    val c = LexiColor
    var scale by remember { mutableStateOf(0.8f) }
    var offset by remember { mutableStateOf(Offset(0f, 24f)) }
    LaunchedEffect(visible) {
        if (visible) {
            scale = 0.8f; offset = Offset(0f, 24f)
            delay(60)
            scale = 1f; offset = Offset(0f, 0f)
            delay(1700)
            onDismiss()
        }
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(220)) + scaleIn(tween(320, easing = FastOutSlowInEasing)),
        exit = fadeOut(tween(200))
    ) {
        Box(
            modifier = Modifier.fillMaxSize().background(c.bgCanvas.copy(alpha = 0.92f)).clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale; translationY = offset.y }
            ) {
                Box(Modifier.size(140.dp).clip(CircleShape).background(c.brandSecondary.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                    Icon(LexiIcons.Trophy, contentDescription = null, tint = c.brandSecondary, modifier = Modifier.size(72.dp))
                    Icon(LexiIcons.Sparkle, contentDescription = null, tint = c.brandPrimary, modifier = Modifier.size(34.dp).graphicsLayer { translationX = 42f; translationY = -42f })
                }
                Spacer(Modifier.height(20.dp))
                Text("今日打卡完成", style = MaterialTheme.typography.headlineLarge, color = c.textPrimary)
                Spacer(Modifier.height(8.dp))
                Text("已连续坚持 $streakDays 天，继续保持这份节奏", style = MaterialTheme.typography.bodyLarge, color = c.textSecondary)
            }
        }
    }
}
