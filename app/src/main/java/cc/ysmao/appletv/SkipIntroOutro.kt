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
import androidx.compose.ui.window.Dialog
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

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth().widthIn(max = 340.dp),
            shape = RoundedCornerShape(18.dp),
            color = Color.White,
            shadowElevation = 18.dp
        ) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("片头片尾", color = Color(0xFF202833),
                        fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("在播放到对应位置时，直接将当前位置设为时间点",
                        color = Color(0xFF7C8795), fontSize = 11.sp)
                }

                SkipTimeSection(
                    title = "片头",
                    startLabel = "片头开始",
                    endLabel = "片头结束",
                    startMs = draft.introStartMs,
                    endMs = draft.introEndMs,
                    onStart = { draft = draft.copy(introStartMs = currentPositionMs); validationMessage = "" },
                    onEnd = { draft = draft.copy(introEndMs = currentPositionMs); validationMessage = "" }
                )
                SkipTimeSection(
                    title = "片尾",
                    startLabel = "片尾开始",
                    endLabel = "片尾结束",
                    startMs = draft.outroStartMs,
                    endMs = draft.outroEndMs,
                    onStart = { draft = draft.copy(outroStartMs = currentPositionMs); validationMessage = "" },
                    onEnd = {
                        draft = draft.copy(outroEndMs = currentPositionMs)
                        validationMessage = ""
                    }
                )

                HorizontalDivider(color = Color(0xFFEEF0F3), thickness = 0.7.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("自动跳过片头", color = Color(0xFF27313D),
                            fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text("播放进入片头区间时自动跳过", color = Color(0xFF8993A0), fontSize = 10.sp)
                    }
                    Switch(checked = draft.autoSkipIntro,
                        onCheckedChange = { draft = draft.copy(autoSkipIntro = it) })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("自动跳过片尾", color = Color(0xFF27313D),
                            fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("跳到片尾结束，交由现有自动连播逻辑处理", color = Color(0xFF8993A0), fontSize = 10.sp)
                    }
                    Switch(checked = draft.autoSkipOutro,
                        onCheckedChange = { draft = draft.copy(autoSkipOutro = it) })
                }

                if (validationMessage.isNotBlank()) {
                    Text(validationMessage, color = Color(0xFFD04444), fontSize = 12.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = {
                        onClear()
                        onDismiss()
                    }) { Text("清除本集", color = Color(0xFF7B8795)) }
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(onClick = onDismiss, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) { Text("取消", fontSize = 12.sp) }
                    Button(
                        onClick = {
                            val introSet = draft.introEndMs >= 0L
                            val outroSet = draft.outroStartMs >= 0L
                            if (introSet && draft.introEndMs <= draft.introStartMs) {
                                validationMessage = "片头结束时间必须晚于开始时间"
                            } else if (outroSet && (draft.outroEndMs < 0L ||
                                    draft.outroEndMs <= draft.outroStartMs)) {
                                validationMessage = "片尾结束时间必须晚于开始时间"
                            } else if (introSet && outroSet &&
                                draft.introEndMs > draft.outroStartMs &&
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
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                    ) { Text("保存", fontSize = 12.sp) }
                }
            }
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
        Text(title, color = Color(0xFF27313D), fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(startLabel, color = Color(0xFF8993A0), fontSize = 11.sp)
                Text(if (startMs >= 0L) formatSkipTime(startMs) else "未设置",
                    color = Color(0xFF263241), fontWeight = FontWeight.SemiBold)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(endLabel, color = Color(0xFF8993A0), fontSize = 11.sp)
                Text(if (endMs >= 0L) formatSkipTime(endMs) else "未设置",
                    color = Color(0xFF263241), fontWeight = FontWeight.SemiBold)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = onStart, modifier = Modifier.weight(1f), contentPadding = PaddingValues(vertical = 6.dp, horizontal = 8.dp)) {
                Text("设为开始", fontSize = 12.sp)
            }
            Button(onClick = onEnd, modifier = Modifier.weight(1f), contentPadding = PaddingValues(vertical = 6.dp, horizontal = 8.dp)) {
                Text("设为结束", fontSize = 12.sp)
            }
        }
    }
}
