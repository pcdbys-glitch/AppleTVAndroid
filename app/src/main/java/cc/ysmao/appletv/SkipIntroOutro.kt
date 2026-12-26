package cc.ysmao.appletv

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.net.URLEncoder
import java.util.Locale

private fun formatSkipTime(value: Long): String {
    val totalSeconds = value.coerceAtLeast(0L) / 1_000L
    return "%02d:%02d".format(totalSeconds / 60L, totalSeconds % 60L)
}

internal data class SkipIntroOutroConfig(
    val introEndMs: Long = 0L,
    val outroStartMs: Long = 0L
)

internal object SkipIntroOutroStore {
    private const val PREFS = "skip_intro_outro"
    private const val GLOBAL_AUTO_SKIP = "global_auto_skip_enabled"

    fun key(movieId: Int, movieName: String): String {
        val movie = if (movieId > 0) "id_$movieId" else {
            val normalized = movieName.trim().lowercase(Locale.ROOT)
            "title_" + URLEncoder.encode(normalized, "UTF-8").take(120)
        }
        return "movie_$movie"
    }

    fun load(context: Context, key: String): SkipIntroOutroConfig {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return SkipIntroOutroConfig(
            introEndMs = prefs.getLong("$key.intro_end", 0L).coerceAtLeast(0L),
            outroStartMs = prefs.getLong("$key.outro_start", 0L).coerceAtLeast(0L)
        )
    }

    fun save(context: Context, key: String, config: SkipIntroOutroConfig) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong("$key.intro_end", config.introEndMs.coerceAtLeast(0L))
            .putLong("$key.outro_start", config.outroStartMs.coerceAtLeast(0L))
            .apply()
    }

    fun clear(context: Context, key: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong("$key.intro_end", 0L)
            .putLong("$key.outro_start", 0L)
            .apply()
    }

    fun isAutoSkipEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(GLOBAL_AUTO_SKIP, true)

    fun setAutoSkipEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(GLOBAL_AUTO_SKIP, enabled)
            .apply()
    }
}

@Composable
internal fun SkipIntroOutroPanel(
    config: SkipIntroOutroConfig,
    autoSkipEnabled: Boolean,
    currentPositionMs: Long,
    durationMs: Long,
    onSave: (SkipIntroOutroConfig) -> Unit,
    onAutoSkipChange: (Boolean) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember(config) { mutableStateOf(config) }
    var validationMessage by remember { mutableStateOf("") }
    val primary = Color(0xFFF5F7FA)
    val secondary = Color(0xFFB8C3D0)
    val accent = Color(0xFF2878D0)

    Column(
        Modifier.widthIn(max = 286.dp).heightIn(max = 390.dp)
            .verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("片头片尾", color = primary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("设置后对当前影片的所有集数生效", color = secondary, fontSize = 10.sp)
            }
            TextButton(onClick = onDismiss, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                Text("返回", color = accent, fontSize = 12.sp)
            }
        }

        SkipTimeSection(
            title = "片头结束时间",
            valueMs = draft.introEndMs,
            onSet = {
                draft = draft.copy(introEndMs = currentPositionMs.coerceAtLeast(0L))
                validationMessage = ""
            }
        )
        HorizontalDivider(color = Color(0xFF354150), thickness = 0.7.dp)
        SkipTimeSection(
            title = "片尾开始时间",
            valueMs = draft.outroStartMs,
            onSet = {
                draft = draft.copy(outroStartMs = currentPositionMs.coerceAtLeast(0L))
                validationMessage = ""
            }
        )
        HorizontalDivider(color = Color(0xFF354150), thickness = 0.7.dp)

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("自动跳过", color = primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text("总开关，关闭后所有影片均不自动跳过", color = secondary, fontSize = 10.sp)
            }
            Switch(
                checked = autoSkipEnabled,
                onCheckedChange = onAutoSkipChange,
                modifier = Modifier.height(32.dp),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White, checkedTrackColor = accent,
                    uncheckedThumbColor = Color(0xFFD5DCE5), uncheckedTrackColor = Color(0xFF566272)
                )
            )
        }

        if (validationMessage.isNotBlank()) {
            Text(validationMessage, color = Color(0xFFFF8585), fontSize = 11.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(
                onClick = { onClear(); draft = SkipIntroOutroConfig(); validationMessage = "" },
                contentPadding = PaddingValues(horizontal = 5.dp, vertical = 4.dp)
            ) { Text("清除", color = secondary, fontSize = 11.sp) }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onDismiss, contentPadding = PaddingValues(horizontal = 7.dp, vertical = 4.dp)) {
                Text("取消", color = secondary, fontSize = 11.sp)
            }
            Button(
                onClick = {
                    val introValid = draft.introEndMs == 0L ||
                        (durationMs <= 0L || draft.introEndMs < durationMs)
                    val outroValid = draft.outroStartMs == 0L ||
                        (durationMs <= 0L || draft.outroStartMs < durationMs)
                    if (!introValid || !outroValid) {
                        validationMessage = "设置时间不能超过视频总时长"
                    } else if (draft.introEndMs > 0L && draft.outroStartMs > 0L &&
                        draft.introEndMs >= draft.outroStartMs) {
                        validationMessage = "片头结束时间必须早于片尾开始时间"
                    } else {
                        onSave(draft)
                        onDismiss()
                    }
                },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accent)
            ) { Text("保存", fontSize = 11.sp) }
        }
    }
}

@Composable
private fun SkipTimeSection(
    title: String,
    valueMs: Long,
    onSet: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, color = Color(0xFFF5F7FA), fontWeight = FontWeight.Bold, fontSize = 12.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (valueMs > 0L) formatSkipTime(valueMs) else "未设置",
                color = Color(0xFFF5F7FA), fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp, modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = onSet,
                contentPadding = PaddingValues(vertical = 5.dp, horizontal = 10.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFE6EBF2)),
                border = androidx.compose.foundation.BorderStroke(0.7.dp, Color(0xFF566272))
            ) { Text("设为当前进度", fontSize = 10.sp) }
        }
    }
}
