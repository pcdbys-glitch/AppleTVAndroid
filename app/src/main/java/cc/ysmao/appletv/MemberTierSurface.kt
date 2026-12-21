package cc.ysmao.appletv

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun MemberTierSurface(
    tier: MemberTier,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 18.dp,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    variant: MemberSurfaceVariant = MemberSurfaceVariant.BENEFIT,
    content: @Composable () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "member-tier-surface")
    val phase by transition.animateFloat(
        initialValue = 0f, targetValue = (2.0 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(16000, easing = LinearEasing)),
        label = "member-surface-flow"
    )
    val nebulaLeft by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(11000, easing = LinearEasing)),
        label = "svip-left-nebula"
    )
    val nebulaRight by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(13000, easing = LinearEasing)),
        label = "svip-right-nebula"
    )
    val identitySurface = variant == MemberSurfaceVariant.IDENTITY
    val shape = RoundedCornerShape(cornerRadius)
    val svipColors = if (identitySurface) listOf(
        Color(0xFF111A3A), Color(0xFF263B78), Color(0xFF684A91),
        Color(0xFF9A477E), Color(0xFF315F91), Color(0xFF14294F),
        Color(0xFF111A3A)
    ) else if (variant == MemberSurfaceVariant.CENTER) listOf(
        Color(0xFF0A1532), Color(0xFF244A83), Color(0xFF624A91),
        Color(0xFF9A477E), Color(0xFF315F91), Color(0xFF14294F),
        Color(0xFF0A1532)
    ) else listOf(
        Color(0xFF0B1532), Color(0xFF172D61), Color(0xFF315BA8),
        Color(0xFF1E3E78), Color(0xFF172D61), Color(0xFF0B1532)
    )
    val backgroundColors = when (tier) {
        MemberTier.VIP -> listOf(IdentityVipSurfaceStart, IdentityVipSurfaceMiddle, IdentityVipSurfaceEnd)
        MemberTier.SVIP -> listOf(IdentitySvipSurfaceStart, IdentitySvipSurfaceMiddle, IdentitySvipSurfaceEnd)
        MemberTier.NONE -> if (identitySurface)
            listOf(Color.White, Color.White) else listOf(Color(0xFFF3F6FA), Color(0xFFF3F6FA))
    }
    val borderColor = when (tier) {
        MemberTier.VIP -> Color(0x99E7B85F)
        MemberTier.SVIP -> if (identitySurface) Color(0xAA9C8BEF) else if (variant == MemberSurfaceVariant.CENTER) Color(0x887F9FE8) else Color(0x66D4BE78)
        MemberTier.NONE -> Color(0xFFE3E8EF)
    }
    Box(
        modifier = modifier.clip(shape).drawWithContent {
            val w = size.width
            val h = size.height
            if (tier == MemberTier.SVIP) {
                val travel = -w * 0.7f + w * 1.4f * (0.5f - 0.5f * cos(phase))
                drawRect(
                    Brush.linearGradient(
                        colors = svipColors,
                        start = Offset(travel, h * 0.5f),
                        end = Offset(travel + w * 2.4f, h * 0.5f),
                        tileMode = androidx.compose.ui.graphics.TileMode.Repeated
                    )
                )
                val lp = nebulaLeft * (2f * Math.PI.toFloat())
                val rp = nebulaRight * (2f * Math.PI.toFloat())
                val left = Offset(w * (0.18f + 0.10f * sin(lp)), h * (0.30f + 0.08f * cos(lp)))
                val right = Offset(w * (0.82f + 0.08f * cos(rp)), h * (0.40f + 0.10f * sin(rp)))
                drawCircle(
                    Brush.radialGradient(
                        listOf(Color(0x667D9EFF), Color(0x337D9EFF), Color.Transparent),
                        left, w * 0.66f
                    ), radius = w * 0.66f, center = left
                )
                drawCircle(
                    Brush.radialGradient(
                        listOf(Color(0x668F5FCB), Color(0x33D65C9B), Color.Transparent),
                        right, w * 0.62f
                    ), radius = w * 0.62f, center = right
                )
                if (identitySurface) {
                    val cyan = Offset(w * (0.56f + 0.08f * sin(rp)), h * 0.92f)
                    drawCircle(
                        Brush.radialGradient(
                            listOf(Color(0x5571D8E8), Color(0x2271D8E8), Color.Transparent),
                            cyan, w * 0.48f
                        ), radius = w * 0.48f, center = cyan
                    )
                }
            } else {
                drawRect(Brush.linearGradient(backgroundColors, start = Offset(w, 0f), end = Offset(0f, h)))
                if (tier == MemberTier.VIP) {
                    val glow = Offset(w * 0.88f, h * 0.10f)
                    drawCircle(
                        Brush.radialGradient(
                            listOf(Color(0x55FFF0C9), Color(0x22FFD782), Color.Transparent),
                            glow, w * 0.62f
                        ), radius = w * 0.62f, center = glow
                    )
                    if (identitySurface) {
                        val sweepX = -w * 0.35f + w * 1.7f * phase
                        drawLine(
                            brush = Brush.linearGradient(
                                listOf(Color.Transparent, Color(0x22FFF0C9), Color(0x66FFF0C9), Color.Transparent),
                                start = Offset(sweepX, 0f), end = Offset(sweepX + w * 0.24f, h)
                            ),
                            start = Offset(sweepX, 0f),
                            end = Offset(sweepX + w * 0.24f, h),
                            strokeWidth = w * 0.16f
                        )
                    }
                }
            }

            // Custom crown watermark: drawn as vector geometry, not a generic system icon.
            if (identitySurface && tier != MemberTier.NONE) {
                val crownWidth = (w * 0.145f).coerceIn(34f, 52f)
                val crownHeight = crownWidth * 0.72f
                val left = w - crownWidth - 17f
                val top = 13f
                val crown = Path().apply {
                    moveTo(left + crownWidth * 0.08f, top + crownHeight * 0.20f)
                    lineTo(left + crownWidth * 0.30f, top + crownHeight * 0.48f)
                    lineTo(left + crownWidth * 0.43f, top + crownHeight * 0.08f)
                    lineTo(left + crownWidth * 0.62f, top + crownHeight * 0.47f)
                    lineTo(left + crownWidth * 0.91f, top + crownHeight * 0.16f)
                    lineTo(left + crownWidth * 0.80f, top + crownHeight * 0.82f)
                    lineTo(left + crownWidth * 0.18f, top + crownHeight * 0.82f)
                    close()
                }
                val crownBrush = if (tier == MemberTier.VIP) {
                    Brush.linearGradient(
                        listOf(Color(0xFFFFF0B8), Color(0xFFD99A35), Color(0xFFFFD978)),
                        start = Offset(left, top), end = Offset(left + crownWidth, top + crownHeight)
                    )
                } else {
                    Brush.linearGradient(
                        listOf(Color(0xFF8DEBFA), Color(0xFFB49BFF), Color(0xFFFF9BCB)),
                        start = Offset(left, top), end = Offset(left + crownWidth, top + crownHeight)
                    )
                }
                drawCircle(
                    Brush.radialGradient(
                        listOf(
                            if (tier == MemberTier.VIP) Color(0x44FFD77A) else Color(0x557E9EFF),
                            Color.Transparent
                        ), Offset(left + crownWidth * 0.52f, top + crownHeight * 0.48f), crownWidth * 0.95f
                    ),
                    radius = crownWidth * 0.95f,
                    center = Offset(left + crownWidth * 0.52f, top + crownHeight * 0.48f)
                )
                drawPath(crown, crownBrush)
                drawPath(
                    crown,
                    if (tier == MemberTier.VIP) Color(0x99FFF2C8) else Color(0x99E4D8FF),
                    style = Stroke(width = 1.25f, cap = StrokeCap.Round)
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.72f),
                    start = Offset(left + crownWidth * 0.22f, top + crownHeight * 0.66f),
                    end = Offset(left + crownWidth * 0.76f, top + crownHeight * 0.66f),
                    strokeWidth = 1.1f,
                    cap = StrokeCap.Round
                )
                listOf(0.30f, 0.43f, 0.62f, 0.91f).forEach { x ->
                    drawCircle(
                        color = Color.White.copy(alpha = 0.88f),
                        radius = 1.5f,
                        center = Offset(left + crownWidth * x, top + crownHeight * if (x == 0.43f) 0.08f else if (x == 0.62f) 0.47f else if (x == 0.91f) 0.16f else 0.48f)
                    )
                }
            }
            drawContent()
            if (identitySurface && tier != MemberTier.NONE) {
                drawRoundRect(
                    color = if (tier == MemberTier.VIP) Color(0x33FFF0C9) else Color(0x449CB9FF),
                    topLeft = Offset(1.5f, 1.5f),
                    size = androidx.compose.ui.geometry.Size(w - 3f, h - 3f),
                    cornerRadius = CornerRadius(cornerRadius.toPx() - 1f),
                    style = Stroke(width = 0.8f)
                )
            }
        }.border(
            width = if (tier == MemberTier.NONE && identitySurface) 0.dp else 1.dp,
            color = borderColor, shape = shape
        )
    ) {
        Box(Modifier.padding(contentPadding)) { content() }
    }
}
