package cc.ysmao.appletv

import android.content.Context
import com.google.gson.annotations.SerializedName
import com.google.gson.Gson
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Headers
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.withTimeoutOrNull

data class CmsResponse(
    val code: Int = 0, val msg: String? = null, val page: Int = 1,
    val pagecount: Int = 1, val limit: Int = 20, val total: Int = 0,
    @SerializedName("retry_after") val retryAfterSeconds: Long = 0L,
    @SerializedName("search_interval_seconds") val searchIntervalSeconds: Int = 0,
    val list: List<Movie> = emptyList(),
    @SerializedName("class") val categories: List<MovieCategory> = emptyList()
)
data class Movie(
    @SerializedName("vod_id") val vodId: Int = 0,
    @SerializedName("vod_name") val vodName: String = "",
    @SerializedName("vod_pic") val vodPic: String? = null,
    @SerializedName("vod_pic_slide") val vodPicSlide: String? = null,
    @SerializedName("vod_level") val vodLevel: Int = 0,
    @SerializedName("vod_remarks") val vodRemarks: String? = null,
    @SerializedName("type_id") val typeId: Int = 0,
    @SerializedName("type_name") val typeName: String? = null,
    @SerializedName("vod_en") val vodEn: String? = null,
    @SerializedName("vod_time") val vodTime: String? = null,
    @SerializedName("vod_play_from") val vodPlayFrom: String? = null,
    @SerializedName("vod_play_url") val vodPlayUrl: String? = null,
    @SerializedName("vod_content") val vodContent: String? = null,
    @SerializedName("vod_actor") val vodActor: String? = null,
    @SerializedName("vod_director") val vodDirector: String? = null,
    @SerializedName("vod_year") val vodYear: String? = null,
    @SerializedName("vod_area") val vodArea: String? = null,
    @SerializedName("vod_lang") val vodLang: String? = null,
    @SerializedName("vod_score") val vodScore: String? = null
)
data class MovieCategory(
    @SerializedName("type_id") val typeId: Int = 0,
    @SerializedName("type_pid") val typePid: Int = 0,
    @SerializedName("type_name") val typeName: String = ""
)
data class NicknameUpdateData(@SerializedName("nickname") val nickname: String = "")
data class NicknameUpdateResponse(val code: Int = 0, val msg: String? = null, val data: NicknameUpdateData? = null)
data class CmsUserResponse(val code: Int = 0, val msg: String? = null, @SerializedName("retry_after") val retryAfterSeconds: Int = 0)
data class SessionStartData(val token: String = "", @SerializedName("max_sessions") val maxSessions: Int = 0)
data class SessionStartResponse(val code: Int = 0, val msg: String? = null, val data: SessionStartData? = null)
data class RedeemData(
    @SerializedName("member_type") val memberType: String = "vip",
    @SerializedName("device_limit") val deviceLimit: Int = 0,
    @SerializedName("expires_at") val expiresAt: Long = 0L,
    @SerializedName("vip_expires_at") val vipExpiresAt: Long = 0L,
    @SerializedName("experience_expires_at") val experienceExpiresAt: Long = 0L,
    val days: Int = 0
)
data class RedeemResponse(val code: Int = 0, val msg: String? = null, val data: RedeemData? = null)
data class RedeemRecord(
    val id: Long = 0,
    @SerializedName("card_type") val cardType: String = "",
    val days: Int = 0,
    @SerializedName("expires_at") val expiresAt: Long = 0L,
    @SerializedName("created_at") val createdAt: Long = 0L
)
data class RedeemHistoryResponse(val code: Int = 0, val msg: String? = null, val data: List<RedeemRecord> = emptyList())
data class CmsAnnouncement(
    val id: Int = 0,
    val title: String = "",
    val content: String = "",
    val type: String = "normal",
    @SerializedName("is_top") val isTop: Int = 0,
    @SerializedName("created_at") val createdAt: Long = 0L,
    @SerializedName("card_code") val cardCode: String = "",
    @SerializedName("force_popup") val forcePopup: Int = 0,
    @SerializedName("popup_interval") val popupInterval: Int = 0,
    @SerializedName("notice_version") val noticeVersion: Int = 1,
    @SerializedName("should_popup") val shouldPopup: Int = 0,
    @SerializedName("home_display") val homeDisplay: Int = 1
)
data class AnnouncementResponse(val code: Int = 0, val msg: String? = null, val data: List<CmsAnnouncement> = emptyList())
data class AppConfigData(
    @SerializedName("registration_enabled") val registrationEnabled: Int = 1,
    @SerializedName("registration_email_enabled") val registrationEmailEnabled: Int = 1,
    @SerializedName("registration_username_enabled") val registrationUsernameEnabled: Int = 0,
    @SerializedName("email_send_interval") val emailSendInterval: Int = 60,
    @SerializedName("password_change_verify_mode") val passwordChangeVerifyMode: String = "old",
    @SerializedName("password_reset_enabled") val passwordResetEnabled: Int = 1,
    @SerializedName("registration_gift_enabled") val registrationGiftEnabled: Int = 0,
    @SerializedName("registration_gift_days") val registrationGiftDays: Int = 3,
    @SerializedName("registration_gift_type") val registrationGiftType: String = "experience",
    @SerializedName("max_accounts_per_device") val maxAccountsPerDevice: Int = 1,
    @SerializedName("max_concurrent_sessions") val maxConcurrentSessions: Int = 2,
    @SerializedName("allow_nonmember_play") val allowNonmemberPlay: Int = 1,
    @SerializedName("allow_nonmember_download") val allowNonmemberDownload: Int = 0,
    @SerializedName("allow_nonmember_cast") val allowNonmemberCast: Int = 1,
    @SerializedName("allow_experience_play") val allowExperiencePlay: Int = 1,
    @SerializedName("allow_experience_download") val allowExperienceDownload: Int = 0,
    @SerializedName("cms_email_registration") val cmsEmailRegistration: Int = 0,
    @SerializedName("cms_phone_registration") val cmsPhoneRegistration: Int = 0,
    @SerializedName("cms_registration_open") val cmsRegistrationOpen: Int = 1,
    @SerializedName("cms_user_status") val cmsUserStatus: Int = 1,
    @SerializedName("contact_email") val contactEmail: String = "",
    @SerializedName("vip_avatar_enabled") val vipAvatarEnabled: Int = 1
)
data class AppConfigResponse(val code: Int = 0, val msg: String? = null, val data: AppConfigData? = null)
data class MemberInfoData(
    @SerializedName("is_login") val isLogin: Boolean = false,
    @SerializedName("is_vip") val isVip: Boolean = false,
    @SerializedName("user_id") val userId: Int = 0,
    @SerializedName("user_name") val userName: String = "",
    @SerializedName("user_nick_name") val nickname: String = "",
    @SerializedName("user_email") val userEmail: String = "",
    @SerializedName("group_id") val groupId: Int = 1,
    @SerializedName("group_name") val groupName: String = "普通用户",
    @SerializedName("member_type") val memberType: String = "vip",
    @SerializedName("expires_at") val expiresAt: Long = 0L,
    @SerializedName("vip_expires_at") val vipExpiresAt: Long = 0L,
    @SerializedName("experience_expires_at") val experienceExpiresAt: Long = 0L,
    @SerializedName("is_experience") val isExperience: Boolean = false
)
data class MemberInfoResponse(val code: Int = 0, val msg: String? = null, val data: MemberInfoData? = null)
data class PermissionData(val allowed: Boolean = false, @SerializedName("is_login") val isLogin: Boolean = false, @SerializedName("is_vip") val isVip: Boolean = false, @SerializedName("member_type") val memberType: String = "none")
data class PermissionResponse(val code: Int = 0, val msg: String? = null, val data: PermissionData? = null)
data class PermissionSnapshotData(
    @SerializedName("is_login") val isLogin: Boolean = false,
    @SerializedName("is_vip") val isVip: Boolean = false,
    @SerializedName("member_type") val memberType: String = "none",
    @SerializedName("expires_at") val expiresAt: Long = 0L,
    @SerializedName("vip_expires_at") val vipExpiresAt: Long = 0L,
    @SerializedName("experience_expires_at") val experienceExpiresAt: Long = 0L,
    val permissions: Map<String, Boolean> = emptyMap()
)
data class PermissionSnapshotResponse(val code: Int = 0, val msg: String? = null, val data: PermissionSnapshotData? = null)

data class AppUpdateData(
    @SerializedName("version_name") val versionName: String = "",
    @SerializedName("version_code") val versionCode: Long = 0L,
    @SerializedName("apk_url") val apkUrl: String = "",
    @SerializedName("apk_sha256") val apkSha256: String = "",
    @SerializedName("plugin_url") val pluginUrl: String = "",
    @SerializedName("plugin_sha256") val pluginSha256: String = "",
    @SerializedName("release_notes") val releaseNotes: String = "",
    @SerializedName("published_at") val publishedAt: String = "",
    @SerializedName("release_url") val releaseUrl: String = "",
    @SerializedName("force_update") val forceUpdate: Boolean = false,
    @SerializedName("min_version_code") val minVersionCode: Long = 0L,
    @SerializedName("download_mode") val downloadMode: String = "legacy",
    @SerializedName("download_enabled") val downloadEnabled: Boolean = true
)
data class AppUpdateResponse(val code: Int = 0, val msg: String? = null, val data: AppUpdateData? = null)
data class UpdateGrantData(
    @SerializedName("download_path") val downloadPath: String = "",
    val token: String = "",
    @SerializedName("expires_at") val expiresAt: Long = 0L,
    @SerializedName("file_size") val fileSize: Long = 0L,
    @SerializedName("version_name") val versionName: String = ""
)
data class UpdateGrantResponse(val code: Int = 0, val msg: String? = null, val data: UpdateGrantData? = null)

data class HomePluginConfig(
    @SerializedName("category_limit") val categoryLimit: Int = 12,
    @SerializedName("slide_limit") val slideLimit: Int = 8,
    @SerializedName("splash_image") val splashImage: String? = null,
    @SerializedName("splash_duration") val splashDuration: Int = 2200,
    @SerializedName("splash_ad_enabled") val splashAdEnabled: Int = 0,
    @SerializedName("splash_ad_expires_at") val splashAdExpiresAt: Long = 0L,
    @SerializedName("splash_media_type") val splashMediaType: String = "image",
    @SerializedName("splash_video") val splashVideo: String = "",
    @SerializedName("splash_skip_enabled") val splashSkipEnabled: Int = 1,
    @SerializedName("splash_skip_after") val splashSkipAfter: Int = 5,
    @SerializedName("splash_click_url") val splashClickUrl: String = "",
    @SerializedName("ad_vip_free") val adVipFree: Int = 0,
    @SerializedName("ad_svip_free") val adSvipFree: Int = 1,
    @SerializedName("splash_vip_free") val splashVipFree: Int = 0,
    @SerializedName("preroll_enabled") val prerollEnabled: Int = 0,
    @SerializedName("preroll_expires_at") val prerollExpiresAt: Long = 0L,
    @SerializedName("preroll_media_type") val prerollMediaType: String = "video",
    @SerializedName("preroll_media_url") val prerollMediaUrl: String = "",
    @SerializedName("preroll_click_url") val prerollClickUrl: String = "",
    @SerializedName("preroll_duration") val prerollDuration: Int = 15,
    @SerializedName("preroll_skip_enabled") val prerollSkipEnabled: Int = 1,
    @SerializedName("preroll_skip_after") val prerollSkipAfter: Int = 5,
    @SerializedName("preroll_vip_free") val prerollVipFree: Int = 0,
    @SerializedName("preroll_each_episode") val prerollEachEpisode: Int = 0,
    @SerializedName("pause_ad_enabled") val pauseAdEnabled: Int = 0,
    @SerializedName("pause_ad_expires_at") val pauseAdExpiresAt: Long = 0L,
    @SerializedName("pause_ad_media_type") val pauseAdMediaType: String = "image",
    @SerializedName("pause_ad_media_url") val pauseAdMediaUrl: String = "",
    @SerializedName("pause_ad_delay") val pauseAdDelay: Int = 5,
    @SerializedName("pause_ad_link") val pauseAdLink: String = "",
    @SerializedName("pause_ad_vip_free") val pauseAdVipFree: Int = 0,
    @SerializedName("pause_ad_frequency") val pauseAdFrequency: Int = 1,
    @SerializedName("popup_ad_enabled") val popupAdEnabled: Int = 0,
    @SerializedName("popup_ad_expires_at") val popupAdExpiresAt: Long = 0L,
    @SerializedName("popup_ad_image") val popupAdImage: String = "",
    @SerializedName("popup_ad_click_url") val popupAdClickUrl: String = "",
    @SerializedName("popup_ad_pages") val popupAdPages: String = "home,category",
    @SerializedName("popup_ad_delay") val popupAdDelay: Int = 3,
    @SerializedName("popup_ad_daily_limit") val popupAdDailyLimit: Int = 2,
    @SerializedName("popup_ad_cooldown_hours") val popupAdCooldownHours: Int = 12,
    @SerializedName("popup_ad_vip_free") val popupAdVipFree: Int = 1,
    @SerializedName("home_banner_enabled") val homeBannerEnabled: Int = 0,
    @SerializedName("home_banner_expires_at") val homeBannerExpiresAt: Long = 0L,
    @SerializedName("home_banner_image") val homeBannerImage: String = "",
    @SerializedName("home_banner_link") val homeBannerLink: String = "",
    @SerializedName("home_banner_vip_free") val homeBannerVipFree: Int = 0,
    @SerializedName("home_feed_enabled") val homeFeedEnabled: Int = 0,
    @SerializedName("home_feed_expires_at") val homeFeedExpiresAt: Long = 0L,
    @SerializedName("home_feed_image") val homeFeedImage: String = "",
    @SerializedName("home_feed_link") val homeFeedLink: String = "",
    @SerializedName("home_feed_vip_free") val homeFeedVipFree: Int = 0,
    @SerializedName("feed_mode") val feedMode: String = "random",
    @SerializedName("feed_start") val feedStart: Int = 8,
    @SerializedName("feed_interval") val feedInterval: Int = 12,
    @SerializedName("feed_max") val feedMax: Int = 2,
    @SerializedName("feed_home") val feedHome: Int = 1,
    @SerializedName("feed_category") val feedCategory: Int = 1,
    @SerializedName("feed_search") val feedSearch: Int = 1,
    @SerializedName("detail_banner_enabled") val detailBannerEnabled: Int = 0,
    @SerializedName("detail_banner_expires_at") val detailBannerExpiresAt: Long = 0L,
    @SerializedName("detail_banner_image") val detailBannerImage: String = "",
    @SerializedName("detail_banner_link") val detailBannerLink: String = "",
    @SerializedName("detail_banner_vip_free") val detailBannerVipFree: Int = 0
)
data class HomePluginResponse(
    val code: Int = 0,
    val msg: String? = null,
    val config: HomePluginConfig? = null,
    val featured: List<Movie> = emptyList(),
    @SerializedName("all_categories") val allCategories: List<MovieCategory> = emptyList(),
    @SerializedName("player_remarks") val playerRemarks: Map<String, String> = emptyMap()
)

interface CmsApi {
    @FormUrlEncoded
    @POST("index.php/addons/apptvhome/api/sessionStart")
    suspend fun sessionStart(@Field("device_name") deviceName: String): Response<SessionStartResponse>

    @POST("index.php/addons/apptvhome/api/sessionLogout")
    suspend fun sessionLogout(): Response<CmsUserResponse>

    @GET("index.php/addons/apptvhome/api/appUpdate")
    suspend fun appUpdate(@Query("device_key") deviceKey: String): AppUpdateResponse

    @FormUrlEncoded
    @POST("index.php/addons/apptvhome/api/requestUpdateDownload")
    suspend fun requestUpdateDownload(
        @Field("device_key") deviceKey: String,
        @Field("version_code") versionCode: Long
    ): UpdateGrantResponse

    @GET("index.php/addons/apptvhome/api/index")
    suspend fun homePlugin(): HomePluginResponse

    @GET("index.php/addons/apptvhome/api/categoryFeed")
    suspend fun categoryFeed(
        @Query("type_id") typeId: Int,
        @Query("pg") page: Int = 1,
        @Query("pagesize") pageSize: Int = 24
    ): CmsResponse

    @retrofit2.http.Headers("Cache-Control: no-cache, no-store, max-age=0", "Pragma: no-cache")
    @GET("index.php/addons/apptvhome/api/member")
    suspend fun memberInfo(@Query("_profile_refresh") refreshToken: Long = System.currentTimeMillis()): MemberInfoResponse

    @GET("index.php/addons/apptvhome/api/checkPermissions")
    suspend fun checkPermissions(): PermissionSnapshotResponse

    @GET("index.php/addons/apptvhome/api/checkPermission")
    suspend fun checkPermission(@Query("feature") feature: String): PermissionResponse

    @POST("index.php/addons/apptvhome/api/sendPasswordCode")
    suspend fun sendPasswordCode(): Response<CmsUserResponse>

    @FormUrlEncoded
    @POST("index.php/addons/apptvhome/api/sendPasswordResetCode")
    suspend fun sendPasswordResetCode(@Field("account") account: String): Response<CmsUserResponse>

    @FormUrlEncoded
    @POST("index.php/addons/apptvhome/api/resetPassword")
    suspend fun resetPassword(
        @Field("account") account: String,
        @Field("email_code") emailCode: String,
        @Field("new_password") newPassword: String,
        @Field("confirm_password") confirmPassword: String
    ): Response<CmsUserResponse>

    @FormUrlEncoded
    @POST("index.php/addons/apptvhome/api/changePassword")
    suspend fun changePassword(
        @Field("verify_mode") mode: String,
        @Field("old_password") oldPassword: String = "",
        @Field("email_code") emailCode: String = "",
        @Field("new_password") newPassword: String,
        @Field("confirm_password") confirmPassword: String
    ): Response<CmsUserResponse>

    @FormUrlEncoded
    @POST("index.php/addons/apptvhome/api/redeem")
    suspend fun redeemCard(@Field("card_code") cardCode: String): Response<RedeemResponse>

    @GET("index.php/addons/apptvhome/api/redeemHistory")
    suspend fun redeemHistory(): RedeemHistoryResponse

    @GET("index.php/addons/apptvhome/api/announcements")
    suspend fun announcements(): AnnouncementResponse

    @FormUrlEncoded
    @POST("index.php/addons/apptvhome/api/acknowledgeAnnouncement")
    suspend fun acknowledgeAnnouncement(
        @Field("notice_id") noticeId: Int,
        @Field("notice_version") noticeVersion: Int
    ): Response<CmsUserResponse>

    @FormUrlEncoded
    @POST("index.php/addons/apptvhome/api/trackEvent")
    suspend fun trackEvent(
        @Field("event") event: String,
        @Field("vod_id") vodId: Int = 0,
        @Field("source") source: String = "",
        @Field("slot") slot: String = ""
    ): Response<CmsUserResponse>

    @GET("index.php/addons/apptvhome/api/appConfig")
    suspend fun appConfig(): AppConfigResponse

    @FormUrlEncoded
    @POST("index.php/addons/apptvhome/api/checkRegistration")
    suspend fun checkRegistration(@Field("device_key") deviceKey: String, @Field("registration_mode") mode: String = "email"): Response<CmsUserResponse>

    @FormUrlEncoded
    @POST("index.php/addons/apptvhome/api/registrationComplete")
    suspend fun registrationComplete(
        @Field("device_key") deviceKey: String,
        @Field("device_name") deviceName: String
    ): Response<CmsUserResponse>

    @FormUrlEncoded
    @POST("index.php/addons/apptvhome/api/bindDevice")
    suspend fun bindDevice(
        @Field("device_key") deviceKey: String,
        @Field("device_name") deviceName: String
    ): Response<CmsUserResponse>

    @GET("api.php/provide/vod/")
    suspend fun list(@Query("ac") action: String = "detail", @Query("pg") page: Int = 1, @Query("pagesize") pageSize: Int = 60): CmsResponse
    @GET("api.php/provide/vod/")
    suspend fun categories(@Query("ac") action: String = "list"): CmsResponse
    @GET("api.php/provide/vod/")
    suspend fun category(@Query("ac") action: String = "detail", @Query("t") typeId: Int, @Query("pg") page: Int = 1, @Query("pagesize") pageSize: Int = 60): CmsResponse
    @GET("index.php/addons/apptvhome/api/search")
    suspend fun search(@Query("wd") keyword: String, @Query("pg") page: Int = 1): Response<CmsResponse>
    // Emergency compatibility path: keep AppleCMS native search available if the addon endpoint is unavailable.
    @GET("api.php/provide/vod/")
    suspend fun searchLegacy(@Query("wd") keyword: String, @Query("pg") page: Int = 1): CmsResponse
    @GET("api.php/provide/vod/")
    suspend fun detail(@Query("ac") action: String = "detail", @Query("ids") ids: Int): CmsResponse
    @GET("index.php/addons/apptvhome/api/playDetail")
    suspend fun playDetail(@Query("vod_id") vodId: Int): CmsResponse
    @GET("api.php/provide/vod/")
    suspend fun detailByName(@Query("ac") action: String = "detail", @Query("wd") keyword: String): CmsResponse

    @FormUrlEncoded
    @POST("index.php/user/login")
    suspend fun login(@Field("user_name") username: String, @Field("user_pwd") password: String): Response<CmsUserResponse>

    @FormUrlEncoded
    @POST("index.php/addons/apptvhome/api/updateNickname")
    suspend fun updateNickname(@Field("nickname") nickname: String): Response<NicknameUpdateResponse>

    @FormUrlEncoded
    @POST("index.php/user/info")
    suspend fun updateInfo(
        @Field("user_nick_name") nickname: String?,
        @Field("user_pwd") oldPassword: String,
        @Field("user_pwd1") newPassword: String,
        @Field("user_pwd2") confirmPassword: String
    ): Response<CmsUserResponse>

    @FormUrlEncoded
    @POST("index.php/addons/apptvhome/api/sendRegistrationCode")
    suspend fun sendRegistrationCode(
        @Field("ac") mode: String = "email",
        @Field("to") email: String,
        @Field("username") username: String = ""
    ): Response<CmsUserResponse>

    @FormUrlEncoded
    @POST("index.php/addons/apptvhome/api/sendBindEmailCode")
    suspend fun sendBindEmailCode(@Field("ac") mode: String = "email", @Field("to") email: String): Response<CmsUserResponse>

    @FormUrlEncoded
    @POST("index.php/user/bind")
    suspend fun bindEmail(@Field("ac") mode: String = "email", @Field("to") email: String, @Field("code") code: String): Response<CmsUserResponse>

    @FormUrlEncoded
    @POST("index.php/addons/apptvhome/api/registerByEmail")
    suspend fun registerByEmail(
        @Field("user_name") username: String,
        @Field("user_pwd") password: String,
        @Field("user_pwd2") passwordConfirm: String,
        @Field("email") email: String,
        @Field("code") verificationCode: String,
        @Field("device_key") deviceKey: String
    ): Response<CmsUserResponse>
    @FormUrlEncoded
    @POST("index.php/addons/apptvhome/api/registerByUsername")
    suspend fun register(
        @Field("user_name") username: String,
        @Field("user_pwd") password: String,
        @Field("user_pwd2") passwordConfirm: String,
        @Field("device_key") deviceKey: String
    ): Response<CmsUserResponse>
}

object CmsClient {
    private const val CACHE_PREFS = "home_cache"
    private const val CACHE_KEY = "home_state"
    private const val HOME_UPDATED_KEY = "home_updated_at"
    private const val CATEGORY_UPDATED_PREFIX = "category_updated_"
    private const val HOME_REFRESH_INTERVAL_MS = 30L * 60L * 1000L
    private const val CATEGORY_REFRESH_INTERVAL_MS = 20L * 60L * 1000L
    private const val HOME_CATEGORY_REFRESH_STARTED_KEY = "home_category_refresh_started"
    private const val CATEGORY_ATTEMPT_PREFIX = "category_attempt_"
    private const val HOME_CATEGORY_REFRESH_COOLDOWN_MS = 20L * 60L * 1000L
    private const val CATEGORY_RETRY_COOLDOWN_MS = 5L * 60L * 1000L

    fun canStartHomeCategoryRefresh(now: Long = System.currentTimeMillis()): Boolean {
        val startedAt = appContext?.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
            ?.getLong(HOME_CATEGORY_REFRESH_STARTED_KEY, 0L) ?: 0L
        return startedAt <= 0L || now - startedAt >= HOME_CATEGORY_REFRESH_COOLDOWN_MS
    }

    @Synchronized
    fun tryMarkHomeCategoryRefreshStarted(now: Long = System.currentTimeMillis()): Boolean {
        val prefs = appContext?.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE) ?: return false
        val startedAt = prefs.getLong(HOME_CATEGORY_REFRESH_STARTED_KEY, 0L)
        if (startedAt > 0L && now - startedAt < HOME_CATEGORY_REFRESH_COOLDOWN_MS) return false
        prefs.edit().putLong(HOME_CATEGORY_REFRESH_STARTED_KEY, now).apply()
        return true
    }

    fun canRetryCategoryRefresh(typeId: Int, now: Long = System.currentTimeMillis()): Boolean {
        val attemptedAt = appContext?.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
            ?.getLong(CATEGORY_ATTEMPT_PREFIX + typeId, 0L) ?: 0L
        return attemptedAt <= 0L || now - attemptedAt >= CATEGORY_RETRY_COOLDOWN_MS
    }

    fun markCategoryRefreshAttempt(typeId: Int, now: Long = System.currentTimeMillis()) {
        appContext?.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
            ?.edit()?.putLong(CATEGORY_ATTEMPT_PREFIX + typeId, now)?.apply()
    }

    fun isHomeCacheFresh(now: Long = System.currentTimeMillis()): Boolean {
        val updatedAt = appContext?.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
            ?.getLong(HOME_UPDATED_KEY, 0L) ?: 0L
        return updatedAt > 0L && now - updatedAt in 0..HOME_REFRESH_INTERVAL_MS
    }

    fun homeCacheUpdatedAt(): Long =
        appContext?.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
            ?.getLong(HOME_UPDATED_KEY, 0L) ?: 0L

    fun markHomeCacheFresh(now: Long = System.currentTimeMillis()) {
        appContext?.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
            ?.edit()?.putLong(HOME_UPDATED_KEY, now)?.apply()
    }

    fun isCategoryCacheFresh(typeId: Int, now: Long = System.currentTimeMillis()): Boolean {
        val updatedAt = appContext?.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
            ?.getLong(CATEGORY_UPDATED_PREFIX + typeId, 0L) ?: 0L
        return updatedAt > 0L && now - updatedAt in 0..CATEGORY_REFRESH_INTERVAL_MS
    }

    fun categoryCacheUpdatedAt(typeId: Int): Long =
        appContext?.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
            ?.getLong(CATEGORY_UPDATED_PREFIX + typeId, 0L) ?: 0L

    fun markCategoryCacheFresh(typeId: Int, now: Long = System.currentTimeMillis()) {
        appContext?.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
            ?.edit()?.putLong(CATEGORY_UPDATED_PREFIX + typeId, now)?.apply()
    }
    @Volatile private var appContext: Context? = null
    private val gson = Gson()

    fun cachedHome(): HomeState? = runCatching {
        val raw = appContext?.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)?.getString(CACHE_KEY, null)
        if (raw.isNullOrBlank()) null else gson.fromJson(raw, HomeState::class.java).let { parsed ->
            // Older cache snapshots predate paging metadata; normalize missing Gson fields safely.
            parsed.copy(
                loading = false,
                loadingCategoryIds = emptySet(),
                categoryErrors = parsed.categoryErrors.orEmpty(),
                categoryMovies = parsed.categoryMovies.orEmpty(),
                categoryPages = parsed.categoryPages.orEmpty(),
                categoryHasMore = parsed.categoryHasMore.orEmpty(),
                homeLastSuccessAt = parsed.homeLastSuccessAt.takeIf { it > 0L } ?: homeCacheUpdatedAt(),
                categoryLastSuccessAt = parsed.categoryLastSuccessAt.orEmpty().ifEmpty {
                    parsed.categoryMovies.orEmpty().keys.mapNotNull { id ->
                        categoryCacheUpdatedAt(id).takeIf { it > 0L }?.let { id to it }
                    }.toMap()
                },
                searchLoading = false
            )
        }
    }.getOrNull()

    fun saveHomeCache(state: HomeState) {
        runCatching {
            appContext?.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)?.edit()
                ?.putString(CACHE_KEY, gson.toJson(state.copy(
                    loading = false,
                    error = null,
                    loadingCategoryIds = emptySet(),
                    categoryErrors = emptyMap(),
                    categoryLastSuccessAt = state.categoryLastSuccessAt.orEmpty()
                )))?.apply()
        }
    }

    /**
     * Remove stale catalogue snapshots without touching account/session preferences.
     * Homepage and category snapshots are retained for up to seven days.
     */
    fun cleanupExpiredCaches(context: Context, now: Long = System.currentTimeMillis()) {
        val prefs = context.applicationContext.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
        val maxAge = 7L * 24L * 60L * 60L * 1000L
        val editor = prefs.edit()
        val homeAt = prefs.getLong(HOME_UPDATED_KEY, 0L)
        if (homeAt <= 0L || now - homeAt !in 0..maxAge) {
            editor.remove(CACHE_KEY).remove(HOME_UPDATED_KEY)
        } else {
            val validCategoryIds = prefs.all.keys
                .filter { it.startsWith(CATEGORY_UPDATED_PREFIX) }
                .filter { key ->
                    val at = prefs.getLong(key, 0L)
                    at > 0L && now - at in 0..maxAge
                }
                .mapNotNull { it.removePrefix(CATEGORY_UPDATED_PREFIX).toIntOrNull() }
                .toSet()
            val expiredKeys = prefs.all.keys.filter { key ->
                key.startsWith(CATEGORY_UPDATED_PREFIX) &&
                    (key.removePrefix(CATEGORY_UPDATED_PREFIX).toIntOrNull()?.let { it !in validCategoryIds } ?: true)
            }
            expiredKeys.forEach { key -> editor.remove(key) }
            if (expiredKeys.isNotEmpty()) {
                cachedHome()?.let { state ->
                    saveHomeCache(state.copy(
                        categoryMovies = state.categoryMovies.filterKeys { it in validCategoryIds },
                        categoryPages = state.categoryPages.filterKeys { it in validCategoryIds },
                        categoryHasMore = state.categoryHasMore.filterKeys { it in validCategoryIds }
                    ))
                }
            }
        }
        editor.apply()
    }

    private const val BASE_URL = "https://ysmao.cc/"
    private const val PRIMARY_HOST = "ysmao.cc"
    private val BACKUP_HOSTS = listOf("app.3210880.xyz")
    private val ALL_CMS_HOSTS = listOf(PRIMARY_HOST) + BACKUP_HOSTS
    @Volatile private var activeHost: String = PRIMARY_HOST
    @Volatile private var apiInstance: CmsApi? = null

    private fun setActiveHost(context: Context, host: String) {
        if (host !in ALL_CMS_HOSTS) return
        activeHost = host
        context.applicationContext.getSharedPreferences("cms_network", Context.MODE_PRIVATE)
            .edit().putString("active_host", host).apply()
    }

    fun currentBaseUrl(): String = "https://$activeHost/"

    fun alternateCmsUrl(raw: String): String {
        val value = raw.trim()
        val resolved = if (value.startsWith("http://", true) || value.startsWith("https://", true) || value.startsWith("//")) {
            if (value.startsWith("//")) "https:$value" else value
        } else {
            resolveCmsUrl(value)
        }
        return runCatching {
            val parsed = resolved.toHttpUrl()
            val alternate = when (parsed.host) {
                PRIMARY_HOST -> BACKUP_HOSTS.firstOrNull()
                in BACKUP_HOSTS -> PRIMARY_HOST
                else -> null
            } ?: return resolved
            parsed.newBuilder().scheme("https").host(alternate).port(443).build().toString()
        }.getOrDefault(resolved)
    }

    fun preferCmsUrlHost(raw: String) {
        runCatching {
            val host = raw.toHttpUrl().host
            appContext?.let { setActiveHost(it, host) }
        }
    }

    fun resolveCmsUrl(raw: String): String {
        val value = raw.trim()
        if (value.isBlank()) return value
        val base = currentBaseUrl().toHttpUrl()
        return runCatching {
            when {
                value.startsWith("//") -> {
                    val parsed = ("https:" + value).toHttpUrl()
                    if (parsed.host in ALL_CMS_HOSTS) parsed.newBuilder().host(activeHost).port(443).build().toString()
                    else "https:" + value
                }
                value.startsWith("/") -> base.resolve(value)?.toString() ?: value
                value.startsWith("http://", true) || value.startsWith("https://", true) -> {
                    val parsed = value.toHttpUrl()
                    if (parsed.host in ALL_CMS_HOSTS) parsed.newBuilder().scheme("https").host(activeHost).port(443).build().toString()
                    else value
                }
                else -> base.resolve(value)?.toString() ?: value
            }
        }.getOrDefault(value)
    }
    @Volatile var playerRemarks: Map<String, String> = emptyMap()
    @Volatile private var permissionSnapshotUser: String = ""
    @Volatile private var permissionSnapshotAt: Long = 0L
    @Volatile private var permissionSnapshot: Map<String, Boolean> = emptyMap()

    fun invalidatePermissionSnapshot() {
        permissionSnapshotUser = ""
        permissionSnapshotAt = 0L
        permissionSnapshot = emptyMap()
    }

    suspend fun refreshPermissionSnapshot(): Boolean {
        val context = appContext ?: return false
        val username = context.getSharedPreferences("cms_session", Context.MODE_PRIVATE)
            .getString("username", "").orEmpty().trim()
        if (username.isBlank() || SecureSessionStore.get(context, "session_token").isNullOrBlank()) {
            invalidatePermissionSnapshot()
            return false
        }
        val response = runCatching {
            withTimeoutOrNull(12_000L) { api.checkPermissions() }
        }.getOrNull() ?: return false
        val data = response.data
        if (response.code != 1 || data == null || !data.isLogin) {
            invalidatePermissionSnapshot()
            return false
        }
        permissionSnapshot = data.permissions
        permissionSnapshotUser = username
        permissionSnapshotAt = System.currentTimeMillis()
        return true
    }

    suspend fun featurePermission(feature: String): Boolean? {
        val context = appContext ?: return null
        val username = context.getSharedPreferences("cms_session", Context.MODE_PRIVATE)
            .getString("username", "").orEmpty().trim()
        if (username.isBlank() || SecureSessionStore.get(context, "session_token").isNullOrBlank()) {
            invalidatePermissionSnapshot()
            return false
        }
        val fresh = permissionSnapshotUser == username &&
            System.currentTimeMillis() - permissionSnapshotAt in 0..(3L * 60L * 1000L)
        if (!fresh && !refreshPermissionSnapshot()) return null
        return permissionSnapshot[feature]
    }



    fun initialize(context: Context) {
        appContext = context.applicationContext
        if (apiInstance != null) return
        synchronized(this) {
            if (apiInstance != null) return
            val prefs = context.applicationContext.getSharedPreferences("cms_session", Context.MODE_PRIVATE)
            val networkPrefs = context.applicationContext.getSharedPreferences("cms_network", Context.MODE_PRIVATE)
            activeHost = networkPrefs.getString("active_host", PRIMARY_HOST)?.takeIf { it in ALL_CMS_HOSTS } ?: PRIMARY_HOST
            val cookieJar = object : CookieJar {
                private val lock = Any()
                private fun cookieKey(host: String) = "cookies_${host.lowercase()}"
                private fun readCookies(url: HttpUrl): MutableList<Cookie> {
                    val stored = SecureSessionStore.get(context, cookieKey(url.host))
                        ?: if (url.host == PRIMARY_HOST) SecureSessionStore.get(context, "cookies") else null
                    val raw = stored.orEmpty()
                    if (raw.isBlank()) return mutableListOf()
                    val builder = Headers.Builder()
                    raw.lineSequence().filter { it.isNotBlank() }.forEach { builder.add("Set-Cookie", it) }
                    return Cookie.parseAll(url, builder.build())
                        .filterNot { it.expiresAt <= System.currentTimeMillis() }.toMutableList()
                }
                override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                    if (url.host !in ALL_CMS_HOSTS || cookies.isEmpty()) return
                    synchronized(lock) {
                        val merged = readCookies(url)
                        cookies.filter { it.matches(url) }.forEach { incoming ->
                            merged.removeAll { it.name == incoming.name && it.domain == incoming.domain && it.path == incoming.path }
                            if (incoming.expiresAt > System.currentTimeMillis()) merged.add(incoming)
                        }
                        SecureSessionStore.put(context, cookieKey(url.host), merged.joinToString("\n") { it.toString() })
                    }
                }
                override fun loadForRequest(url: HttpUrl): List<Cookie> {
                    synchronized(lock) { return readCookies(url).filter { it.matches(url) } }
                }
            }
            val client = OkHttpClient.Builder().cookieJar(cookieJar)
                // Never forward X-App-Session / X-Device-Key to a cross-host redirect.
                .followRedirects(false)
                .followSslRedirects(false)
                .addInterceptor { chain ->
                    val original = chain.request()
                    val deviceKey = context.applicationContext
                        .getSharedPreferences("app_device", Context.MODE_PRIVATE)
                        .getString("device_key", null)
                    val sessionToken = SecureSessionStore.get(context, "session_token")
                    val networkPrefs = context.applicationContext.getSharedPreferences("cms_network", Context.MODE_PRIVATE)
                    val now = System.currentTimeMillis()
                    val circuitOpenUntil = networkPrefs.getLong("primary_circuit_open_until", 0L)
                    val backupMode = activeHost != PRIMARY_HOST || now < circuitOpenUntil

                    // While using the backup, probe the primary independently in the
                    // background. Two consecutive healthy appConfig responses are
                    // required before switching traffic back to the primary.
                    if (backupMode && now - networkPrefs.getLong("last_primary_probe_at", 0L) >= 60_000L) {
                        networkPrefs.edit().putLong("last_primary_probe_at", now).apply()
                        Thread({
                            val probeClient = OkHttpClient.Builder()
                                .connectTimeout(3, TimeUnit.SECONDS)
                                .readTimeout(3, TimeUnit.SECONDS)
                                .callTimeout(4, TimeUnit.SECONDS)
                                .followRedirects(false)
                                .build()
                            val probeRequest = okhttp3.Request.Builder()
                                .url("https://$PRIMARY_HOST/index.php/addons/apptvhome/api/appConfig")
                                .header("Accept", "application/json")
                                .build()
                            val healthy = runCatching {
                                probeClient.newCall(probeRequest).execute().use { response ->
                                    if (!response.isSuccessful) false else {
                                        val body = response.body?.string().orEmpty()
                                        body.contains("\"code\":1") || body.contains("\"code\": 1")
                                    }
                                }
                            }.getOrDefault(false)
                            val latest = context.applicationContext.getSharedPreferences("cms_network", Context.MODE_PRIVATE)
                            if (healthy) {
                                val successes = latest.getInt("primary_probe_success_count", 0) + 1
                                latest.edit().putInt("primary_probe_success_count", successes).apply()
                                if (successes >= 2) {
                                    latest.edit()
                                        .putInt("primary_failure_count", 0)
                                        .putLong("primary_circuit_open_until", 0L)
                                        .putInt("primary_probe_success_count", 0)
                                        .apply()
                                    setActiveHost(context, PRIMARY_HOST)
                                }
                            } else {
                                latest.edit().putInt("primary_probe_success_count", 0).apply()
                            }
                        }, "cms-primary-health-probe").start()
                    }

                    val oneShotMailPost = original.method.equals("POST", ignoreCase = true) &&
                        original.url.encodedPath.substringAfterLast('/').lowercase() in setOf(
                            "sendpasswordcode",
                            "sendpasswordresetcode",
                            "sendbindemailcode",
                            "sendregistrationcode"
                        )
                    // Never replay non-idempotent mail-code POSTs on another host.
                    val preferred = if (oneShotMailPost) {
                        listOf(if (backupMode) BACKUP_HOSTS.first() else activeHost)
                    } else if (backupMode) {
                        listOf(BACKUP_HOSTS.first())
                    } else {
                        listOf(PRIMARY_HOST) + BACKUP_HOSTS
                    }
                    var lastError: java.io.IOException? = null
                    var finalResponse: okhttp3.Response? = null
                    for (host in preferred.distinct()) {
                        val targetUrl = original.url.newBuilder().scheme("https").host(host).port(443).build()
                        val requestBuilder = original.newBuilder()
                            .url(targetUrl)
                            .header("User-Agent", "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36")
                            .header("Referer", "https://$host/")
                            .header("Accept", "application/json, text/plain, */*")
                        if (!deviceKey.isNullOrBlank()) requestBuilder.header("X-Device-Key", deviceKey)
                        if (!sessionToken.isNullOrBlank()) requestBuilder.header("X-App-Session", sessionToken)
                        try {
                            val response = chain.proceed(requestBuilder.build())
                            if (host == PRIMARY_HOST && response.code in 500..599) {
                                val failures = networkPrefs.getInt("primary_failure_count", 0) + 1
                                val editor = networkPrefs.edit().putInt("primary_failure_count", failures)
                                    .putInt("primary_probe_success_count", 0)
                                if (failures >= 2) editor.putLong("primary_circuit_open_until", now + 180_000L)
                                editor.apply()
                            }
                            if (response.code in 500..599 && host != preferred.distinct().last()) {
                                response.close()
                                continue
                            }
                            if (host == PRIMARY_HOST) {
                                if (response.code in 200..499) {
                                    networkPrefs.edit().putInt("primary_failure_count", 0).apply()
                                }
                                if (response.isSuccessful) setActiveHost(context, PRIMARY_HOST)
                            } else if (host in BACKUP_HOSTS &&
                                networkPrefs.getInt("primary_failure_count", 0) >= 2) {
                                setActiveHost(context, host)
                            }
                            val payload = runCatching { response.peekBody(2048).string() }.getOrDefault("")
                            if (payload.contains("\"code\":1409") || payload.contains("\"code\": 1409")) {
                                SecureSessionStore.remove(context, "session_token", "cookies", "cookies_ysmao.cc", "cookies_app.3210880.xyz")
                                prefs.edit().remove("username").remove("nickname").apply()
                            }
                            finalResponse = response
                            break
                        } catch (error: java.io.IOException) {
                            if (host == PRIMARY_HOST) {
                                val failures = networkPrefs.getInt("primary_failure_count", 0) + 1
                                val editor = networkPrefs.edit().putInt("primary_failure_count", failures)
                                    .putInt("primary_probe_success_count", 0)
                                if (failures >= 2) editor.putLong("primary_circuit_open_until", now + 180_000L)
                                editor.apply()
                            }
                            lastError = error
                        }
                    }
                    finalResponse ?: throw (lastError ?: java.io.IOException("主域名和备用域名均无法连接"))
                }
                .connectTimeout(8, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS)
                .writeTimeout(12, TimeUnit.SECONDS).callTimeout(20, TimeUnit.SECONDS)
                .retryOnConnectionFailure(false)
                .build()
            apiInstance = Retrofit.Builder().baseUrl(BASE_URL).client(client)
                .addConverterFactory(GsonConverterFactory.create()).build().create(CmsApi::class.java)
        }
    }
    val api: CmsApi get() = checkNotNull(apiInstance) { "CMS client not initialized" }
    fun clearSession(context: Context) {
        SecureSessionStore.clear(context)
    }
}
