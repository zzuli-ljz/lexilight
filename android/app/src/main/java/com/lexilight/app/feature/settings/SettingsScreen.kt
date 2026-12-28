package com.lexilight.app.feature.settings

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lexilight.app.BuildConfig
import com.lexilight.app.core.AppUpdater
import com.lexilight.app.core.Config
import com.lexilight.app.core.RemoteConfigManager
import com.lexilight.app.data.remote.SupabaseModule
import com.lexilight.app.feature.reminder.ReminderScheduler
import com.lexilight.app.theme.LexiColor
import com.lexilight.app.theme.LexiTheme
import com.lexilight.app.ui.components.LexiButton
import com.lexilight.app.ui.components.LexiButtonVariant
import com.lexilight.app.ui.components.LexiCard
import com.lexilight.app.ui.components.LexiConfirmDialog
import com.lexilight.app.ui.components.SyncStatusPill
import com.lexilight.app.ui.icons.LexiIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun SettingsScreen(
    darkTheme: Boolean,
    onToggleTheme: () -> Unit,
    fontScale: Float = com.lexilight.app.theme.DEFAULT_FONT_SCALE,
    onFontScaleChange: (Float) -> Unit = {},
    onLogout: () -> Unit
) {
    val c = LexiColor
    val context = LocalContext.current
    val vm: SettingsViewModel = viewModel()
    val syncStatus by SupabaseModule.syncManager.status.collectAsState()
    val session by vm.session.collectAsState()
    val remoteCfg by com.lexilight.app.core.RemoteConfigManager.config.collectAsState()
    var dailyNew by remember { mutableStateOf(remoteCfg.dailyNewDefault.toString()) }
    var dailyReview by remember { mutableStateOf(remoteCfg.dailyReviewDefault.toString()) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        dailyNew = vm.pref("daily_new") ?: com.lexilight.app.core.RemoteConfigManager.config.value.dailyNewDefault.toString()
        dailyReview = vm.pref("daily_review") ?: com.lexilight.app.core.RemoteConfigManager.config.value.dailyReviewDefault.toString()
    }
    val reminderPrefs = remember { context.getSharedPreferences("lexilight_reminder", Context.MODE_PRIVATE) }
    var reminderOn by remember { mutableStateOf(reminderPrefs.getBoolean("enabled", false)) }
    var hour by remember { mutableStateOf(reminderPrefs.getInt("hour", 20)) }
    var minute by remember { mutableStateOf(reminderPrefs.getInt("minute", 30)) }
    // 登录密码设置状态
    val passwordResult by vm.passwordResult.collectAsState()
    val passwordSaving by vm.passwordSaving.collectAsState()
    var newPassword by remember { mutableStateOf("") }
    LaunchedEffect(passwordResult) {
        passwordResult?.let { (ok, msg) ->
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            if (ok) newPassword = ""
            vm.clearPasswordResult()
        }
    }
    // 在线更新：远程配置热更新 + APK 下载安装
    val updateState by AppUpdater.download.collectAsState()
    val updateRelease by AppUpdater.release.collectAsState()
    var checking by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var updateToast by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(updateToast) {
        updateToast?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show(); updateToast = null }
    }
    fun checkUpdates() {
        if (checking || updateState.active) return
        checking = true
        CoroutineScope(Dispatchers.IO).launch {
            val cfgOk = RemoteConfigManager.refreshSuspend(force = true)
            val result = AppUpdater.check(force = true)
            launch(Dispatchers.Main) {
                checking = false
                when (result) {
                    is com.lexilight.app.core.UpdateCheckResult.Available -> showUpdateDialog = true
                    is com.lexilight.app.core.UpdateCheckResult.UpToDate ->
                        updateToast = if (cfgOk) "已是最新版本，公告与配置已刷新" else "已是最新版本（配置刷新失败，沿用本地缓存）"
                    is com.lexilight.app.core.UpdateCheckResult.Failed ->
                        updateToast = "检查更新失败，请检查网络（${result.reason.take(60)}）"
                }
            }
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            ReminderScheduler.ensureChannel(context)
            ReminderScheduler.schedule(context, hour, minute)
            reminderOn = true
            reminderPrefs.edit().putBoolean("enabled", true).putInt("hour", hour).putInt("minute", minute).apply()
        } else {
            Toast.makeText(context, "需要通知权限才能按时提醒", Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        Modifier.fillMaxSize().background(c.bgCanvas).statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Text("我的", style = MaterialTheme.typography.headlineLarge, color = c.textPrimary)
        Spacer(Modifier.height(6.dp))
        Text(session?.email ?: "未登录", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
        Spacer(Modifier.height(14.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            SyncStatusPill(syncStatus, onRetry = { SupabaseModule.syncManager.syncNow() })
            LexiButton(text = "立即同步", onClick = { SupabaseModule.syncManager.syncNow() },
                variant = LexiButtonVariant.SECONDARY, icon = LexiIcons.Refresh)
        }
        Spacer(Modifier.height(16.dp))

        LexiCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (darkTheme) LexiIcons.Moon else LexiIcons.Sun, contentDescription = null, tint = c.brandPrimary)
                Spacer(Modifier.width(12.dp))
                Text("暗色主题", style = MaterialTheme.typography.titleMedium, color = c.textPrimary, modifier = Modifier.weight(1f))
                Switch(checked = darkTheme, onCheckedChange = { onToggleTheme() })
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(LexiIcons.Bell, contentDescription = null, tint = c.brandSecondary)
                Spacer(Modifier.width(12.dp))
                Text("每日学习提醒", style = MaterialTheme.typography.titleMedium, color = c.textPrimary, modifier = Modifier.weight(1f))
                Switch(checked = reminderOn, onCheckedChange = { on ->
                    if (on) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            ReminderScheduler.ensureChannel(context)
                            ReminderScheduler.schedule(context, hour, minute)
                            reminderOn = true
                            reminderPrefs.edit().putBoolean("enabled", true).putInt("hour", hour).putInt("minute", minute).apply()
                        }
                    } else {
                        ReminderScheduler.cancel(context)
                        reminderOn = false
                        reminderPrefs.edit().putBoolean("enabled", false).apply()
                    }
                })
            }
            if (reminderOn) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(hour.toString(), { v -> v.toIntOrNull()?.takeIf { it in 0..23 }?.let { hour = it } },
                        label = { Text("时") }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp))
                    OutlinedTextField(minute.toString(), { v -> v.toIntOrNull()?.takeIf { it in 0..59 }?.let { minute = it } },
                        label = { Text("分") }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp))
                    LexiButton("应用", onClick = {
                        ReminderScheduler.schedule(context, hour, minute)
                        reminderPrefs.edit().putInt("hour", hour).putInt("minute", minute).apply()
                        Toast.makeText(context, "提醒已更新", Toast.LENGTH_SHORT).show()
                    }, variant = LexiButtonVariant.SECONDARY)
                }
            }
        }
        Spacer(Modifier.height(16.dp))

        // 全局字号：仅缩放文字，不缩放间距与卡片；点击即时生效并持久化
        LexiCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(LexiIcons.TextSize, contentDescription = null, tint = c.brandPrimary)
                Spacer(Modifier.width(12.dp))
                Text("全局字号", style = MaterialTheme.typography.titleMedium, color = c.textPrimary, modifier = Modifier.weight(1f))
                val currentLabel = com.lexilight.app.theme.LEXI_FONT_SCALES
                    .firstOrNull { kotlin.math.abs(it.scale - fontScale) < 0.005f }?.label ?: "标准"
                Text(currentLabel, style = MaterialTheme.typography.labelLarge, color = c.brandPrimary)
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.lexilight.app.theme.LEXI_FONT_SCALES.forEach { option ->
                    val selected = kotlin.math.abs(option.scale - fontScale) < 0.005f
                    Box(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) c.brandPrimary else c.bgSurfaceAlt)
                            .clickable { onFontScaleChange(option.scale) }
                            .padding(horizontal = 4.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            option.label, style = MaterialTheme.typography.labelLarge,
                            color = if (selected) c.textOnPrimary else c.textSecondary,
                            maxLines = 1, softWrap = false
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.bgSurfaceAlt).padding(12.dp)
            ) {
                Text("字号预览", style = MaterialTheme.typography.labelMedium, color = c.brandPrimary)
                Spacer(Modifier.height(4.dp))
                Text("The quiet morning brings a new word.", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                Spacer(Modifier.height(2.dp))
                Text("每天进步一点点，卡片、阅读与释义都按当前字号显示。", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
            }
        }
        Spacer(Modifier.height(16.dp))

        LexiCard {
            Text("每日学习计划", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(dailyNew, { dailyNew = it }, label = { Text("新词量") },
                    modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp))
                OutlinedTextField(dailyReview, { dailyReview = it }, label = { Text("复习上限") },
                    modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp))
            }
            Spacer(Modifier.height(12.dp))
            LexiButton("保存计划", onClick = {
                vm.savePref("daily_new", dailyNew.toIntOrNull()?.coerceIn(1, 200)?.toString() ?: "20")
                vm.savePref("daily_review", dailyReview.toIntOrNull()?.coerceIn(1, 300)?.toString() ?: "60")
                Toast.makeText(context, "已保存", Toast.LENGTH_SHORT).show()
            }, modifier = Modifier.fillMaxWidth(), variant = LexiButtonVariant.SECONDARY)
        }
        Spacer(Modifier.height(16.dp))

        // 登录密码：已登录账号可随时设置/修改，之后支持邮箱 + 密码登录
        LexiCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(LexiIcons.Lock, contentDescription = null, tint = c.brandSecondary)
                Spacer(Modifier.width(12.dp))
                Text("登录密码", style = MaterialTheme.typography.titleMedium, color = c.textPrimary, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Text("设置或修改后，登录页可直接用「邮箱 + 密码」登录，不必等待邮件验证码。", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                newPassword, { newPassword = it },
                label = { Text("新密码（至少 6 位）") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)
            )
            Spacer(Modifier.height(12.dp))
            LexiButton(
                "保存密码",
                enabled = newPassword.length >= 6,
                loading = passwordSaving,
                onClick = { vm.setPassword(newPassword) },
                modifier = Modifier.fillMaxWidth(),
                variant = LexiButtonVariant.SECONDARY
            )
        }
        Spacer(Modifier.height(16.dp))

        // 在线更新：远程配置热更新 + APK 内下载安装
        LexiCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(LexiIcons.Refresh, contentDescription = null, tint = c.brandPrimary)
                Spacer(Modifier.width(12.dp))
                Text("版本与更新", style = MaterialTheme.typography.titleMedium, color = c.textPrimary, modifier = Modifier.weight(1f))
                Text(
                    "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.labelMedium, color = c.textSecondary
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "检查新版本与远程公告/配置；发现新版本可直接下载并安装，无需回到电脑。",
                style = MaterialTheme.typography.labelMedium, color = c.textSecondary
            )
            if (updateRelease?.isNewer == true) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "发现新版本 v${updateRelease?.versionName}（${updateRelease?.versionCode}）",
                    style = MaterialTheme.typography.labelLarge, color = c.brandPrimary
                )
            }
            if (updateState.active) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { updateState.progress / 100f },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(6.dp)),
                    color = c.brandPrimary, trackColor = c.bgSurfaceAlt
                )
            }
            updateState.message?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = MaterialTheme.typography.labelMedium, color = if (updateState.isError) c.danger else c.brandPrimary)
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LexiButton(
                    "检查更新",
                    loading = checking,
                    enabled = !checking && !updateState.active,
                    onClick = { checkUpdates() },
                    modifier = Modifier.weight(1f),
                    variant = LexiButtonVariant.SECONDARY
                )
                if (updateState.active) {
                    LexiButton("取消", onClick = { AppUpdater.cancel() }, variant = LexiButtonVariant.TEXT)
                } else if (updateState.readyToInstall) {
                    LexiButton("安装更新", onClick = { AppUpdater.install(context) }, icon = LexiIcons.CheckCircle)
                } else if (updateRelease?.isNewer == true) {
                    LexiButton("立即更新", onClick = { showUpdateDialog = true }, icon = LexiIcons.Download)
                }
            }
        }
        Spacer(Modifier.height(16.dp))

        LexiCard {
            SettingRow(LexiIcons.Download, "导出个人单词本 JSON") {
                CoroutineScope(Dispatchers.IO).launch {
                    val path = vm.exportJson(context)
                    launch(Dispatchers.Main) { Toast.makeText(context, "已导出：$path", Toast.LENGTH_LONG).show() }
                }
            }
            Spacer(Modifier.height(8.dp))
            SettingRow(LexiIcons.CloudOff, "退出登录") { onLogout() }
        }
        Spacer(Modifier.height(28.dp))
    }

    if (showUpdateDialog) {
        val rel = updateRelease
        if (rel == null) showUpdateDialog = false
        else LexiConfirmDialog(
            title = "发现新版本 v${rel.versionName}",
            message = buildString {
                append("当前版本 v${BuildConfig.VERSION_NAME}\n\n")
                if (rel.changelog.isNotEmpty()) append(rel.changelog.joinToString("\n") { "· $it" })
                else append("修复与体验优化，建议更新。")
                if (rel.sizeBytes > 0) append("\n\n安装包约 ${"%.1f".format(rel.sizeBytes / 1024f / 1024f)} MB")
            },
            confirmText = "立即下载",
            dismissText = "稍后",
            onConfirm = { showUpdateDialog = false; AppUpdater.download(rel) },
            onDismiss = { showUpdateDialog = false }
        )
    }
}

@Composable
private fun SettingRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    val c = LexiColor
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = c.brandPrimary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.titleMedium, color = c.textPrimary, modifier = Modifier.weight(1f))
        Icon(LexiIcons.ArrowForward, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(18.dp))
    }
}
