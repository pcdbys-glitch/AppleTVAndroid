package cc.ysmao.appletv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val IdentityVipName = Color(0xFFFFE9B8)
private val IdentityVipSubtitle = Color(0xFFD9BC8A)
private val IdentityVipFooter = Color(0xFFE8CD9A)
private val IdentityVipBadgeBackground = Color(0x2EFFDDA0)
private val IdentityVipBadgeBorder = Color(0x59FFD782)
private val IdentityVipBadgeText = Color(0xFFFFD98C)
private val IdentitySvipName = Color(0xFFF2F6FF)
private val IdentitySvipSubtitle = Color(0xFFC2D3E8)
private val IdentitySvipFooter = Color(0xFFC9D8EE)
private val IdentitySvipBadgeBackground = Color(0x29D4BE78)
private val IdentitySvipBadgeBorder = Color(0x66D4BE78)
private val IdentitySvipBadgeText = Color(0xFFE8D49A)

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
