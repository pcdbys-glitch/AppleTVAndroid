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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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

private val TierVipStart = Color(0xFF2A1E0D)
private val TierVipMiddle = Color(0xFF5A3A14)
private val TierVipEnd = Color(0xFF2C1E0B)
private val TierSvipStart = Color(0xFF0A1430)
private val TierSvipMiddle = Color(0xFF16305F)
private val TierSvipEnd = Color(0xFF0C1B3E)
private val TierChampagne = Color(0xFFD4BE78)
private val TierNeutral = Color(0xFFE3E8EF)

@Composable
fun MemberTierSurface(
    tier: MemberTier,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    variant: MemberSurfaceVariant = MemberSurfaceVariant.BENEFIT,
    content: @Composable () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "member-tier-surface")
    val phase by transition.animateFloat(
        initialValue = 0f, targetValue = if (tier == MemberTier.SVIP) 1f else 0f,
        animationSpec = infiniteRepeatable(tween(14000, easing = LinearEasing)),
        label = "svip-background-flow"
    )
    val nebulaLeft by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(10000, easing = LinearEasing)),
        label = "svip-left-nebula"
    )
    val nebulaRight by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(12000, easing = LinearEasing)),
        label = "svip-right-nebula"
    )
    val shape = RoundedCornerShape(cornerRadius)
    val svipColors = listOf(
        Color(0xFF0B1532), Color(0xFF172D61), Color(0xFF315BA8),
        Color(0xFF1E3E78), Color(0xFF172D61), Color(0xFF0B1532)
    )
    val backgroundColors = when (tier) {
        MemberTier.VIP -> listOf(TierVipStart, TierVipMiddle, TierVipEnd)
        MemberTier.SVIP -> listOf(TierSvipStart, TierSvipMiddle, TierSvipEnd)
        MemberTier.NONE -> if (variant == MemberSurfaceVariant.IDENTITY)
            listOf(Color.White, Color.White) else listOf(Color(0xFFF3F6FA), Color(0xFFF3F6FA))
    }
    val borderColor = when (tier) {
        MemberTier.VIP -> Color(0x59FFD782)
        MemberTier.SVIP -> Color(0x66D4BE78)
        MemberTier.NONE -> TierNeutral
    }
    Box(
        modifier = modifier.clip(shape).drawWithContent {
            val w = size.width
            val h = size.height
            if (tier == MemberTier.SVIP) {
                val travel = -w * 1.4f + w * 2.8f * phase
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
                    Brush.radialGradient(listOf(Color(0x5278A0EB), Color(0x2278A0EB), Color.Transparent), left, w * 0.62f),
                    radius = w * 0.62f, center = left
                )
                drawCircle(
                    Brush.radialGradient(listOf(Color(0x29D4BE78), Color(0x16D4BE78), Color.Transparent), right, w * 0.60f),
                    radius = w * 0.60f, center = right
                )
            } else {
                drawRect(Brush.linearGradient(backgroundColors, start = Offset(w, 0f), end = Offset(0f, h)))
                if (tier == MemberTier.VIP) {
                    val glow = Offset(w * 0.88f, h * 0.10f)
                    drawCircle(
                        Brush.radialGradient(
                            listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.065f), Color.Transparent),
                            glow, w * 0.58f
                        ), radius = w * 0.58f, center = glow
                    )
                }
            }
            drawContent()
        }.border(
            width = if (tier == MemberTier.NONE && variant == MemberSurfaceVariant.IDENTITY) 0.dp else 1.dp,
            color = borderColor, shape = shape
        )
    ) {
        Box(Modifier.padding(contentPadding)) { content() }
    }
}
