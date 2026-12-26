package cc.ysmao.appletv

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

@Composable
internal fun PlayerSettingsPopup(
    playerPanel: String,
    onPlayerPanelChange: (String) -> Unit,
    playerPrefs: SharedPreferences,
    autoNextEnabled: Boolean,
    onAutoNextEnabledChange: (Boolean) -> Unit,
    onAutoNextCancelled: () -> Unit,
    onAutoNextCountdownReset: () -> Unit,
    castAutoNextEnabled: Boolean,
    onCastAutoNextEnabledChange: (Boolean) -> Unit,
    showNetworkMonitor: Boolean,
    onShowNetworkMonitorChange: (Boolean) -> Unit,
    skipConfig: SkipIntroOutroConfig,
    skipConfigKey: String,
    onSkipConfigChange: (SkipIntroOutroConfig) -> Unit,
    autoSkipEnabled: Boolean,
    onAutoSkipEnabledChange: (Boolean) -> Unit,
    context: Context,
    position: Long,
    duration: Long,
    onSkipSettingsDismiss: () -> Unit
) {
                            if (playerPanel == "more" || playerPanel == "skip") {
                                Popup(
                                    onDismissRequest = { onPlayerPanelChange(""); onSkipSettingsDismiss() },
                                    popupPositionProvider = object : androidx.compose.ui.window.PopupPositionProvider {
                                            override fun calculatePosition(
                                                anchorBounds: androidx.compose.ui.unit.IntRect,
                                                windowSize: androidx.compose.ui.unit.IntSize,
                                                layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                                                popupContentSize: androidx.compose.ui.unit.IntSize
                                            ): androidx.compose.ui.unit.IntOffset {
                                                val x = (anchorBounds.right - popupContentSize.width)
                                                    .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                                                val below = anchorBounds.bottom
                                                val above = anchorBounds.top - popupContentSize.height
                                                val y = if (below + popupContentSize.height <= windowSize.height) below
                                                    else above.coerceAtLeast(0)
                                                return androidx.compose.ui.unit.IntOffset(x, y)
                                            }
                                        },
                                    properties = androidx.compose.ui.window.PopupProperties(
                                        focusable = true,
                                        dismissOnBackPress = true,
                                        dismissOnClickOutside = true
                                    )
                                ) {
                                    Surface(
                                        modifier = Modifier.widthIn(max = 286.dp).heightIn(max = 390.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color(0xFF18212C)
                                    ) {
                                        Column(
                                            modifier = Modifier.verticalScroll(rememberScrollState())
                                        ) {
                                            if (playerPanel == "more") {
                                        DropdownMenuItem(
                                            text = {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(
                                                        modifier = Modifier.weight(1f),
                                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                                    ) {
                                                        Text(
                                                            "手机自动连播",
                                                            color = Color(0xFFF5F7FA),
                                                            fontWeight = FontWeight.SemiBold,
                                                            style = MaterialTheme.typography.bodyMedium
                                                        )
                                                        Text(
                                                            if (autoNextEnabled) "当前集播放结束后，自动接着播放下一集" else "当前集播放结束后，停止播放",
                                                            color = Color(0xFFB8C3D0),
                                                            style = MaterialTheme.typography.labelSmall
                                                        )
                                                    }
                                                    Switch(
                                                        checked = autoNextEnabled,
                                                        onCheckedChange = null,
                                                        enabled = false,
                                                        modifier = Modifier.padding(start = 10.dp),
                                                        colors = SwitchDefaults.colors(
                                                            checkedThumbColor = Color.White,
                                                            checkedTrackColor = ModernAccent,
                                                            uncheckedThumbColor = Color(0xFFD5DCE5),
                                                            uncheckedTrackColor = Color(0xFF566272),
                                                            disabledCheckedThumbColor = Color.White,
                                                            disabledCheckedTrackColor = ModernAccent,
                                                            disabledUncheckedThumbColor = Color(0xFFD5DCE5),
                                                            disabledUncheckedTrackColor = Color(0xFF566272)
                                                        )
                                                    )
                                                }
                                            },
                                            onClick = {
                                                val enabled = !autoNextEnabled
                                                onAutoNextEnabledChange(enabled)
                                                playerPrefs.edit().putBoolean("auto_next", enabled).apply()
                                                if (!enabled) {
                                                    onAutoNextCancelled()
                                                    onAutoNextCountdownReset()
                                                }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(
                                                        modifier = Modifier.weight(1f),
                                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                                    ) {
                                                        Text(
                                                            "投屏自动连播",
                                                            color = Color(0xFFF5F7FA),
                                                            fontWeight = FontWeight.SemiBold,
                                                            style = MaterialTheme.typography.bodyMedium
                                                        )
                                                        Text(
                                                            if (castAutoNextEnabled) "当前集播放结束后，投屏自动切换下一集" else "当前集播放结束后，投屏停留在本集",
                                                            color = Color(0xFFB8C3D0),
                                                            style = MaterialTheme.typography.labelSmall
                                                        )
                                                    }
                                                    Switch(
                                                        checked = castAutoNextEnabled,
                                                        onCheckedChange = null,
                                                        enabled = false,
                                                        modifier = Modifier.padding(start = 10.dp),
                                                        colors = SwitchDefaults.colors(
                                                            checkedThumbColor = Color.White,
                                                            checkedTrackColor = ModernAccent,
                                                            uncheckedThumbColor = Color(0xFFD5DCE5),
                                                            uncheckedTrackColor = Color(0xFF566272),
                                                            disabledCheckedThumbColor = Color.White,
                                                            disabledCheckedTrackColor = ModernAccent,
                                                            disabledUncheckedThumbColor = Color(0xFFD5DCE5),
                                                            disabledUncheckedTrackColor = Color(0xFF566272)
                                                        )
                                                    )
                                                }
                                            },
                                            onClick = {
                                                val enabled = !castAutoNextEnabled
                                                onCastAutoNextEnabledChange(enabled)
                                                playerPrefs.edit().putBoolean("cast_auto_next", enabled).apply()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(
                                                        modifier = Modifier.weight(1f),
                                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                                    ) {
                                                        Text(
                                                            "显示播放网速",
                                                            color = Color(0xFFF5F7FA),
                                                            fontWeight = FontWeight.SemiBold,
                                                            style = MaterialTheme.typography.bodyMedium
                                                        )
                                                        Text(
                                                            if (showNetworkMonitor) "全屏时显示播放状态和最近分片速度" else "已隐藏播放状态和网速显示",
                                                            color = Color(0xFFB8C3D0),
                                                            style = MaterialTheme.typography.labelSmall
                                                        )
                                                    }
                                                    Switch(
                                                        checked = showNetworkMonitor,
                                                        onCheckedChange = null,
                                                        enabled = false,
                                                        modifier = Modifier.padding(start = 10.dp),
                                                        colors = SwitchDefaults.colors(
                                                            checkedThumbColor = Color.White,
                                                            checkedTrackColor = ModernAccent,
                                                            uncheckedThumbColor = Color(0xFFD5DCE5),
                                                            uncheckedTrackColor = Color(0xFF566272),
                                                            disabledCheckedThumbColor = Color.White,
                                                            disabledCheckedTrackColor = ModernAccent,
                                                            disabledUncheckedThumbColor = Color(0xFFD5DCE5),
                                                            disabledUncheckedTrackColor = Color(0xFF566272)
                                                        )
                                                    )
                                                }
                                            },
                                            onClick = {
                                                val enabled = !showNetworkMonitor
                                                onShowNetworkMonitorChange(enabled)
                                                playerPrefs.edit().putBoolean("show_network_monitor", enabled).apply()
                                            }
                                        )
                                            }
                                            if (playerPanel == "more") {
                                                DropdownMenuItem(
                                                    text = {
                                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                            Text("片头片尾", color = Color(0xFFF5F7FA),
                                                                fontWeight = FontWeight.SemiBold,
                                                                style = MaterialTheme.typography.bodyMedium)
                                                            Text(
                                                                if (skipConfig.introEndMs > 0L || skipConfig.outroStartMs > 0L)
                                                                    "已为本片所有集数设置跳过时间" else "为当前影片设置片头和片尾",
                                                                color = Color(0xFFB8C3D0),
                                                                style = MaterialTheme.typography.labelSmall
                                                            )
                                                        }
                                                    },
                                                    onClick = {
                                                        onPlayerPanelChange("skip")
                                                    }
                                                )
                                            } else if (playerPanel == "skip") {
                                                SkipIntroOutroPanel(
                                                    config = skipConfig,
                                                    autoSkipEnabled = autoSkipEnabled,
                                                    currentPositionMs = position,
                                                    durationMs = duration,
                                                    onSave = { updated ->
                                                        onSkipConfigChange(updated)
                                                        SkipIntroOutroStore.save(context, skipConfigKey, updated)
                                                    },
                                                    onAutoSkipChange = { enabled ->
                                                        onAutoSkipEnabledChange(enabled)
                                                        SkipIntroOutroStore.setAutoSkipEnabled(context, enabled)
                                                    },
                                                    onClear = {
                                                        SkipIntroOutroStore.clear(context, skipConfigKey)
                                                        onSkipConfigChange(SkipIntroOutroConfig())
                                                    },
                                                    onDismiss = {
                                                        onSkipSettingsDismiss()
                                                        onPlayerPanelChange("more")
                                                    }
                                                )
                                            }
                                        }
                                        }
                                    }
                                }
                                }
                            }
}
