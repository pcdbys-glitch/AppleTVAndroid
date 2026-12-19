package cc.ysmao.appletv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

internal val IdentityVipName = Color(0xFFFFE9B8)
internal val IdentityVipSubtitle = Color(0xFFD9BC8A)
internal val IdentityVipFooter = Color(0xFFE8CD9A)
internal val IdentityVipBadgeBackground = Color(0x2EFFDDA0)
internal val IdentityVipBadgeBorder = Color(0x59FFD782)
internal val IdentityVipBadgeText = Color(0xFFFFD98C)
internal val IdentitySvipName = Color(0xFFF2F6FF)
internal val IdentitySvipSubtitle = Color(0xFFC2D3E8)
internal val IdentitySvipFooter = Color(0xFFC9D8EE)
internal val IdentitySvipBadgeBackground = Color(0x29D4BE78)
internal val IdentitySvipBadgeBorder = Color(0x66D4BE78)
internal val IdentitySvipBadgeText = Color(0xFFE8D49A)

internal val IdentityVipSurfaceStart = Color(0xFF2A1E0D)
internal val IdentityVipSurfaceMiddle = Color(0xFF5A3A14)
internal val IdentityVipSurfaceEnd = Color(0xFF2C1E0B)
internal val IdentitySvipSurfaceStart = Color(0xFF0A1430)
internal val IdentitySvipSurfaceMiddle = Color(0xFF16305F)
internal val IdentitySvipSurfaceEnd = Color(0xFF0C1B3E)
internal val IdentityVipAvatarStart = Color(0xFFFFE8B8)
internal val IdentityVipAvatarMiddle = Color(0xFFD9A64F)
internal val IdentityVipAvatarEnd = Color(0xFF8A5A12)
internal val IdentitySvipAvatarStart = Color(0xFFDCE7FF)
internal val IdentitySvipAvatarMiddle = Color(0xFF9DBDE8)
internal val IdentitySvipAvatarEnd = Color(0xFF1E3E78)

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
