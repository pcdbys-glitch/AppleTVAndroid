package cc.ysmao.appletv

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Single authenticated analytics entry point shared by every ad placement. */
internal fun trackAdEvent(
    scope: CoroutineScope,
    context: Context,
    event: String,
    slot: String
) {
    if (slot.isBlank()) return
    val username = context.getSharedPreferences("cms_session", Context.MODE_PRIVATE)
        .getString("username", "").orEmpty()
    if (username.isBlank()) return
    scope.launch {
        runCatching { CmsClient.api.trackEvent(event, slot = slot) }
    }
}
