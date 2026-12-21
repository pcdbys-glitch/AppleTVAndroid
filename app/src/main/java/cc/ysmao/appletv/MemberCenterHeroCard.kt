package cc.ysmao.appletv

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
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun MemberCenterHeroCard(
    username: String,
    tier: MemberTier,
    hasPremiumMembership: Boolean,
    isExperienceMember: Boolean,
    expiryEpochSeconds: Long
) {
    val isSvip = tier == MemberTier.SVIP
    val titleColor = when (tier) {
        MemberTier.VIP -> IdentityVipName
        MemberTier.SVIP -> IdentitySvipName
        MemberTier.NONE -> Color(0xFF1D2735)
    }
    val secondaryColor = when (tier) {
        MemberTier.VIP -> IdentityVipSubtitle
        MemberTier.SVIP -> IdentitySvipSubtitle
        MemberTier.NONE -> Color(0xFF687383)
    }
    val accentColor = when (tier) {
        MemberTier.VIP -> Color(0xFFFFD98C)
        MemberTier.SVIP -> Color(0xFFBFD6FF)
        MemberTier.NONE -> Color(0xFF2878D0)
    }
    val expiryLabel = if (expiryEpochSeconds > 0L) {
        "有效期至 " + SimpleDateFormat("yyyy.MM.dd", Locale.getDefault())
            .format(Date(expiryEpochSeconds * 1000L))
    } else if (hasPremiumMembership) "会员权益已生效" else "开通会员，解锁专属权益"

    MemberTierSurface(
        tier = tier,
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp),
        variant = MemberSurfaceVariant.CENTER
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (hasPremiumMembership) {
                    MemberAppIconAvatar(isVip = true, isSvip = !isExperienceMember, modifier = Modifier.size(58.dp))
                } else {
                    Box(
                        Modifier.size(58.dp).clip(RoundedCornerShape(19.dp))
                            .background(Color(0xFFE7F0FA)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(username.take(1).ifBlank { "Y" }, color = Color(0xFF2878D0),
                            fontSize = 23.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(
                        username.ifBlank { "普通用户" },
                        color = titleColor,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        if (hasPremiumMembership) "尊享专属会员权益" else "升级会员，畅享更多精彩内容",
                        color = secondaryColor,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (hasPremiumMembership) {
                    Row(
                        Modifier.clip(CircleShape)
                            .background(if (isSvip) IdentitySvipBadgeBackground else IdentityVipBadgeBackground)
                            .border(1.dp, if (isSvip) IdentitySvipBadgeBorder else IdentityVipBadgeBorder, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            if (isSvip) Icons.Default.WorkspacePremium else Icons.Default.Star,
                            contentDescription = null,
                            tint = if (isSvip) IdentitySvipBadgeText else IdentityVipBadgeText,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(if (isSvip) "SVIP" else "VIP",
                            color = if (isSvip) IdentitySvipBadgeText else IdentityVipBadgeText,
                            fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(
                if (tier == MemberTier.NONE) Color(0x338A9AAF)
                else if (isSvip) Color(0x557DA9E8) else Color(0x55E9C477)
            ))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(if (hasPremiumMembership) "MEMBERSHIP STATUS" else "MEMBERSHIP",
                        color = secondaryColor.copy(alpha = 0.82f), fontSize = 9.sp,
                        fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
                    Text(expiryLabel, color = titleColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("Y S M A O", color = accentColor, fontSize = 10.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            }
        }
    }
}
