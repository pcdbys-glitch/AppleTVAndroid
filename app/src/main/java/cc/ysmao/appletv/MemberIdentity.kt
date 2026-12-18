package cc.ysmao.appletv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * Visual membership tier only. This never changes playback permissions or backend membership data.
 * experience -> VIP (gold); paid isVip -> SVIP (deep space blue).
 */
enum class MemberTier { NONE, VIP, SVIP }

enum class MemberSurfaceVariant { IDENTITY, BENEFIT, CENTER }

fun resolveMemberTier(
    memberType: String?,
    isVip: Boolean,
    isExperience: Boolean = false
): MemberTier {
    val type = memberType.orEmpty().trim().lowercase()
    return when {
        type == "expired" -> MemberTier.NONE
        isExperience || type == "experience" -> MemberTier.VIP
        isVip -> MemberTier.SVIP
        else -> MemberTier.NONE
    }
}

/** A shared tier skin. SVIP uses a genuinely moving, repeated multicolor gradient, not a passing light strip. */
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
        initialValue = 0f,
        targetValue = if (tier == MemberTier.SVIP) 1f else 0f,
        animationSpec = infiniteRepeatable(
            tween(
                when (variant) {
                    MemberSurfaceVariant.IDENTITY -> 18000
                    MemberSurfaceVariant.BENEFIT -> 12500
                    MemberSurfaceVariant.CENTER -> 9500
                },
                easing = LinearEasing
            )
        ),
        label = "member-tier-gradient-flow"
    )
    val vipSweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = if (tier == MemberTier.VIP) 1f else 0f,
        animationSpec = infiniteRepeatable(tween(6200, easing = LinearEasing)),
        label = "vip-gold-sweep"
    )
    val shape = RoundedCornerShape(cornerRadius)
    val svipColors = listOf(
        Color(0xFF0B1532), // midnight
        Color(0xFF172D61), // deep navy
        Color(0xFF315BA8), // royal blue
        Color(0xFF6394D8), // electric blue
        Color(0xFF9ABCEB), // glacier
        Color(0xFF426DB8),
        Color(0xFF172D61),
        Color(0xFF0B1532)
    )
    val backgroundColors = when (tier) {
        MemberTier.SVIP -> svipColors
        MemberTier.VIP -> listOf(Color(0xFF1B1207), Color(0xFF51320D), Color(0xFF211505))
        MemberTier.NONE -> if (variant == MemberSurfaceVariant.IDENTITY) listOf(Color.White, Color.White) else listOf(Color(0xFFF3F6FA), Color(0xFFF3F6FA))
    }
    val borderColors = when (tier) {
        MemberTier.SVIP -> listOf(
            Color(0xFFBBD8FF), Color(0xFF4D83D0), Color(0xFFE1EDFF),
            Color(0xFF679BD9), Color(0xFFBBD8FF)
        )
        MemberTier.VIP -> listOf(Color(0xFFFFE9A7), Color(0xFFB97819), Color(0xFFFFD76B))
        MemberTier.NONE -> listOf(Color(0xFFE3E8EF), Color(0xFFE3E8EF))
    }
    val accent = if (tier == MemberTier.SVIP) Color(0xFFD4E5FF) else Color(0xFFFFD36E)

    Box(
        modifier = modifier
            .clip(shape)
            .drawWithContent {
                val w = size.width
                val h = size.height
                if (tier == MemberTier.SVIP) {
                    // The full color field travels sideways and repeats as a mirrored spectrum.
                    // This changes the actual background colors over time; it is not a sweep overlay.
                    val travel = -w * 1.35f + w * 2.7f * phase
                    drawRect(
                        Brush.linearGradient(
                            colors = svipColors,
                            start = Offset(travel, 0f),
                            end = Offset(travel + w * 2.7f, h),
                            tileMode = androidx.compose.ui.graphics.TileMode.Mirror
                        )
                    )
                    // Slow, broad nebula blooms drift independently across the card.
                    val p = phase * (2f * Math.PI.toFloat())
                    val left = Offset(w * (0.18f + 0.10f * sin(p)), h * (0.18f + 0.10f * cos(p)))
                    val right = Offset(w * (0.82f + 0.08f * cos(p * 0.72f)), h * (0.42f + 0.13f * sin(p * 0.72f)))
                    val lower = Offset(w * (0.48f + 0.12f * sin(p * 0.48f)), h * (0.98f + 0.08f * cos(p * 0.48f)))
                    drawCircle(
                        Brush.radialGradient(listOf(Color(0x665F9DEB), Color(0x225A8FD8), Color.Transparent), left, w * 0.72f),
                        radius = w * 0.72f, center = left
                    )
                    drawCircle(
                        Brush.radialGradient(listOf(Color(0x554A78D0), Color(0x224B72C5), Color.Transparent), right, w * 0.78f),
                        radius = w * 0.78f, center = right
                    )
                    drawCircle(
                        Brush.radialGradient(listOf(Color(0x443B65B5), Color.Transparent), lower, w * 0.82f),
                        radius = w * 0.82f, center = lower
                    )
                } else {
                    drawRect(Brush.linearGradient(backgroundColors))
                    if (tier == MemberTier.VIP) {
                        val glowCenter = Offset(w * 0.82f, h * 0.12f)
                        drawCircle(
                            Brush.radialGradient(listOf(Color(0x44D39A31), Color.Transparent), glowCenter, w * 0.72f),
                            radius = w * 0.72f, center = glowCenter
                        )
                    }
                }
                drawContent()
                // VIP retains its recognizable gold sweep. SVIP deliberately has no sweep strip.
                if (tier == MemberTier.VIP) {
                    val x = -w * 0.45f + w * 1.9f * vipSweep
                    drawRect(
                        Brush.linearGradient(
                            listOf(Color.Transparent, accent.copy(alpha = 0.20f), Color.White.copy(alpha = 0.30f), Color.Transparent),
                            Offset(x, 0f), Offset(x + w * 0.24f, h)
                        )
                    )
                }
            }
            .border(
                if (tier == MemberTier.NONE && variant == MemberSurfaceVariant.IDENTITY) 0.dp else if (tier == MemberTier.NONE) 1.dp else if (tier == MemberTier.SVIP && variant == MemberSurfaceVariant.CENTER) 1.8.dp else 1.4.dp,
                Brush.linearGradient(borderColors),
                shape
            )
    ) {
        Box(Modifier.padding(contentPadding)) {
            content()
        }
    }
}

@Composable
fun PremiumIdentityPanel(
    tier: MemberTier,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    MemberTierSurface(
        tier = tier,
        modifier = modifier,
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 15.dp),
        variant = MemberSurfaceVariant.IDENTITY
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}
