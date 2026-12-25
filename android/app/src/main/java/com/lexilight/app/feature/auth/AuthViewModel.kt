package com.lexilight.app.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lexilight.app.data.remote.AuthSessionDto
import com.lexilight.app.data.remote.ErrorDto
import com.lexilight.app.data.remote.OtpRequest
import com.lexilight.app.data.remote.PasswordRequest
import com.lexilight.app.data.remote.SupabaseModule
import com.lexilight.app.data.remote.UpdatePasswordRequest
import com.lexilight.app.data.remote.VerifyOtpRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import retrofit2.Response

/** 验证码用途：登录/自动注册，或重置密码 */
enum class OtpFlow { NONE, SIGN_IN, RESET_PASSWORD }

data class AuthUiState(
    val loading: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false,
    val otpFlow: OtpFlow = OtpFlow.NONE,
    val otpEmail: String = "",
    val passwordResetDone: Boolean = false
)

class AuthViewModel : ViewModel() {
    private val api = SupabaseModule.authApi
    private val store = SupabaseModule.sessionStore

    val session = store.sessionFlow.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val _ui = MutableStateFlow(AuthUiState())
    val ui: StateFlow<AuthUiState> = _ui.asStateFlow()

    init {
        // 会话过期时自动回到登录页并提示
        viewModelScope.launch {
            store.sessionExpired.collect {
                _ui.value = AuthUiState(message = "登录状态已过期，请重新登录", isError = true)
            }
        }
    }

    /** 密码登录（兼容已用密码注册过的账号） */
    fun signIn(email: String, password: String) = execute("登录失败") {
        val resp = api.signIn(PasswordRequest(email.trim(), password))
        handleSession(resp, "登录成功，欢迎使用词光")
    }

    /** 邮箱 + 密码注册：无需邮件验证码；若注册直接返回会话则自动登录 */
    fun signUp(email: String, password: String) = execute("注册失败") {
        val target = email.trim()
        if (!target.contains("@") || !target.substringAfter("@").contains(".")) {
            _ui.value = _ui.value.copy(message = "请输入正确的邮箱地址", isError = true)
            return@execute
        }
        if (password.length < 6) {
            _ui.value = _ui.value.copy(message = "密码至少 6 位", isError = true)
            return@execute
        }
        val resp = api.signUp(PasswordRequest(target, password))
        val body = resp.body()
        if (resp.isSuccessful && body != null && body.access_token.isNotBlank()) {
            handleSession(resp, "注册成功，欢迎使用词光")
        } else if (resp.isSuccessful) {
            // 服务端开启了邮箱确认且未返回会话
            _ui.value = AuthUiState(message = "注册成功，请前往邮箱完成确认后再登录")
        } else {
            _ui.value = _ui.value.copy(message = friendlyError(resp), isError = true)
        }
    }

    /** 发送 6 位邮箱验证码；SIGN_IN 流程下首次验证会自动创建账号 */
    fun sendOtp(email: String, flow: OtpFlow) = execute("发送验证码失败") {
        val target = email.trim()
        if (target.isBlank()) {
            _ui.value = AuthUiState(message = "请先填写邮箱", isError = true)
            return@execute
        }
        val resp = api.sendOtp(OtpRequest(target, create_user = flow == OtpFlow.SIGN_IN))
        if (resp.isSuccessful) {
            _ui.value = AuthUiState(
                otpFlow = flow,
                otpEmail = target,
                message = "验证码已发送至 $target，请查收邮件"
            )
        } else {
            _ui.value = AuthUiState(
                otpFlow = OtpFlow.NONE,
                message = friendlyError(resp),
                isError = true
            )
        }
    }

    /** 验证码登录 / 自动注册：无需点击邮件确认链接 */
    fun verifyOtp(email: String, token: String) = execute("验证失败") {
        val code = token.trim()
        if (code.length < 6) {
            _ui.value = _ui.value.copy(message = "请输入邮件中的验证码", isError = true)
            return@execute
        }
        val resp = api.verifyOtp(VerifyOtpRequest(email.trim(), code, type = "email"))
        handleSession(resp, "登录成功，欢迎使用词光", keepOtpOnError = true)
    }

    /** 验证码重置密码：先校验 recovery 验证码，再用临时会话更新密码 */
    fun resetPasswordWithOtp(email: String, token: String, newPassword: String) = execute("重置密码失败") {
        val code = token.trim()
        if (code.length < 6) {
            _ui.value = _ui.value.copy(message = "请输入邮件中的验证码", isError = true)
            return@execute
        }
        if (newPassword.length < 6) {
            _ui.value = _ui.value.copy(message = "新密码至少 6 位", isError = true)
            return@execute
        }
        val resp = api.verifyOtp(VerifyOtpRequest(email.trim(), code, type = "recovery"))
        val body = resp.body()
        if (!resp.isSuccessful || body == null || body.access_token.isBlank()) {
            _ui.value = _ui.value.copy(message = friendlyError(resp), isError = true)
            return@execute
        }
        store.save(body)
        val update = api.updatePassword(UpdatePasswordRequest(newPassword))
        store.clear()
        if (update.isSuccessful) {
            _ui.value = AuthUiState(message = "密码已重置，请用新密码登录", passwordResetDone = true)
        } else {
            _ui.value = AuthUiState(message = friendlyError(update), isError = true)
        }
    }

    fun signOut() = viewModelScope.launch {
        runCatching { api.logout() }
        store.clear()
        SupabaseModule.syncManager.cancel()
        _ui.value = AuthUiState()
    }

    fun clearMessage() { _ui.value = _ui.value.copy(message = null, isError = false) }

    fun cancelOtp() { _ui.value = AuthUiState() }

    private suspend fun handleSession(
        resp: Response<AuthSessionDto>,
        okMsg: String,
        keepOtpOnError: Boolean = false
    ) {
        val body = resp.body()
        if (resp.isSuccessful && body != null && body.access_token.isNotBlank()) {
            store.save(body)
            // 登录成功后立即自动同步：首次登录即可拉取公共词库与云端学习进度
            SupabaseModule.syncManager.syncNow()
            _ui.value = AuthUiState(message = okMsg)
        } else {
            _ui.value = _ui.value.copy(message = friendlyError(resp), isError = true)
            if (!keepOtpOnError) _ui.value = _ui.value.copy(otpFlow = OtpFlow.NONE)
        }
    }

    private fun execute(fallback: String, block: suspend () -> Unit) = viewModelScope.launch {
        _ui.value = _ui.value.copy(loading = true, message = null, isError = false)
        runCatching { block() }.onFailure {
            _ui.value = _ui.value.copy(message = it.message ?: fallback, isError = true)
        }
    }

    private fun friendlyError(resp: Response<*>): String = runCatching {
        val raw = resp.errorBody()?.string().orEmpty()
        val dto = SupabaseModule.json.decodeFromString<ErrorDto>(raw)
        val code = dto.error_code ?: ""
        val msg = dto.error_description ?: dto.msg ?: dto.error.orEmpty()
        when {
            resp.code() == 429 || code == "over_email_send_rate_limit" || code == "over_request_rate_limit" ->
                "操作过于频繁，请稍后再试"
            code == "invalid_credentials" || msg.contains("Invalid login credentials", ignoreCase = true) ->
                "邮箱或密码不正确"
            code == "user_already_exists" || code == "email_exists" || msg.contains("already registered", ignoreCase = true) ->
                "该邮箱已注册，请直接登录"
            code == "weak_password" || msg.contains("Password should", ignoreCase = true) ->
                "密码强度不足，请至少 6 位并包含字母和数字"
            msg.contains("confirmation email", ignoreCase = true) ->
                "邮件服务暂时不可用，可改用邮箱密码注册 / 登录"
            code == "otp_expired" || msg.contains("expired", ignoreCase = true) ->
                "验证码已过期，请重新发送"
            msg.contains("Invalid", ignoreCase = true) && code == "otp_invalid" ->
                "验证码不正确，请核对后重试"
            msg.isNotBlank() -> msg
            else -> "请求失败 (${resp.code()})"
        }
    }.getOrDefault("请求失败 (${resp.code()})")
}
