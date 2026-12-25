package com.lexilight.app.data.remote

import com.lexilight.app.data.local.CustomWordbookEntity
import com.lexilight.app.data.local.CustomWordbookItemEntity
import com.lexilight.app.data.local.ReadingArticleEntity
import com.lexilight.app.data.local.StudyRecordEntity
import com.lexilight.app.data.local.SyncErrorEntity
import com.lexilight.app.data.local.UserWordEntity
import com.lexilight.app.data.local.WordItemEntity
import com.lexilight.app.data.local.WordLibEntity
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Query
import retrofit2.http.Url

// ---------------- Auth (GoTrue) DTO ----------------
@Serializable
data class AuthUserDto(val id: String = "", val email: String = "")

@Serializable
data class AuthSessionDto(
    @SerialName("access_token") val access_token: String = "",
    @SerialName("refresh_token") val refresh_token: String = "",
    @SerialName("expires_in") val expires_in: Long = 3600L,
    val user: AuthUserDto? = null
)

@Serializable
data class PasswordRequest(val email: String, val password: String)

@Serializable
data class EmailRequest(val email: String)

/** 邮箱验证码：create_user=true 时首次验证会自动创建账号，无需再点邮件确认链接 */
@Serializable
data class OtpRequest(
    val email: String,
    // 不设默认值：kotlinx.serialization 默认 encodeDefaults=false，
    // 有默认值的字段若传入默认值会被省略，导致 GoTrue 收不到 create_user
    @SerialName("create_user") val create_user: Boolean
)

/** type: "email" 用于登录/注册验证码；"recovery" 用于重置密码验证码 */
@Serializable
data class VerifyOtpRequest(
    val email: String,
    val token: String,
    // 同上，去掉默认值以保证 type 一定被序列化进请求体
    val type: String
)

@Serializable
data class RefreshRequest(@SerialName("refresh_token") val refresh_token: String)

@Serializable
data class UpdatePasswordRequest(val password: String)

@Serializable
data class ErrorDto(
    val msg: String? = null,
    val error: String? = null,
    val error_description: String? = null,
    @SerialName("error_code") val error_code: String? = null
)

interface AuthApi {
    @POST("auth/v1/signup")
    suspend fun signUp(@Body body: PasswordRequest): Response<AuthSessionDto>

    @POST("auth/v1/token?grant_type=password")
    suspend fun signIn(@Body body: PasswordRequest): Response<AuthSessionDto>

    @POST("auth/v1/token?grant_type=refresh_token")
    suspend fun refresh(@Body body: RefreshRequest): Response<AuthSessionDto>

    @POST("auth/v1/recover")
    suspend fun recover(@Body body: EmailRequest): Response<ResponseBody>

    @POST("auth/v1/otp")
    suspend fun sendOtp(@Body body: OtpRequest): Response<ResponseBody>

    @POST("auth/v1/verify")
    suspend fun verifyOtp(@Body body: VerifyOtpRequest): Response<AuthSessionDto>

    @PUT("auth/v1/user")
    suspend fun updatePassword(@Body body: UpdatePasswordRequest): Response<AuthUserDto>

    @GET("auth/v1/user")
    suspend fun me(): Response<AuthUserDto>

    @POST("auth/v1/logout")
    suspend fun logout(): Response<ResponseBody>
}

/**
 * PostgREST 接口：显式列出 7 张业务表，避免泛型在运行期被擦除导致 Retrofit 解析失败。
 * 增量拉取统一使用 updated_at=gte.<cursor>&order=updated_at.asc&limit=1000。
 * UPSERT 统一使用客户端 UUID 主键 + Prefer: resolution=merge-duplicates。
 */
interface RestApi {
    companion object {
        const val UPSERT = "resolution=merge-duplicates,return=representation"
    }

    @GET("rest/v1/word_lib")
    suspend fun pullWordLib(
        @Query("select") select: String = "*",
        @Query("updated_at") filter: String,
        @Query("order") order: String = "updated_at.asc",
        @Query("limit") limit: Int = 1000,
        @Query("offset") offset: Int = 0
    ): Response<List<WordLibEntity>>

    @GET("rest/v1/word_item")
    suspend fun pullWordItem(
        @Query("select") select: String = "*",
        @Query("updated_at") filter: String,
        @Query("order") order: String = "updated_at.asc",
        @Query("limit") limit: Int = 1000,
        @Query("offset") offset: Int = 0
    ): Response<List<WordItemEntity>>

    @GET("rest/v1/user_word")
    suspend fun pullUserWord(
        @Query("select") select: String = "*",
        @Query("updated_at") filter: String,
        @Query("order") order: String = "updated_at.asc",
        @Query("limit") limit: Int = 1000,
        @Query("offset") offset: Int = 0
    ): Response<List<UserWordEntity>>

    @GET("rest/v1/custom_wordbook")
    suspend fun pullWordbook(
        @Query("select") select: String = "*",
        @Query("updated_at") filter: String,
        @Query("order") order: String = "updated_at.asc",
        @Query("limit") limit: Int = 1000,
        @Query("offset") offset: Int = 0
    ): Response<List<CustomWordbookEntity>>

    @GET("rest/v1/custom_wordbook_item")
    suspend fun pullWordbookItem(
        @Query("select") select: String = "*",
        @Query("updated_at") filter: String,
        @Query("order") order: String = "updated_at.asc",
        @Query("limit") limit: Int = 1000,
        @Query("offset") offset: Int = 0
    ): Response<List<CustomWordbookItemEntity>>

    @GET("rest/v1/reading_article")
    suspend fun pullArticle(
        @Query("select") select: String = "*",
        @Query("updated_at") filter: String,
        @Query("order") order: String = "updated_at.asc",
        @Query("limit") limit: Int = 1000,
        @Query("offset") offset: Int = 0
    ): Response<List<ReadingArticleEntity>>

    /** 公共短文（后台发布，is_saved=false）：所有登录账号可读，按全量分页拉取，不依赖增量游标 */
    @GET("rest/v1/reading_article")
    suspend fun pullPublicArticle(
        @Query("select") select: String = "*",
        @Query("is_saved") savedFilter: String = "eq.false",
        @Query("order") order: String = "updated_at.asc",
        @Query("limit") limit: Int = 1000,
        @Query("offset") offset: Int = 0
    ): Response<List<ReadingArticleEntity>>

    @GET("rest/v1/study_record")
    suspend fun pullStudyRecord(
        @Query("select") select: String = "*",
        @Query("updated_at") filter: String,
        @Query("order") order: String = "updated_at.asc",
        @Query("limit") limit: Int = 1000,
        @Query("offset") offset: Int = 0
    ): Response<List<StudyRecordEntity>>

    @POST("rest/v1/user_word")
    suspend fun pushUserWord(
        @Body rows: List<UserWordEntity>,
        @Header("Prefer") prefer: String = UPSERT
    ): Response<List<UserWordEntity>>

    @POST("rest/v1/word_item")
    suspend fun pushWordItem(
        @Body rows: List<WordItemEntity>,
        @Header("Prefer") prefer: String = UPSERT
    ): Response<List<WordItemEntity>>

    @POST("rest/v1/custom_wordbook")
    suspend fun pushWordbook(
        @Body rows: List<CustomWordbookEntity>,
        @Header("Prefer") prefer: String = UPSERT
    ): Response<List<CustomWordbookEntity>>

    @POST("rest/v1/custom_wordbook_item")
    suspend fun pushWordbookItem(
        @Body rows: List<CustomWordbookItemEntity>,
        @Header("Prefer") prefer: String = UPSERT
    ): Response<List<CustomWordbookItemEntity>>

    @POST("rest/v1/reading_article")
    suspend fun pushArticle(
        @Body rows: List<ReadingArticleEntity>,
        @Header("Prefer") prefer: String = UPSERT
    ): Response<List<ReadingArticleEntity>>

    @POST("rest/v1/study_record")
    suspend fun pushStudyRecord(
        @Body rows: List<StudyRecordEntity>,
        @Header("Prefer") prefer: String = UPSERT
    ): Response<List<StudyRecordEntity>>

    @POST("rest/v1/sync_error_log")
    suspend fun pushSyncError(
        @Body rows: List<SyncErrorEntity>,
        @Header("Prefer") prefer: String = "return=minimal"
    ): Response<ResponseBody>
}

/** Retrofit 入口通过 @Url 支持任意路径（用于未来扩展外部免费词典查询） */
interface ExternalDictApi {
    @GET
    suspend fun lookup(@Url url: String): Response<String>
}
