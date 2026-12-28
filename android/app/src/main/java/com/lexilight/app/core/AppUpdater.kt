package com.lexilight.app.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.lexilight.app.BuildConfig
import com.lexilight.app.data.remote.SupabaseModule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/** 云端版本元数据：由后台/发布脚本上传至 app-dist/releases/version.json */
@Serializable
data class AppRelease(
    @SerialName("version_code") val versionCode: Int = 0,
    @SerialName("version_name") val versionName: String = "",
    @SerialName("apk_path") val apkPath: String = "",
    @SerialName("size_bytes") val sizeBytes: Long = 0L,
    val sha256: String = "",
    val changelog: List<String> = emptyList(),
    @SerialName("min_supported") val minSupported: Int = 1
) {
    val apkUrl: String get() = Config.DIST_BASE + "/" + apkPath.trimStart('/')
    val isNewer: Boolean get() = versionCode > BuildConfig.VERSION_CODE
}

data class UpdateDownloadState(
    val active: Boolean = false,
    val progress: Int = 0,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val readyToInstall: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false
)

/** 检查更新结果：区分「有新版 / 已是最新 / 检查失败」，避免网络异常误报已是最新 */
sealed interface UpdateCheckResult {
    data class Available(val release: AppRelease) : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data class Failed(val reason: String) : UpdateCheckResult
}

/**
 * App 内下载更新：检查 version.json → 比对 versionCode → 流式下载 APK（含 SHA-256 校验）
 * → FileProvider 调起系统安装器。仅从公共分发桶读取，不注入用户 token。
 */
object AppUpdater {
    private val _release = MutableStateFlow<AppRelease?>(null)
    val release: StateFlow<AppRelease?> = _release.asStateFlow()
    private val _download = MutableStateFlow(UpdateDownloadState())
    val download: StateFlow<UpdateDownloadState> = _download.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var app: Context? = null
    private var downloadJob: Job? = null
    private var lastCheckAt = 0L

    fun init(context: Context) {
        app = context.applicationContext
        // 进程被系统回收后，若此前已下载完新版本安装包则恢复「安装更新」按钮（例如去系统设置允许安装未知应用返回后）
        val apk = File(context.getExternalFilesDir("apk"), "lexilight-update.apk")
        val meta = File(context.getExternalFilesDir("apk"), "update_version.txt")
        val targetCode = meta.takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull() ?: 0
        if (apk.exists() && targetCode > BuildConfig.VERSION_CODE) {
            _download.value = UpdateDownloadState(
                active = false, progress = 100, readyToInstall = true,
                message = "安装包已就绪，点击安装即可更新"
            )
        }
    }

    /** 后台静默检查（启动/前台恢复时调用） */
    fun checkAsync(force: Boolean = false) {
        if (app == null) return
        scope.launch { check(force) }
    }

    /** 检查云端版本；force=true 用于「我的」页手动检查 */
    suspend fun check(force: Boolean = false): UpdateCheckResult = withContext(Dispatchers.IO) {
        if (app == null) return@withContext UpdateCheckResult.Failed("更新服务未初始化")
        if (!force && System.currentTimeMillis() - lastCheckAt < 10 * 60_000L) {
            return@withContext _release.value?.takeIf { it.isNewer && it.apkPath.isNotBlank() }
                ?.let { UpdateCheckResult.Available(it) } ?: UpdateCheckResult.UpToDate
        }
        lastCheckAt = System.currentTimeMillis()
        runCatching {
            val url = Config.APP_VERSION_URL + "?t=" + System.currentTimeMillis()
            val req = Request.Builder().url(url).get().build()
            SupabaseModule.downloadClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext UpdateCheckResult.Failed("HTTP ${resp.code}")
                val body = resp.body?.string().orEmpty()
                val rel = SupabaseModule.json.decodeFromString<AppRelease>(body)
                _release.value = rel
                if (rel.isNewer && rel.apkPath.isNotBlank()) UpdateCheckResult.Available(rel)
                else UpdateCheckResult.UpToDate
            }
        }.getOrElse { UpdateCheckResult.Failed(it.message ?: "网络异常") }
    }

    fun download(rel: AppRelease) {
        val ctx = app ?: return
        if (downloadJob?.isActive == true) return
        downloadJob = scope.launch {
            _download.value = UpdateDownloadState(active = true, progress = 0, message = "正在下载新版本…")
            val dir = File(ctx.getExternalFilesDir("apk"), "")
            dir.mkdirs()
            val target = File(dir, "lexilight-update.apk")
            if (target.exists()) target.delete()
            runCatching {
                val req = Request.Builder().url(rel.apkUrl + "?t=" + System.currentTimeMillis()).get().build()
                SupabaseModule.downloadClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful || resp.body == null) {
                        throw IllegalStateException("下载失败 (HTTP ${resp.code})")
                    }
                    val body = resp.body!!
                    val total = if (rel.sizeBytes > 0) rel.sizeBytes else body.contentLength()
                    var downloaded = 0L
                    var lastPct = -1
                    body.byteStream().use { input ->
                        target.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                downloaded += n
                                val pct = if (total > 0) (downloaded * 100 / total).toInt().coerceIn(0, 100) else 0
                                if (pct != lastPct) {
                                    lastPct = pct
                                    _download.value = UpdateDownloadState(
                                        active = true, progress = pct, downloadedBytes = downloaded, totalBytes = total,
                                        message = "正在下载新版本… $pct%"
                                    )
                                }
                            }
                        }
                    }
                }
                if (rel.sha256.isNotBlank() && !sha256Matches(target, rel.sha256)) {
                    target.delete()
                    throw IllegalStateException("安装包校验失败，请重新下载")
                }
                File(dir, "update_version.txt").writeText(rel.versionCode.toString())
                _download.value = UpdateDownloadState(
                    active = false, progress = 100, readyToInstall = true,
                    message = "下载完成，点击安装即可更新"
                )
            }.onFailure {
                target.delete()
                _download.value = UpdateDownloadState(
                    active = false, message = it.message ?: "下载失败，请检查网络", isError = true
                )
            }
        }
    }

    fun cancel() {
        downloadJob?.cancel()
        downloadJob = null
        app?.let {
            File(it.getExternalFilesDir("apk"), "lexilight-update.apk").delete()
            File(it.getExternalFilesDir("apk"), "update_version.txt").delete()
        }
        _download.value = UpdateDownloadState()
    }

    /** 调起系统安装器；Android 10+ 需先允许用户安装未知应用 */
    fun install(context: Context) {
        val apk = File(context.getExternalFilesDir("apk"), "lexilight-update.apk")
        if (!apk.exists()) {
            _download.value = UpdateDownloadState(message = "安装包不存在，请重新下载", isError = true)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            runCatching {
                val settings = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(settings)
            }
            _download.value = UpdateDownloadState(readyToInstall = true, message = "请允许「安装未知应用」后，再点一次安装")
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }.onFailure {
            _download.value = UpdateDownloadState(readyToInstall = true, message = "无法调起安装器：${it.message}", isError = true)
        }
    }

    private fun sha256Matches(file: File, expected: String): Boolean {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        val hex = md.digest().joinToString("") { "%02x".format(it) }
        return hex.equals(expected.trim(), ignoreCase = true)
    }
}
