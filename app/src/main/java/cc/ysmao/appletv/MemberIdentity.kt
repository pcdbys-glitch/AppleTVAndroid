package cc.ysmao.appletv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable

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
