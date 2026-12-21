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
import kotlin.math.pow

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
            // Restore the original full-card base palette. Only the decorative
            // light artwork below is clipped to the top identity row.
            .drawBehind {
                val w = size.width
                val h = size.height
                if (svip) {
                    drawRect(
                        Brush.linearGradient(
                            listOf(
                                Color(0xFF101B49), Color(0xFF2457A0), Color(0xFF6243A5),
                                Color(0xFFB04491), Color(0xFF4A4FA2), Color(0xFF168BAA),
                                Color(0xFF101B49)
                            ),
                            start = Offset(
                                w * (0.10f + 0.16f * sin(phase)),
                                h * (0.08f + 0.10f * cos(phase))
                            ),
                            end = Offset(
                                w * (0.90f + 0.16f * cos(phase + 0.7f)),
                                h * (0.92f + 0.10f * sin(phase + 0.7f))
                            )
                        )
                    )
                } else {
                    drawRect(
                        Brush.linearGradient(
                            listOf(Color(0xFF101B34), Color(0xFF172A50), Color(0xFF171F35), Color(0xFF33251E)),
                            start = Offset(0f, 0f), end = Offset(w, h)
                        )
                    )
                }
            }
            .border(1.dp, if (svip) Color(0xAA9C83FF) else Color(0xAAE7B85F), cardShape)
    ) {
        // Top-only decorative layer: the base card color remains continuous
        // behind the date section, while every glow/ribbon is clipped here.
        Row(
            modifier = Modifier.fillMaxWidth()
                .drawBehind {
                    val w = size.width
                    val h = size.height
                    val base = phase
                    fun curve(t: Float, p0: Offset, p1: Offset, p2: Offset, p3: Offset): Offset {
                        val u = 1f - t
                        return Offset(
                            u*u*u*p0.x + 3f*u*u*t*p1.x + 3f*u*t*t*p2.x + t*t*t*p3.x,
                            u*u*u*p0.y + 3f*u*u*t*p1.y + 3f*u*t*t*p2.y + t*t*t*p3.y
                        )
                    }
                    // Broad, slowly drifting light fields form the primary effect.
                    // They remain behind the identity content and never alter the card palette.
                    if (svip) {
                        val blue = Color(0xFF63DFFF)
                        val violet = Color(0xFFB99AFF)
                        val pink = Color(0xFFFF8BCF)
                        val c1 = Offset(w * (0.22f + 0.30f * sin(base)), h * (0.42f + 0.12f * cos(base)))
                        val c2 = Offset(w * (0.78f + 0.22f * cos(base + 1.1f)), h * (0.48f + 0.10f * sin(base + 1.1f)))
                        drawCircle(Brush.radialGradient(listOf(blue.copy(alpha = 0.58f), blue.copy(alpha = 0.22f), Color.Transparent), c1, w * 0.62f), w * 0.62f, c1)
                        drawCircle(Brush.radialGradient(listOf(violet.copy(alpha = 0.48f), pink.copy(alpha = 0.22f), Color.Transparent), c2, w * 0.58f), w * 0.58f, c2)
                        drawRect(Brush.linearGradient(
                            colorStops = arrayOf(
                                0f to Color.Transparent, 0.28f to blue.copy(alpha = 0.14f),
                                0.50f to violet.copy(alpha = 0.22f), 0.72f to pink.copy(alpha = 0.14f),
                                1f to Color.Transparent
                            ),
                            start = Offset(w * (0.5f + 0.22f * sin(base + 0.5f)) - w * 0.7f, 0f),
                            end = Offset(w * (0.5f + 0.22f * sin(base + 0.5f)) + w * 0.7f, h)
                        ))
                        val colors = listOf(blue, violet, pink)
                        drawFiberField(w, h, phase, listOf(blue, violet, pink), 88)
                    } else {
                        val gold = Color(0xFFFFD77A)
                        val glow = Offset(w * (0.48f + 0.30f * sin(base)), h * (0.44f + 0.12f * cos(base)))
                        val glow2 = Offset(w * (0.78f + 0.18f * cos(base + 1f)), h * 0.38f)
                        drawCircle(Brush.radialGradient(listOf(gold.copy(alpha = 0.62f), Color(0x99F4A83D), Color.Transparent), glow, w * 0.66f), w * 0.66f, glow)
                        drawCircle(Brush.radialGradient(listOf(Color(0xFFFFE8B0).copy(alpha = 0.34f), gold.copy(alpha = 0.12f), Color.Transparent), glow2, w * 0.52f), w * 0.52f, glow2)
                        drawRect(Brush.linearGradient(
                            colorStops = arrayOf(0f to Color.Transparent, 0.30f to Color(0xFFFFC45A).copy(alpha = 0.12f),
                                0.50f to Color(0xFFFFE6A0).copy(alpha = 0.25f), 0.70f to Color(0xFFFFB84A).copy(alpha = 0.12f),
                                1f to Color.Transparent),
                            start = Offset(w * (0.5f + 0.22f * sin(base + 0.4f)) - w * 0.72f, 0f),
                            end = Offset(w * (0.5f + 0.22f * sin(base + 0.4f)) + w * 0.72f, h)
                        ))
                        drawFiberField(w, h, phase, listOf(gold, Color(0xFFFFE8B0)), 76)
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


/**
 * Organic flowing fiber bundles.
 *
 * Four loose ribbons replace the old evenly spaced lanes. Each ribbon contains
 * a small cluster of tapered filaments with a broad, unmistakable S-curve.
 * The bundles breathe and drift together; individual fibers lag slightly so
 * the result feels like illuminated silk rather than parallel strings.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFiberField(
    width: Float,
    height: Float,
    phase: Float,
    palette: List<Color>,
    strandCount: Int
) {
    val tau = (2.0 * Math.PI).toFloat()
    val breathe = 0.5f + 0.5f * sin(phase)
    val bundleCenters = listOf(0.16f, 0.39f, 0.64f, 0.86f)
    val fibersPerBundle = 6
    val steps = 64

    for (bundle in bundleCenters.indices) {
        val bundlePhase = phase * 0.48f + bundle * 1.37f
        val center = height * (
            bundleCenters[bundle] +
                0.022f * sin(phase * 0.72f + bundle * 1.1f)
            )
        val bend = height * (0.075f + 0.018f * sin(phase * 0.55f + bundle))
        val paletteColor = palette[bundle % palette.size]

        // A diffuse ribbon glow gives the cluster volume without making a bead.
        val glowPoints = ArrayList<Offset>(steps + 1)
        for (step in 0..steps) {
            val t = step / steps.toFloat()
            val wave = sin(t * tau * 0.78f + bundlePhase) * bend
            val secondary = sin(t * tau * 1.52f - bundlePhase * 0.62f) * height * 0.022f
            val y = center + (wave + secondary) * (0.88f + 0.12f * breathe)
            glowPoints += Offset(width * (-0.08f + 1.16f * t), y)
        }
        for (step in 0 until steps) {
            val t = (step + 0.5f) / steps.toFloat()
            val taper = sin(Math.PI.toFloat() * t).coerceAtLeast(0f)
            drawLine(
                paletteColor.copy(alpha = 0.025f + 0.025f * breathe),
                glowPoints[step],
                glowPoints[step + 1],
                strokeWidth = (height * 0.035f * taper).coerceAtLeast(1.dp.toPx())
            )
        }

        for (fiber in 0 until fibersPerBundle) {
            val fiberOffset = (fiber - (fibersPerBundle - 1) / 2f) * height * 0.0085f
            val personalPhase = bundlePhase + fiber * 0.19f
            val points = ArrayList<Offset>(steps + 1)

            for (step in 0..steps) {
                val t = step / steps.toFloat()
                val envelope = sin(Math.PI.toFloat() * t)
                val primary = sin(t * tau * 0.78f + personalPhase) * bend
                val secondary = sin(t * tau * 1.52f - personalPhase * 0.62f) * height * 0.022f
                val gentleDrift = sin(phase * 0.63f + t * 2.1f + fiber * 0.24f) * height * 0.012f
                val y = center + fiberOffset + (primary + secondary + gentleDrift) * envelope
                val x = width * (-0.08f + 1.16f * t)
                points += Offset(x, y)
            }

            val fine = fiber == 0 || fiber == fibersPerBundle - 1
            val baseAlpha = if (fine) 0.075f else 0.13f + (fiber % 3) * 0.018f
            val stroke = if (fine) 0.34f else 0.48f + (fiber % 2) * 0.16f
            val color = paletteColor.copy(alpha = baseAlpha * (0.82f + breathe * 0.18f))

            for (step in 0 until steps) {
                val t = (step + 0.5f) / steps.toFloat()
                val taper = sin(Math.PI.toFloat() * t).coerceAtLeast(0f).pow(0.72f)
                val shimmer = 0.84f + 0.16f * sin(phase * 0.7f + fiber * 0.31f + t * 2f)
                drawLine(
                    color.copy(alpha = color.alpha * taper * shimmer),
                    points[step],
                    points[step + 1],
                    strokeWidth = stroke.dp.toPx()
                )

                // A wide, soft traveling highlight; deliberately no point-like beads.
                val head = 0.5f + 0.42f * sin(phase * 0.34f + bundle * 0.8f + fiber * 0.12f)
                val distance = kotlin.math.abs(t - head)
                val highlight = kotlin.math.exp(-(distance * distance) / 0.010f).toFloat()
                if (highlight > 0.025f) {
                    drawLine(
                        paletteColor.copy(alpha = 0.22f * highlight * taper),
                        points[step],
                        points[step + 1],
                        strokeWidth = (stroke * 1.9f).dp.toPx()
                    )
                }
            }
        }
    }
}
