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

/**
 * Visual membership tier only. This never changes playback permissions or backend membership data.
 *
 * experience -> VIP (gold)
 * paid isVip -> SVIP (deep space blue)
 */
enum class MemberTier { NONE, VIP, SVIP }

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

/**
 * Shared visual surface for the profile membership row and account-security identity card.
 * The caller owns its content and dimensions; this component only paints the tier-specific skin.
 */
@Composable
fun MemberTierSurface(
    tier: MemberTier,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 18.dp,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "member-tier-surface")
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(if (tier == MemberTier.SVIP) 5200 else 6200, easing = LinearEasing)),
        label = "member-tier-sweep"
    )
    val shape = RoundedCornerShape(cornerRadius)
    val backgroundColors = when (tier) {
        MemberTier.SVIP -> listOf(Color(0xFF101C3C), Color(0xFF233D79), Color(0xFF426BC0), Color(0xFF83A9E9), Color(0xFF142B49))
        MemberTier.VIP -> listOf(Color(0xFF1B1207), Color(0xFF51320D), Color(0xFF211505))
        MemberTier.NONE -> listOf(Color(0xFFF3F6FA), Color(0xFFF3F6FA))
    }
    val borderColors = when (tier) {
        MemberTier.SVIP -> listOf(Color(0xFFD4E2F8), Color(0xFF548FCB), Color(0xFFA3C9EB), Color(0xFF245B9A))
        MemberTier.VIP -> listOf(Color(0xFFFFE9A7), Color(0xFFB97819), Color(0xFFFFD76B))
        MemberTier.NONE -> listOf(Color(0xFFE3E8EF), Color(0xFFE3E8EF))
    }
    val accent = if (tier == MemberTier.SVIP) Color(0xFFD4E2F8) else Color(0xFFFFD36E)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(backgroundColors))
            .drawWithContent {
                if (tier == MemberTier.VIP) {
                    val glowCenter = Offset(size.width * 0.82f, size.height * 0.12f)
                    drawCircle(
                        Brush.radialGradient(
                            listOf(Color(0x44D39A31), Color.Transparent),
                            center = glowCenter,
                            radius = size.width * 0.72f
                        ),
                        radius = size.width * 0.72f,
                        center = glowCenter
                    )
                }
                drawContent()
                if (tier != MemberTier.NONE) {
                    val x = -size.width * 0.45f + size.width * 1.9f * sweep
                    drawRect(
                        Brush.linearGradient(
                            listOf(
                                Color.Transparent,
                                accent.copy(alpha = if (tier == MemberTier.SVIP) 0.18f else 0.20f),
                                Color.White.copy(alpha = if (tier == MemberTier.SVIP) 0.24f else 0.30f),
                                Color.Transparent
                            ),
                            Offset(x, 0f),
                            Offset(x + size.width * 0.24f, size.height)
                        ),
                        size = size
                    )
                    if (tier == MemberTier.VIP) {
                        val glintX = -size.width * 0.7f + size.width * 2.2f * sweep
                        drawRect(
                            Brush.linearGradient(
                                listOf(Color.Transparent, Color(0x66FFF0B8), Color.Transparent),
                                Offset(glintX, size.height * 0.15f),
                                Offset(glintX + size.width * 0.10f, size.height * 0.85f)
                            ),
                            size = size
                        )
                    }
                }
            }
            .border(if (tier == MemberTier.NONE) 1.dp else 1.4.dp, Brush.linearGradient(borderColors), shape)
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
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 15.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}
