package cc.ysmao.appletv

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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

private fun formatSkipTime(value: Long): String {
    val totalSeconds = (value.coerceAtLeast(0L) / 1_000L)
    return "%02d:%02d".format(totalSeconds / 60L, totalSeconds % 60L)
}

internal data class SkipIntroOutroConfig(
    val introStartMs: Long = 0L,
    val introEndMs: Long = -1L,
    val outroStartMs: Long = -1L,
    val outroEndMs: Long = -1L,
    val autoSkipIntro: Boolean = true,
    val autoSkipOutro: Boolean = true
)

internal object SkipIntroOutroStore {
    private const val PREFS = "skip_intro_outro"

    fun key(movieId: Int, episodeNumber: Int, episodeName: String, movieName: String): String {
        val episode = when {
            episodeNumber > 0 -> "ep_$episodeNumber"
            episodeName.isNotBlank() -> "name_" + URLEncoder.encode(
                episodeName.trim().lowercase(java.util.Locale.ROOT), "UTF-8"
            ).take(120)
            else -> "unknown"
        }
        val movie = movieId.takeIf { it > 0 }?.toString() ?: "title_" + URLEncoder.encode(
            movieName.trim().lowercase(java.util.Locale.ROOT), "UTF-8"
        ).take(100)
        return "movie_${movie}_$episode"
    }

    fun load(context: Context, key: String): SkipIntroOutroConfig {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return SkipIntroOutroConfig(
            introStartMs = prefs.getLong("$key.intro_start", 0L),
            introEndMs = prefs.getLong("$key.intro_end", -1L),
            outroStartMs = prefs.getLong("$key.outro_start", -1L),
            outroEndMs = prefs.getLong("$key.outro_end", -1L),
            autoSkipIntro = prefs.getBoolean("$key.auto_intro", true),
            autoSkipOutro = prefs.getBoolean("$key.auto_outro", true)
        )
    }

    fun save(context: Context, key: String, config: SkipIntroOutroConfig) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong("$key.intro_start", config.introStartMs)
            .putLong("$key.intro_end", config.introEndMs)
            .putLong("$key.outro_start", config.outroStartMs)
            .putLong("$key.outro_end", config.outroEndMs)
            .putBoolean("$key.auto_intro", config.autoSkipIntro)
            .putBoolean("$key.auto_outro", config.autoSkipOutro)
            .apply()
    }

    fun clear(context: Context, key: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove("$key.intro_start").remove("$key.intro_end")
            .remove("$key.outro_start").remove("$key.outro_end")
            .remove("$key.auto_intro").remove("$key.auto_outro")
            .apply()
    }
}

@Composable
internal fun SkipIntroOutroPanel(
    config: SkipIntroOutroConfig,
    currentPositionMs: Long,
    durationMs: Long,
    onSave: (SkipIntroOutroConfig) -> Unit,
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
                Text("在播放进度处标记时间点", color = secondary, fontSize = 10.sp)
            }
            TextButton(onClick = onDismiss, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                Text("返回", color = accent, fontSize = 12.sp)
            }
        }

        SkipTimeSection(
            title = "片头",
            startLabel = "开始",
            endLabel = "结束",
            startMs = draft.introStartMs,
            endMs = draft.introEndMs,
            onStart = { draft = draft.copy(introStartMs = currentPositionMs); validationMessage = "" },
            onEnd = { draft = draft.copy(introEndMs = currentPositionMs); validationMessage = "" }
        )
        HorizontalDivider(color = Color(0xFF354150), thickness = 0.7.dp)
        SkipTimeSection(
            title = "片尾",
            startLabel = "开始",
            endLabel = "结束",
            startMs = draft.outroStartMs,
            endMs = draft.outroEndMs,
            onStart = { draft = draft.copy(outroStartMs = currentPositionMs); validationMessage = "" },
            onEnd = { draft = draft.copy(outroEndMs = currentPositionMs); validationMessage = "" }
        )
        HorizontalDivider(color = Color(0xFF354150), thickness = 0.7.dp)

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("自动跳过片头", color = primary, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Switch(
                checked = draft.autoSkipIntro,
                onCheckedChange = { draft = draft.copy(autoSkipIntro = it) },
                modifier = Modifier.height(32.dp),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White, checkedTrackColor = accent,
                    uncheckedThumbColor = Color(0xFFD5DCE5), uncheckedTrackColor = Color(0xFF566272)
                )
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("自动跳过片尾", color = primary, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Switch(
                checked = draft.autoSkipOutro,
                onCheckedChange = { draft = draft.copy(autoSkipOutro = it) },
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
                onClick = { onClear(); onDismiss() },
                contentPadding = PaddingValues(horizontal = 5.dp, vertical = 4.dp)
            ) { Text("清除本集", color = secondary, fontSize = 11.sp) }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onDismiss, contentPadding = PaddingValues(horizontal = 7.dp, vertical = 4.dp)) {
                Text("取消", color = secondary, fontSize = 11.sp)
            }
            Button(
                onClick = {
                    val introSet = draft.introEndMs >= 0L
                    val outroSet = draft.outroStartMs >= 0L
                    if (introSet && draft.introEndMs <= draft.introStartMs) {
                        validationMessage = "片头结束时间必须晚于开始时间"
                    } else if (outroSet && (draft.outroEndMs < 0L || draft.outroEndMs <= draft.outroStartMs)) {
                        validationMessage = "片尾结束时间必须晚于开始时间"
                    } else if (introSet && outroSet && draft.introEndMs > draft.outroStartMs &&
                        draft.outroEndMs > draft.introStartMs) {
                        validationMessage = "片头和片尾时间不能重叠"
                    } else if ((draft.introEndMs > durationMs && durationMs > 0L) ||
                        (draft.outroEndMs > durationMs && durationMs > 0L)) {
                        validationMessage = "设置时间不能超过视频总时长"
                    } else {
                        val normalized = if (draft.outroStartMs >= 0L && draft.outroEndMs < 0L &&
                            durationMs > 1_000L) draft.copy(outroEndMs = durationMs) else draft
                        onSave(normalized)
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
    startLabel: String,
    endLabel: String,
    startMs: Long,
    endMs: Long,
    onStart: () -> Unit,
    onEnd: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, color = Color(0xFFF5F7FA), fontWeight = FontWeight.Bold, fontSize = 12.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(startLabel, color = Color(0xFFB8C3D0), fontSize = 10.sp)
                Text(if (startMs >= 0L) formatSkipTime(startMs) else "未设置",
                    color = Color(0xFFF5F7FA), fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(endLabel, color = Color(0xFFB8C3D0), fontSize = 10.sp)
                Text(if (endMs >= 0L) formatSkipTime(endMs) else "未设置",
                    color = Color(0xFFF5F7FA), fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
                onClick = onStart, modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 5.dp, horizontal = 6.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFE6EBF2)),
                border = androidx.compose.foundation.BorderStroke(0.7.dp, Color(0xFF566272))
            ) { Text("设为开始", fontSize = 10.sp) }
            Button(
                onClick = onEnd, modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 5.dp, horizontal = 6.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2878D0))
            ) { Text("设为结束", fontSize = 10.sp) }
        }
    }
}
