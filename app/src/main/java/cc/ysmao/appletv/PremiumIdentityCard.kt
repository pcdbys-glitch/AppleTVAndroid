package cc.ysmao.appletv

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun PremiumIdentityCard(
    tier: MemberTier,
    displayName: String,
    username: String,
    email: String? = null,
    expiresAtSeconds: Long,
    avatarEnabled: Boolean,
    modifier: Modifier = Modifier,
    nicknameAction: (@Composable () -> Unit)? = null
) {
    val svip = tier == MemberTier.SVIP
    // Keep the existing membership-expiry normalization and calculation unchanged.
    val expiryEpochSeconds = when {
        expiresAtSeconds <= 0L -> 0L
        expiresAtSeconds > 100_000_000_000L -> expiresAtSeconds / 1_000L
        else -> expiresAtSeconds
    }.takeIf { it in 1L..253_402_300_799L } ?: 0L
    val expiry = if (expiryEpochSeconds > 0L) {
        runCatching {
            SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(expiryEpochSeconds * 1_000L))
        }.getOrDefault("权益已生效")
    } else "权益已生效"
    val remainingDays = if (expiryEpochSeconds > 0L) {
        ceil((expiryEpochSeconds * 1_000.0 - System.currentTimeMillis()) / 86_400_000.0)
            .coerceAtLeast(0.0).coerceAtMost(Int.MAX_VALUE.toDouble()).toInt()
    } else null

    // A full 2π phase makes every animated coordinate periodic. At the loop
    // boundary sin/cos return to the same values, avoiding the visible snap
    // caused by moving a gradient from x=0 to x=1 and restarting it.
    val transition = rememberInfiniteTransition(label = "identity-seamless-flow")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(16000, easing = LinearEasing)),
        label = "identity-seamless-phase"
    )
    val cardShape = RoundedCornerShape(18.dp)

    Column(
        modifier.fillMaxWidth().clip(cardShape)
            .border(1.dp, if (svip) Color(0xAA9C83FF) else Color(0xAAE7B85F), cardShape)
    ) {
        // The animated artwork is isolated to this top identity region. The
        // date row and footer are separate siblings and cannot be crossed by it.
        Row(
            modifier = Modifier.fillMaxWidth()
                .drawBehind {
                    val w = size.width
                    val h = size.height
                    val s = sin(phase)
                    val c = cos(phase)
                    if (svip) {
                        drawRect(
                            Brush.horizontalGradient(
                                listOf(Color(0xFF0A1430), Color(0xFF16305F), Color(0xFF25224E), Color(0xFF0C1B3E))
                            )
                        )
                        // Two soft nebulae only; their centers travel on smooth,
                        // closed sinusoidal paths so the loop never jumps.
                        val blueCenter = Offset(w * (0.20f + 0.09f * s), h * (0.28f + 0.05f * c))
                        val violetCenter = Offset(w * (0.76f + 0.07f * c), h * (0.24f + 0.05f * s))
                        drawCircle(
                            Brush.radialGradient(
                                listOf(Color(0x773CCBFF), Color(0x333B75D8), Color.Transparent),
                                blueCenter, w * 0.48f
                            ), w * 0.48f, blueCenter
                        )
                        drawCircle(
                            Brush.radialGradient(
                                listOf(Color(0x886D58E8), Color(0x44D45DBD), Color.Transparent),
                                violetCenter, w * 0.46f
                            ), w * 0.46f, violetCenter
                        )
                        // Three fine ribbons: blue/cyan, violet and pink.
                        // The curves stay in the upper identity band.
                        for (i in 0..2) {
                            val lane = i * 0.045f
                            val drift = 0.025f * s
                            val path = Path().apply {
                                moveTo(w * (0.30f + lane + drift), h * (0.18f + i * 0.055f))
                                cubicTo(
                                    w * (0.48f + lane + 0.025f * c), h * (0.34f + i * 0.025f),
                                    w * (0.72f + lane - 0.025f * s), h * (0.08f + i * 0.065f),
                                    w * 1.02f, h * (0.22f + i * 0.055f)
                                )
                            }
                            val ribbon = when (i) {
                                0 -> Color(0xFF64DFFF)
                                1 -> Color(0xFFB69AFF)
                                else -> Color(0xFFFF8DCE)
                            }
                            val alpha = 0.48f + 0.18f * (0.5f + 0.5f * sin(phase + i))
                            drawPath(
                                path,
                                Brush.linearGradient(
                                    listOf(Color.Transparent, ribbon.copy(alpha = alpha), Color.White.copy(alpha = alpha * 0.72f), Color.Transparent)
                                ),
                                style = Stroke(width = (1.8f - i * 0.25f).dp.toPx())
                            )
                        }
                        val glintX = w * (0.50f + 0.34f * s)
                        drawCircle(Color(0xBFFFFFFF), 1.3.dp.toPx(), Offset(glintX, h * 0.22f))
                        drawCircle(Color(0x6655DFFF), 3.2.dp.toPx(), Offset(glintX, h * 0.22f))
                    } else {
                        drawRect(
                            Brush.linearGradient(
                                listOf(Color(0xFF21190F), Color(0xFF4A3218), Color(0xFF302315), Color(0xFF19150F)),
                                start = Offset(0f, 0f), end = Offset(w, h)
                            )
                        )
                        val glowCenter = Offset(w * (0.78f + 0.07f * s), h * (0.22f + 0.035f * c))
                        val glowAlpha = 0.78f + 0.12f * (0.5f + 0.5f * sin(phase))
                        drawCircle(
                            Brush.radialGradient(
                                listOf(Color(0xFFFFD77A).copy(alpha = glowAlpha), Color(0x77F4A83D), Color.Transparent),
                                glowCenter, w * 0.38f
                            ), w * 0.38f, glowCenter
                        )
                        // Two flowing champagne-gold arcs plus one hairline.
                        // They rise from the left, curve toward the crown, then fade.
                        for (i in 0..1) {
                            val lane = i * 0.045f
                            val path = Path().apply {
                                moveTo(w * (0.30f + lane + 0.025f * s), h * (0.34f + i * 0.035f))
                                cubicTo(
                                    w * (0.50f + 0.025f * c), h * (0.20f + i * 0.045f),
                                    w * (0.76f + 0.025f * s), h * (0.10f + i * 0.055f),
                                    w * 1.02f, h * (0.25f + i * 0.035f)
                                )
                            }
                            val alpha = 0.56f + 0.22f * (0.5f + 0.5f * sin(phase + i * 0.7f))
                            drawPath(
                                path,
                                Brush.linearGradient(
                                    listOf(Color.Transparent, Color(0xFFFFE7A0).copy(alpha = alpha), Color(0xFFFFB83E).copy(alpha = alpha * 0.82f), Color.Transparent)
                                ),
                                style = Stroke(width = (2.0f - i * 0.35f).dp.toPx())
                            )
                        }
                        drawPath(
                            Path().apply {
                                moveTo(w * 0.24f, h * 0.23f)
                                cubicTo(w * 0.48f, h * (0.08f + 0.018f * c), w * 0.72f, h * 0.13f, w * 0.96f, h * 0.19f)
                            },
                            Color(0x55FFE9B0),
                            style = Stroke(width = 0.8.dp.toPx())
                        )
                        val glintX = w * (0.42f + 0.40f * s)
                        drawCircle(Color(0xCCFFF6D9), 1.2.dp.toPx(), Offset(glintX, h * 0.25f))
                        drawCircle(Color(0x66FFD36A), 3.0.dp.toPx(), Offset(glintX, h * 0.25f))
                    }
                }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (avatarEnabled) MemberAppIconAvatar(isVip = true, isSvip = svip, modifier = Modifier.size(54.dp))
            else MemberAppIconAvatar(isVip = false, isSvip = false, modifier = Modifier.size(54.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(displayName, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    nicknameAction?.invoke()
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Person, null, tint = Color(0xFFD4DDF1), modifier = Modifier.size(14.dp))
                    Text("账号：$username", color = Color(0xFFE5EAF5), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!email.isNullOrBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.Mail, null, tint = Color(0xFFD4DDF1), modifier = Modifier.size(14.dp))
                        Text("邮箱：$email", color = Color(0xFFE5EAF5), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            // Crown now owns real layout space; it can no longer float over text.
            PremiumCrown(svip = svip, phase = phase, modifier = Modifier.size(width = 34.dp, height = 32.dp))
            Spacer(Modifier.width(7.dp))
            Column(
                Modifier.clip(RoundedCornerShape(24.dp))
                    .background(Brush.horizontalGradient(if (svip) listOf(Color(0xFF71DFFF), Color(0xFFB98AFF), Color(0xFFFF8DDA)) else listOf(Color(0xFFFFE59A), Color(0xFFFFB83F), Color(0xFFFFE28A))))
                    .border(1.dp, if (svip) Color(0x99F1E9FF) else Color(0xCCFFF0C2), RoundedCornerShape(24.dp))
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Default.WorkspacePremium, null, tint = if (svip) Color(0xFF17204F) else Color(0xFF55320B), modifier = Modifier.size(16.dp))
                    Text(if (svip) "SVIP" else "VIP", color = if (svip) Color(0xFF17204F) else Color(0xFF55320B), fontSize = 16.sp, fontWeight = FontWeight.Black)
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(Icons.Default.CalendarMonth, null, tint = Color(0xFFDCE5F6), modifier = Modifier.size(18.dp))
                    Text("到期时间", color = Color(0xFFE8EDF8), fontSize = 13.sp)
                }
                Text(expiry, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 25.dp))
            }
            Box(Modifier.width(1.dp).height(34.dp).background(Color.White.copy(alpha = 0.28f)))
            Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(Icons.Default.AccessTime, null, tint = Color(0xFFDCE5F6), modifier = Modifier.size(18.dp))
                    Text("剩余天数", color = Color(0xFFE8EDF8), fontSize = 13.sp)
                }
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(start = 25.dp)) {
                    Text(remainingDays?.toString() ?: "—", color = Color(0xFFFFE56E), fontSize = 20.sp, fontWeight = FontWeight.Black)
                    Text(" 天", color = Color(0xFFFFE6A0), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().background(if (svip) Brush.horizontalGradient(listOf(Color(0xFF26194D), Color(0xFF25215B), Color(0xFF172B5B))) else Brush.horizontalGradient(listOf(Color(0xFF29262A), Color(0xFF292A35), Color(0xFF28262A))))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("YSMao", color = if (svip) Color(0xFFD7E9FF) else Color(0xFFFFD98C), fontSize = 19.sp, fontWeight = FontWeight.Black)
            Box(Modifier.padding(horizontal = 14.dp).width(1.dp).height(30.dp).background(if (svip) Color(0x997FCBFF) else Color(0x99F6D88B)))
            Text(if (svip) "◆  SVIP 专属特权 · 畅享极致体验" else "◆  尊享会员特权 · 畅享高清影视", color = if (svip) Color(0xFFE2E8FF) else Color(0xFFFFE2A0), fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PremiumCrown(svip: Boolean, phase: Float, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.48f
        val cw = w * 0.82f
        val ch = h * 0.78f
        val glow = if (svip) Color(0xFF9D8CFF) else Color(0xFFFFD36A)
        val pulse = 0.66f + 0.22f * (0.5f + 0.5f * sin(phase))
        drawCircle(
            Brush.radialGradient(
                listOf(glow.copy(alpha = pulse * 0.72f), glow.copy(alpha = 0.12f), Color.Transparent),
                Offset(cx, cy), cw * 0.78f
            ), cw * 0.78f, Offset(cx, cy)
        )
        val crown = Path().apply {
            moveTo(cx - cw * 0.50f, cy - ch * 0.12f)
            lineTo(cx - cw * 0.34f, cy + ch * 0.22f)
            lineTo(cx - cw * 0.19f, cy - ch * 0.43f)
            lineTo(cx, cy + ch * 0.02f)
            lineTo(cx + cw * 0.18f, cy - ch * 0.42f)
            lineTo(cx + cw * 0.34f, cy + ch * 0.20f)
            lineTo(cx + cw * 0.50f, cy - ch * 0.12f)
            lineTo(cx + cw * 0.39f, cy + ch * 0.47f)
            lineTo(cx - cw * 0.39f, cy + ch * 0.47f)
            close()
        }
        drawPath(crown, Color(0x99090D18), style = Stroke(width = 1.dp.toPx()))
        drawPath(
            crown,
            Brush.linearGradient(
                if (svip) listOf(Color(0xFFEAFBFF), Color(0xFF8BEAFF), Color(0xFF9A72E8), Color(0xFFFF8FD4))
                else listOf(Color(0xFFFFFBE0), Color(0xFFFFE08A), Color(0xFFE5A02F), Color(0xFFFFD66A)),
                Offset(cx - cw, cy - ch), Offset(cx + cw, cy + ch)
            )
        )
        drawPath(crown, Color.White.copy(alpha = 0.78f), style = Stroke(width = 1.dp.toPx()))
        drawRoundRect(
            Brush.verticalGradient(
                if (svip) listOf(Color(0xFFEAFBFF), Color(0xFF9D83E8), Color(0xFF654A9F))
                else listOf(Color(0xFFFFF5C9), Color(0xFFFFC34D), Color(0xFF9A5B13))
            ),
            Offset(cx - cw * 0.39f, cy + ch * 0.34f),
            Size(cw * 0.78f, ch * 0.17f),
            cornerRadius = CornerRadius(ch * 0.055f)
        )
        val sparkleAlpha = 0.72f + 0.25f * (0.5f + 0.5f * sin(phase + 0.8f))
        for (i in -2..2) {
            val px = cx + i * cw * 0.24f
            val py = cy + if (i == 0) -ch * 0.43f else if (kotlin.math.abs(i) == 1) -ch * 0.18f else -ch * 0.12f
            drawCircle(Color.White.copy(alpha = sparkleAlpha), 1.45.dp.toPx(), Offset(px, py))
        }
    }
}
