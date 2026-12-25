package com.lexilight.app.feature.auth

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lexilight.app.theme.LexiColor
import com.lexilight.app.ui.components.LexiButton
import com.lexilight.app.ui.components.LexiButtonVariant
import com.lexilight.app.ui.icons.LexiIcons
import kotlinx.coroutines.delay

private enum class AuthMode { OTP, PASSWORD, SIGNUP, RESET }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AuthScreen(onAuthenticated: () -> Unit) {
    val vm: AuthViewModel = viewModel()
    val ui by vm.ui.collectAsState()
    var mode by remember { mutableStateOf(AuthMode.OTP) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var cooldown by remember { mutableStateOf(0) }

    LaunchedEffect(vm.session.value) {
        if (vm.session.value != null) onAuthenticated()
    }
    LaunchedEffect(cooldown) {
        if (cooldown > 0) {
            delay(1000)
            cooldown--
        }
    }
    LaunchedEffect(ui.isError) {
        if (ui.isError) cooldown = 0
    }
    // 重置成功后回到密码登录页，保留成功提示
    LaunchedEffect(ui.passwordResetDone) {
        if (ui.passwordResetDone) {
            mode = AuthMode.PASSWORD
            code = ""
            newPassword = ""
        }
    }

    val c = LexiColor
    val otpActive = (mode == AuthMode.OTP && ui.otpFlow == OtpFlow.SIGN_IN) ||
        (mode == AuthMode.RESET && ui.otpFlow == OtpFlow.RESET_PASSWORD)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bgCanvas)
            .verticalScroll(rememberScrollState())
    ) {
        // 顶部柔和渐变品牌区
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .background(Brush.verticalGradient(listOf(c.brandPrimarySoft, c.bgCanvas)))
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 28.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 原创矢量品牌徽标（与启动图标同构图）
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(c.brandPrimary),
                contentAlignment = Alignment.Center
            ) {
                Icon(LexiIcons.BookOpen, contentDescription = null, tint = c.textOnPrimary, modifier = Modifier.size(46.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text("词光 LexiLight", style = MaterialTheme.typography.headlineLarge, color = c.textPrimary)
            Text("让每一个词，都点亮一点", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
            Spacer(Modifier.height(36.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(c.bgSurface)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                AnimatedContent(targetState = mode, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "authMode") { m ->
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(
                            when (m) {
                                AuthMode.OTP -> "邮箱验证码登录"
                                AuthMode.PASSWORD -> "密码登录"
                                AuthMode.SIGNUP -> "邮箱密码注册"
                                AuthMode.RESET -> "验证码重置密码"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            color = c.textPrimary
                        )
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text("邮箱") },
                            singleLine = true,
                            enabled = !otpActive,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        )
                        when (m) {
                            AuthMode.OTP -> {
                                if (!otpActive) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(LexiIcons.Sparkle, contentDescription = null, tint = c.brandPrimary, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            "无需密码，首次登录自动创建账号\n无需点击邮件链接，输入邮件中的验证码即可",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = c.textSecondary
                                        )
                                    }
                                }
                            }
                            AuthMode.PASSWORD, AuthMode.SIGNUP -> {
                                OutlinedTextField(
                                    value = password, onValueChange = { password = it },
                                    label = { Text(if (m == AuthMode.SIGNUP) "设置密码（至少 6 位）" else "密码") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(LexiIcons.Sparkle, contentDescription = null, tint = c.brandPrimary, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        if (m == AuthMode.SIGNUP) "注册后直接登录，无需等待邮件验证码"
                                        else "使用注册时填写的邮箱和密码登录",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = c.textSecondary
                                    )
                                }
                            }
                            AuthMode.RESET -> Unit
                        }
                        // 验证码输入区（发送后展开）
                        if (otpActive) {
                            OutlinedTextField(
                                value = code,
                                onValueChange = { code = it.filter { ch -> ch.isDigit() }.take(8) },
                                label = { Text("邮件中的验证码") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp)
                            )
                            if (m == AuthMode.RESET) {
                                OutlinedTextField(
                                    value = newPassword,
                                    onValueChange = { newPassword = it },
                                    label = { Text("新密码（至少 6 位）") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp)
                                )
                            }
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(onClick = { vm.cancelOtp(); code = ""; cooldown = 0 }) {
                                    Text("更换邮箱")
                                }
                                TextButton(
                                    enabled = cooldown == 0 && !ui.loading,
                                    onClick = {
                                        cooldown = 60
                                        vm.sendOtp(ui.otpEmail.ifBlank { email }, ui.otpFlow)
                                    }
                                ) {
                                    Text(if (cooldown > 0) "${cooldown}s 后重发" else "重新发送验证码")
                                }
                            }
                        }
                    }
                }

                ui.message?.let { msg ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (ui.isError) LexiIcons.AlertCircle else LexiIcons.CheckCircle,
                            contentDescription = null,
                            tint = if (ui.isError) c.danger else c.success,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(msg, style = MaterialTheme.typography.labelLarge, color = if (ui.isError) c.danger else c.success)
                    }
                }

                // 主操作按钮
                when {
                    otpActive && mode == AuthMode.OTP -> LexiButton(
                        text = "验证并登录",
                        enabled = code.length >= 6,
                        loading = ui.loading,
                        modifier = Modifier.fillMaxWidth(),
                        icon = LexiIcons.ArrowForward,
                        onClick = { vm.verifyOtp(ui.otpEmail, code) }
                    )
                    otpActive && mode == AuthMode.RESET -> LexiButton(
                        text = "确认重置密码",
                        enabled = code.length >= 6 && newPassword.length >= 6,
                        loading = ui.loading,
                        modifier = Modifier.fillMaxWidth(),
                        icon = LexiIcons.CheckCircle,
                        onClick = { vm.resetPasswordWithOtp(ui.otpEmail, code, newPassword) }
                    )
                    mode == AuthMode.OTP -> LexiButton(
                        text = "发送验证码",
                        enabled = email.isNotBlank() && cooldown == 0,
                        loading = ui.loading,
                        modifier = Modifier.fillMaxWidth(),
                        icon = LexiIcons.Sparkle,
                        onClick = {
                            cooldown = 60
                            vm.sendOtp(email, OtpFlow.SIGN_IN)
                        }
                    )
                    mode == AuthMode.PASSWORD || mode == AuthMode.SIGNUP -> LexiButton(
                        text = if (mode == AuthMode.SIGNUP) "注册并登录" else "登录",
                        enabled = email.isNotBlank() && password.length >= 6,
                        loading = ui.loading,
                        modifier = Modifier.fillMaxWidth(),
                        icon = if (mode == AuthMode.SIGNUP) LexiIcons.Sparkle else LexiIcons.ArrowForward,
                        onClick = {
                            if (mode == AuthMode.SIGNUP) vm.signUp(email, password) else vm.signIn(email, password)
                        }
                    )
                    else -> LexiButton(
                        text = "发送重置验证码",
                        enabled = email.isNotBlank() && cooldown == 0,
                        loading = ui.loading,
                        modifier = Modifier.fillMaxWidth(),
                        icon = LexiIcons.Refresh,
                        onClick = {
                            cooldown = 60
                            vm.sendOtp(email, OtpFlow.RESET_PASSWORD)
                        }
                    )
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.Center
                ) {
                    TextButton(onClick = {
                        mode = if (mode == AuthMode.OTP) AuthMode.PASSWORD else AuthMode.OTP
                        vm.cancelOtp()
                        vm.clearMessage()
                        code = ""
                        cooldown = 0
                    }) {
                        Text(if (mode == AuthMode.OTP) "密码登录 / 注册" else "使用验证码登录")
                    }
                    when (mode) {
                        AuthMode.OTP -> TextButton(onClick = {
                            mode = AuthMode.RESET
                            vm.cancelOtp()
                            vm.clearMessage()
                            code = ""
                            cooldown = 0
                        }) {
                            Text("忘记密码")
                        }
                        AuthMode.PASSWORD -> TextButton(onClick = {
                            mode = AuthMode.SIGNUP
                            vm.clearMessage()
                        }) {
                            Text("注册新账号")
                        }
                        AuthMode.SIGNUP -> TextButton(onClick = {
                            mode = AuthMode.PASSWORD
                            vm.clearMessage()
                        }) {
                            Text("已有账号？去登录")
                        }
                        AuthMode.RESET -> TextButton(onClick = {
                            mode = AuthMode.PASSWORD
                            vm.clearMessage()
                            code = ""
                            cooldown = 0
                        }) {
                            Text("返回密码登录")
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "个人自用 · 离线可用 · 多设备自动同步",
                style = MaterialTheme.typography.labelMedium,
                color = c.textSecondary,
                textAlign = TextAlign.Center
            )
        }
    }
}
