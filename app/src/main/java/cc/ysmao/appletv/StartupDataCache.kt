package cc.ysmao.appletv

import android.content.Context
import com.google.gson.Gson
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Shared startup data cache. Page composables read this cache instead of
 * independently requesting the same global data every time they are opened.
 */
object StartupDataCache {
    private const val PREFS = "startup_data_cache"
    private const val CONFIG_KEY = "app_config"
    private const val CONFIG_TIME = "app_config_at"
    private const val NOTICE_KEY = "announcements"
    private const val NOTICE_TIME = "announcements_at"
    private const val MEMBER_KEY = "member_info"
    private const val MEMBER_USER = "member_user"
    private const val MEMBER_TIME = "member_info_at"
    private const val SESSION_EXPIRED = "member_session_expired"

    private const val CONFIG_TTL = 6L * 60L * 60L * 1000L
    private const val NOTICE_TTL = 10L * 60L * 1000L
    private const val MEMBER_TTL = 2L * 60L * 1000L

    private val gson = Gson()
    private val configMutex = Mutex()
    private val noticeMutex = Mutex()
    private val memberMutex = Mutex()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun fresh(prefs: android.content.SharedPreferences, key: String, ttl: Long): Boolean {
        val at = prefs.getLong(key, 0L)
        val age = System.currentTimeMillis() - at
        return at > 0L && age in 0..ttl
    }

    fun cachedAppConfig(context: Context): AppConfigData? = runCatching {
        prefs(context).getString(CONFIG_KEY, null)?.let { gson.fromJson(it, AppConfigData::class.java) }
    }.getOrNull()

    fun isAppConfigFresh(context: Context): Boolean =
        fresh(prefs(context), CONFIG_TIME, CONFIG_TTL)

    suspend fun loadAppConfig(context: Context, force: Boolean = false): AppConfigData? =
        configMutex.withLock {
            val cached = cachedAppConfig(context)
            if (!force && cached != null && isAppConfigFresh(context)) return@withLock cached
            runCatching {
                withTimeoutOrNull(8_000L) { CmsClient.api.appConfig() }
            }.getOrNull()?.takeIf { it.code == 1 }?.data?.also { data ->
                prefs(context).edit()
                    .putString(CONFIG_KEY, gson.toJson(data))
                    .putLong(CONFIG_TIME, System.currentTimeMillis())
                    .apply()
            } ?: cached
        }

    fun cachedAnnouncements(context: Context): List<CmsAnnouncement> = runCatching {
        val raw = prefs(context).getString(NOTICE_KEY, null)
        if (raw.isNullOrBlank()) emptyList()
        else gson.fromJson(raw, Array<CmsAnnouncement>::class.java).toList()
    }.getOrDefault(emptyList())

    fun isAnnouncementsFresh(context: Context): Boolean =
        fresh(prefs(context), NOTICE_TIME, NOTICE_TTL)

    suspend fun loadAnnouncements(context: Context, force: Boolean = false): List<CmsAnnouncement> =
        noticeMutex.withLock {
            val cached = cachedAnnouncements(context)
            if (!force && isAnnouncementsFresh(context)) return@withLock cached
            val response = runCatching {
                withTimeoutOrNull(8_000L) { CmsClient.api.announcements() }
            }.getOrNull()
            if (response?.code == 1) {
                prefs(context).edit()
                    .putString(NOTICE_KEY, gson.toJson(response.data))
                    .putLong(NOTICE_TIME, System.currentTimeMillis())
                    .apply()
                response.data
            } else cached
        }

    fun cachedMemberInfo(context: Context, username: String): MemberInfoData? {
        if (username.isBlank()) return null
        val p = prefs(context)
        if (p.getString(MEMBER_USER, "") != username) return null
        return runCatching {
            p.getString(MEMBER_KEY, null)?.let { gson.fromJson(it, MemberInfoData::class.java) }
        }.getOrNull()
    }

    fun isMemberInfoFresh(context: Context, username: String): Boolean {
        if (username.isBlank()) return false
        val p = prefs(context)
        return p.getString(MEMBER_USER, "") == username && fresh(p, MEMBER_TIME, MEMBER_TTL)
    }

    suspend fun loadMemberInfo(context: Context, username: String, force: Boolean = false): MemberInfoData? =
        memberMutex.withLock {
            if (username.isBlank()) return@withLock null
            val cached = cachedMemberInfo(context, username)
            if (!force && cached != null && isMemberInfoFresh(context, username)) return@withLock cached
            val response = runCatching {
                withTimeoutOrNull(8_000L) { CmsClient.api.memberInfo() }
            }.getOrNull()
            if (response?.code == 1409) {
                clearMemberInfo(context)
                prefs(context).edit().putBoolean(SESSION_EXPIRED, true).apply()
                return@withLock null
            }
            if (response?.code == 1 && response.data?.isLogin == true) {
                prefs(context).edit()
                    .putBoolean(SESSION_EXPIRED, false)
                    .putString(MEMBER_USER, username)
                    .putString(MEMBER_KEY, gson.toJson(response.data))
                    .putLong(MEMBER_TIME, System.currentTimeMillis())
                    .apply()
                return@withLock response.data
            }
            cached
        }

    fun isSessionExpired(context: Context): Boolean =
        prefs(context).getBoolean(SESSION_EXPIRED, false)

    fun cacheMemberInfo(context: Context, username: String, data: MemberInfoData) {
        if (username.isBlank() || !data.isLogin) return
        prefs(context).edit()
            .putBoolean(SESSION_EXPIRED, false)
            .putString(MEMBER_USER, username)
            .putString(MEMBER_KEY, gson.toJson(data))
            .putLong(MEMBER_TIME, System.currentTimeMillis())
            .apply()
    }


    suspend fun preload(context: Context) = coroutineScope {
        val sessionPrefs = context.applicationContext.getSharedPreferences("cms_session", Context.MODE_PRIVATE)
        val username = sessionPrefs.getString("username", "").orEmpty()
        val hasSession = !username.isBlank() && !SecureSessionStore.get(context, "session_token").isNullOrBlank()
        val configTask = async { loadAppConfig(context, force = true) }
        val noticeTask = async { loadAnnouncements(context) }
        val memberTask = if (hasSession) async { loadMemberInfo(context, username) } else null
        configTask.await()
        noticeTask.await()
        memberTask?.await()
    }

    fun clearMemberInfo(context: Context) {
        prefs(context).edit()
            .putBoolean(SESSION_EXPIRED, false)
            .remove(MEMBER_KEY).remove(MEMBER_USER).remove(MEMBER_TIME)
            .apply()
    }
}
