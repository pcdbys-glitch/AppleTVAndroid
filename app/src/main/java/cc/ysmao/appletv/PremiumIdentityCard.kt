package cc.ysmao.appletv

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.geometry.Offset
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
    // Normalize seconds/milliseconds and guard malformed cached membership expiry values.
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
    val transition = rememberInfiniteTransition(label = "identity-neon-flow")
    val flow by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing)),
        label = "identity-light-sweep"
    )
    val cardShape = RoundedCornerShape(18.dp)
    Column(
        modifier.fillMaxWidth().clip(cardShape)
            .drawBehind {
                val w = size.width
                val h = size.height
                if (svip) {
                    // Blue, sapphire, violet, magenta and cyan travel through the
                    // identity card; the CENTER benefit surface keeps its own palette.
                    drawRect(
                        Brush.linearGradient(
                            listOf(
                                Color(0xFF101B49), Color(0xFF2457A0), Color(0xFF6243A5),
                                Color(0xFFB04491), Color(0xFF4A4FA2), Color(0xFF168BAA),
                                Color(0xFF101B49)
                            ),
                            start = Offset(w * (flow - 0.82f), h * 0.08f),
                            end = Offset(w * (flow + 1.02f), h * 0.92f)
                        )
                    )
                    val wave = flow * 6.28318f
                    val cyanCenter = Offset(w * (0.20f + 0.13f * kotlin.math.sin(wave)), h * (0.48f + 0.08f * kotlin.math.cos(wave)))
                    val violetCenter = Offset(w * (0.58f + 0.10f * kotlin.math.cos(wave + 1.2f)), h * 0.34f)
                    val pinkCenter = Offset(w * (0.88f + 0.08f * kotlin.math.sin(wave + 2.1f)), h * (0.58f + 0.07f * kotlin.math.cos(wave)))
                    drawCircle(
                        Brush.radialGradient(listOf(Color(0xAA27CFFF), Color(0x554A83FF), Color.Transparent), cyanCenter, w * 0.66f),
                        w * 0.66f, cyanCenter
                    )
                    drawCircle(
                        Brush.radialGradient(listOf(Color(0x997D55FF), Color(0x555B52FF), Color.Transparent), violetCenter, w * 0.62f),
                        w * 0.62f, violetCenter
                    )
                    drawCircle(
                        Brush.radialGradient(listOf(Color(0x99F04DBD), Color(0x554C4DB0), Color.Transparent), pinkCenter, w * 0.58f),
                        w * 0.58f, pinkCenter
                    )
                    // Layered flowing ribbons create visible motion without changing
                    // the card's size, content layout, or interaction behavior.
                    for (i in 0..4) {
                        val offset = i * 0.045f
                        val path = Path().apply {
                            moveTo(w * (0.34f + offset + 0.08f * kotlin.math.sin(wave)), h * (0.78f + i * 0.035f))
                            cubicTo(
                                w * (0.56f + offset), h * (0.88f - i * 0.018f),
                                w * (0.72f + offset), h * (0.34f + i * 0.035f),
                                w * (1.04f), h * (0.46f + i * 0.045f)
                            )
                        }
                        val ribbonColor = when (i % 3) {
                            0 -> Color(0xFF55DFFF)
                            1 -> Color(0xFFE56BFF)
                            else -> Color(0xFF9A8CFF)
                        }
                        drawPath(
                            path,
                            Brush.linearGradient(listOf(Color.Transparent, ribbonColor.copy(alpha = 0.82f), Color(0xAAFFFFFF), Color.Transparent)),
                            style = Stroke(width = (2.2f - i * 0.22f).dp.toPx())
                        )
                    }
                    val glintX = w * (0.18f + 0.70f * flow)
                    drawCircle(Color(0xD6D9F8FF), 1.7.dp.toPx(), Offset(glintX, h * 0.72f))
                    drawCircle(Color(0x8855DFFF), 4.2.dp.toPx(), Offset(glintX, h * 0.72f))
                    drawLine(
                        Brush.linearGradient(listOf(Color.Transparent, Color(0x6655DFFF), Color(0x55F18BFF), Color.Transparent)),
                        Offset(0f, h * 0.58f), Offset(w, h * 0.58f), 0.9.dp.toPx()
                    )
                } else {
                    drawRect(Brush.linearGradient(listOf(Color(0xFF101B34), Color(0xFF172A50), Color(0xFF171F35), Color(0xFF33251E)), start = Offset(0f, 0f), end = Offset(w, h)))
                    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFD77A), Color(0x99F4A83D), Color.Transparent), Offset(w * 0.86f, h * 0.43f), w * 0.48f), w * 0.48f, Offset(w * 0.86f, h * 0.43f))
                    for (i in 0..3) {
                        val path = Path().apply {
                            moveTo(w * (0.57f + i * 0.035f), h * (0.72f + i * 0.035f))
                            cubicTo(w * 0.78f, h * (0.80f + i * 0.02f), w * 0.84f, h * (0.42f + i * 0.04f), w * 1.03f, h * (0.49f + i * 0.035f))
                        }
                        drawPath(path, Brush.linearGradient(listOf(Color.Transparent, Color(0xFFFFE7A0), Color(0xFFFFB83E), Color.Transparent)), style = Stroke(width = (2.4f - i * 0.3f).dp.toPx()))
                    }
                    drawPath(Path().apply {
                        moveTo(w * 0.68f, h * 0.12f); cubicTo(w * 0.52f, h * 0.26f, w * 0.46f, h * 0.46f, w * 0.25f, h * 0.60f)
                    }, Color(0x44FFE5A4), style = Stroke(width = 1.dp.toPx()))
                    // Subtle diagonal gold rays enrich the existing glow while staying
                    // behind the content and within the original card bounds.
                    drawPath(
                        Path().apply {
                            moveTo(w * 0.42f, h * 0.04f)
                            cubicTo(w * 0.58f, h * 0.20f, w * 0.72f, h * 0.26f, w * 0.96f, h * 0.30f)
                        },
                        Brush.linearGradient(
                            listOf(Color.Transparent, Color(0x66FFE6A2), Color(0x22FFC65A), Color.Transparent),
                            Offset(w * 0.42f, h * 0.04f), Offset(w * 0.96f, h * 0.30f)
                        ),
                        style = Stroke(width = 1.35.dp.toPx())
                    )
                    drawPath(
                        Path().apply {
                            moveTo(w * 0.53f, h * 0.02f)
                            cubicTo(w * 0.68f, h * 0.18f, w * 0.82f, h * 0.22f, w * 1.02f, h * 0.24f)
                        },
                        Color(0x33FFF0C4),
                        style = Stroke(width = 0.7.dp.toPx())
                    )
                }
                // Large jeweled crown on the right, matching the reference artwork.
                val cx = w * 0.82f
                val cy = h * 0.48f
                val cw = w * 0.18f
                val ch = h * 0.22f
                val crown = Path().apply {
                    moveTo(cx - cw * 0.50f, cy - ch * 0.18f)
                    lineTo(cx - cw * 0.34f, cy + ch * 0.22f)
                    lineTo(cx - cw * 0.19f, cy - ch * 0.44f)
                    lineTo(cx, cy + ch * 0.03f)
                    lineTo(cx + cw * 0.18f, cy - ch * 0.43f)
                    lineTo(cx + cw * 0.34f, cy + ch * 0.20f)
                    lineTo(cx + cw * 0.50f, cy - ch * 0.16f)
                    lineTo(cx + cw * 0.39f, cy + ch * 0.48f)
                    lineTo(cx - cw * 0.39f, cy + ch * 0.48f)
                    close()
                }
                val crownGlow = if (svip) Color(0xAA7DEBFF) else Color(0xFFFFD36A)
                drawCircle(
                    Brush.radialGradient(
                        listOf(crownGlow.copy(alpha = 0.78f), crownGlow.copy(alpha = 0.22f), Color.Transparent),
                        Offset(cx, cy), cw * 1.7f
                    ), cw * 1.7f, Offset(cx, cy)
                )
                // A restrained offset silhouette gives the crown visible depth without
                // changing card measurement or introducing image-loading work.
                val crownShadow = Path().apply {
                    addPath(crown)
                    translate(Offset(0f, ch * 0.10f))
                }
                drawPath(crownShadow, Color(0x990A0D18))
                drawPath(
                    crown,
                    Brush.linearGradient(
                        if (svip) listOf(Color(0xFFE9FCFF), Color(0xFF8BEAFF), Color(0xFF9A72E8), Color(0xFFFF8FD4))
                        else listOf(Color(0xFFFFFBE0), Color(0xFFFFE08A), Color(0xFFE5A02F), Color(0xFFFFD66A)),
                        Offset(cx - cw, cy - ch), Offset(cx + cw, cy + ch)
                    )
                )
                // Faceted panels catch light like polished metal rather than a flat icon.
                val leftFacet = Path().apply {
                    moveTo(cx - cw * 0.34f, cy + ch * 0.22f)
                    lineTo(cx - cw * 0.19f, cy - ch * 0.44f)
                    lineTo(cx, cy + ch * 0.03f)
                    lineTo(cx - cw * 0.12f, cy + ch * 0.40f)
                    close()
                }
                val rightFacet = Path().apply {
                    moveTo(cx, cy + ch * 0.03f)
                    lineTo(cx + cw * 0.18f, cy - ch * 0.43f)
                    lineTo(cx + cw * 0.34f, cy + ch * 0.20f)
                    lineTo(cx + cw * 0.12f, cy + ch * 0.40f)
                    close()
                }
                drawPath(leftFacet, if (svip) Color(0x66FFFFFF) else Color(0x88FFF8D7))
                drawPath(rightFacet, if (svip) Color(0x667E5BC8) else Color(0x668A4B0B))
                drawRoundRect(
                    Brush.verticalGradient(
                        if (svip) listOf(Color(0xFFEAFBFF), Color(0xFF9D83E8), Color(0xFF654A9F))
                        else listOf(Color(0xFFFFF5C9), Color(0xFFFFC34D), Color(0xFF9A5B13))
                    ),
                    Offset(cx - cw * 0.39f, cy + ch * 0.34f),
                    androidx.compose.ui.geometry.Size(cw * 0.78f, ch * 0.17f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(ch * 0.055f)
                )
                drawPath(crown, if (svip) Color(0xFFEAFBFF) else Color(0xFFFFF7D7), style = Stroke(width = 1.35.dp.toPx()))
                // Fine specular streaks add a metallic highlight to the center peak.
                drawLine(
                    Color.White.copy(alpha = 0.88f),
                    Offset(cx - cw * 0.04f, cy - ch * 0.30f),
                    Offset(cx, cy + ch * 0.02f),
                    1.1.dp.toPx()
                )
                for (i in -2..2) {
                    val px = cx + i * cw * 0.24f
                    val py = cy + if (i == 0) -ch * 0.44f else if (kotlin.math.abs(i) == 1) -ch * 0.18f else -ch * 0.16f
                    drawCircle(Color.White.copy(alpha = 0.96f), 2.0.dp.toPx(), Offset(px, py))
                    drawCircle(crownGlow.copy(alpha = 0.75f), 3.0.dp.toPx(), Offset(px, py))
                }
                drawRoundRect(
                    color = if (svip) Color(0xAA8B75FF) else Color(0x99E8B95F),
                    style = Stroke(width = 1.dp.toPx()),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(18.dp.toPx())
                )
            }
            .border(1.dp, if (svip) Color(0xAA9C83FF) else Color(0xAAE7B85F), cardShape)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (avatarEnabled) MemberAppIconAvatar(isVip = true, isSvip = svip, modifier = Modifier.size(68.dp))
            else MemberAppIconAvatar(isVip = false, isSvip = false, modifier = Modifier.size(68.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(displayName, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    nicknameAction?.invoke()
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Person, null, tint = Color(0xFFD4DDF1), modifier = Modifier.size(16.dp))
                    Text("账号：$username", color = Color(0xFFE5EAF5), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!email.isNullOrBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.Mail, null, tint = Color(0xFFD4DDF1), modifier = Modifier.size(16.dp))
                        Text("邮箱：$email", color = Color(0xFFE5EAF5), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Column(
                Modifier.clip(RoundedCornerShape(24.dp))
                    .background(Brush.horizontalGradient(if (svip) listOf(Color(0xFF71DFFF), Color(0xFFB98AFF), Color(0xFFFF8DDA)) else listOf(Color(0xFFFFE59A), Color(0xFFFFB83F), Color(0xFFFFE28A))))
                    .border(1.dp, if (svip) Color(0x99F1E9FF) else Color(0xCCFFF0C2), RoundedCornerShape(24.dp))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Default.WorkspacePremium, null, tint = if (svip) Color(0xFF17204F) else Color(0xFF55320B), modifier = Modifier.size(17.dp))
                    Text(if (svip) "SVIP" else "VIP", color = if (svip) Color(0xFF17204F) else Color(0xFF55320B), fontSize = 17.sp, fontWeight = FontWeight.Black)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp)
                .background(Color.White.copy(alpha = 0.22f))
        ) {}
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(Icons.Default.CalendarMonth, null, tint = Color(0xFFDCE5F6), modifier = Modifier.size(18.dp))
                    Text("到期时间", color = Color(0xFFE8EDF8), fontSize = 13.sp)
                }
                Text(expiry, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 25.dp))
            }
            Box(Modifier.width(1.dp).height(42.dp).background(Color.White.copy(alpha = 0.42f)))
            Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(Icons.Default.AccessTime, null, tint = Color(0xFFDCE5F6), modifier = Modifier.size(18.dp))
                    Text("剩余天数", color = Color(0xFFE8EDF8), fontSize = 13.sp)
                }
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(start = 25.dp)) {
                    Text(remainingDays?.toString() ?: "—", color = Color(0xFFFFE56E), fontSize = 23.sp, fontWeight = FontWeight.Black)
                    Text(" 天", color = Color(0xFFFFE6A0), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().background(if (svip) Brush.horizontalGradient(listOf(Color(0xFF26194D), Color(0xFF25215B), Color(0xFF172B5B))) else Brush.horizontalGradient(listOf(Color(0xFF29262A), Color(0xFF292A35), Color(0xFF28262A))))
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("YSMao", color = if (svip) Color(0xFFD7E9FF) else Color(0xFFFFD98C), fontSize = 19.sp, fontWeight = FontWeight.Black)
            Box(Modifier.padding(horizontal = 14.dp).width(1.dp).height(30.dp).background(if (svip) Color(0x997FCBFF) else Color(0x99F6D88B)))
            Text(if (svip) "◆  SVIP 专属特权 · 畅享极致体验" else "◆  尊享会员特权 · 畅享高清影视", color = if (svip) Color(0xFFE2E8FF) else Color(0xFFFFE2A0), fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
