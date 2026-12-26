package cc.ysmao.appletv

import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun PlayerSpeedControl(
    playerPanel: String,
    onPlayerPanelChange: (String) -> Unit,
    temporaryBoost: Boolean,
    speed: Float,
    onSpeedChange: (Float) -> Unit,
    boostSpeed: Float,
    onBoostSpeedChange: (Float) -> Unit,
    playerPrefs: SharedPreferences
) {
                            Box {
                                TextButton(onClick = { onPlayerPanelChange(if (playerPanel == "speed") "" else "speed") },
                                    contentPadding = PaddingValues(horizontal = 4.dp)) {
                                    Text(if (temporaryBoost) "${boostSpeed}x" else "${speed}x",
                                        color = if (temporaryBoost) ModernAccent else Color.White, fontWeight = FontWeight.SemiBold)
                                }
                                DropdownMenu(expanded = playerPanel == "speed",
                                    onDismissRequest = { onPlayerPanelChange("") },
                                    modifier = Modifier.background(Color(0xFF18212C)).width(316.dp)) {
                                    Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Column(Modifier.weight(1.15f)) {
                                            Text("常规倍速", color = ModernMuted,
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(start = 6.dp, bottom = 4.dp))
                                            listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).chunked(3).forEach { rates ->
                                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    rates.forEach { rate ->
                                                        TextButton(
                                                            onClick = {
                                                                onSpeedChange(rate)
                                                                playerPrefs.edit().putFloat("speed", rate).apply()
                                                                onPlayerPanelChange("")
                                                            },
                                                            contentPadding = PaddingValues(horizontal = 5.dp, vertical = 2.dp),
                                                            modifier = Modifier.weight(1f)
                                                        ) {
                                                            Text("${rate}x",
                                                                color = if (speed == rate) ModernAccent else Color.White,
                                                                style = MaterialTheme.typography.labelMedium)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        Column(Modifier.weight(0.85f)) {
                                            Text("长按临时倍速", color = ModernMuted,
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(start = 6.dp, bottom = 4.dp))
                                            listOf(2f, 3f, 4f).forEach { rate ->
                                                TextButton(
                                                    onClick = {
                                                        onBoostSpeedChange(rate)
                                                        playerPrefs.edit().putFloat("boost_speed", rate).apply()
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Text("${rate}x",
                                                        color = if (boostSpeed == rate) ModernAccent else Color.White,
                                                        style = MaterialTheme.typography.labelMedium)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
}
