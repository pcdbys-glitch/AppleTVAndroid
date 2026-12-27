package cc.ysmao.appletv

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.*
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal data class AdPopupController(
    val visible: Boolean,
    val preferences: SharedPreferences,
    val dismiss: () -> Unit
)

/** Owns popup eligibility, page targeting, membership exemption and frequency limits. */
@Composable
internal fun rememberAdPopupController(
    config: HomePluginConfig?,
    route: String,
    categoryId: Int?,
    movieId: Any?,
    context: Context,
    splashVisible: Boolean,
    updateDialogVisible: Boolean,
    forceUpdateRequired: Boolean
): AdPopupController {
    val preferences = remember(context) {
        context.getSharedPreferences("popup_ad_state", Context.MODE_PRIVATE)
    }
    var visible by remember { mutableStateOf(false) }
    var shownThisSession by remember { mutableStateOf(false) }
    LaunchedEffect(
        route, categoryId, movieId,
        config?.popupAdEnabled, config?.popupAdExpiresAt, config?.popupAdImage,
        config?.popupAdPages, config?.popupAdDelay, config?.popupAdDailyLimit,
        config?.popupAdCooldownHours, config?.adVipFree, config?.adSvipFree,
        splashVisible, updateDialogVisible, forceUpdateRequired
    ) {
        if (visible || shownThisSession) return@LaunchedEffect
        val cfg = config ?: return@LaunchedEffect
        val nowSeconds = System.currentTimeMillis() / 1000L
        if (cfg.popupAdEnabled != 1 || (cfg.popupAdExpiresAt > 0L && nowSeconds >= cfg.popupAdExpiresAt) ||
            route.isBlank() || cfg.popupAdImage.isBlank() || splashVisible ||
            updateDialogVisible || forceUpdateRequired
        ) return@LaunchedEffect

        val pages = cfg.popupAdPages.split(',').map { it.trim().lowercase() }
        if ("both" !in pages && route !in pages) return@LaunchedEffect

        val username = context.getSharedPreferences("cms_session", Context.MODE_PRIVATE)
            .getString("username", "").orEmpty()
        if (cfg.hasAdExemptions() &&
            cfg.isAdExempt(StartupDataCache.loadMemberInfo(context, username))) return@LaunchedEffect

        val dayKey = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        val shownToday = if (preferences.getString("count_day", "") == dayKey)
            preferences.getInt("count", 0) else 0
        val dailyLimit = cfg.popupAdDailyLimit.coerceIn(0, 100)
        if (dailyLimit > 0 && shownToday >= dailyLimit) return@LaunchedEffect

        val lastShown = preferences.getLong("last_shown_at", 0L)
        val cooldownMs = cfg.popupAdCooldownHours.coerceIn(0, 168) * 60L * 60L * 1000L
        if (cooldownMs > 0L && lastShown > 0L && System.currentTimeMillis() - lastShown < cooldownMs)
            return@LaunchedEffect

        delay(cfg.popupAdDelay.coerceIn(0, 60) * 1000L)
        val currentConfig = config
        val currentPages = currentConfig?.popupAdPages.orEmpty().split(',').map { it.trim().lowercase() }
        val pageStillEligible = "both" in currentPages || route in currentPages
        val currentUsername = context.getSharedPreferences("cms_session", Context.MODE_PRIVATE)
            .getString("username", "").orEmpty()
        val memberStillEligible = currentConfig == null || !currentConfig.hasAdExemptions() ||
            !currentConfig.isAdExempt(StartupDataCache.loadMemberInfo(context, currentUsername))
        val stillEligible = currentConfig?.popupAdEnabled == 1 &&
            (currentConfig.popupAdExpiresAt <= 0L || System.currentTimeMillis() / 1000L < currentConfig.popupAdExpiresAt) &&
            currentConfig.popupAdImage.isNotBlank() && pageStillEligible && memberStillEligible &&
            route.isNotBlank() && movieId == null && !splashVisible &&
            !updateDialogVisible && !forceUpdateRequired
        if (stillEligible) {
            // Reserve the frequency slot as soon as the popup is presented, not only
            // after the image finishes loading. This prevents returning home from
            // reopening the same popup when it was dismissed during image loading.
            val displayDay = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
            val displayCount = if (preferences.getString("count_day", "") == displayDay)
                preferences.getInt("count", 0) else 0
            preferences.edit()
                .putString("count_day", displayDay)
                .putInt("count", displayCount + 1)
                .putLong("last_shown_at", System.currentTimeMillis())
                .apply()
            shownThisSession = true
            visible = true
        }
    }
    return AdPopupController(visible, preferences) { visible = false }
}
