package cc.ysmao.appletv

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Canvas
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
    // Member APIs normally return Unix seconds. Be defensive if an older cache or
    // server response supplies milliseconds, or an invalid/out-of-range timestamp.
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
    val cardShape = RoundedCornerShape(18.dp)
    val gold = Color(0xFFFFD98A)
    val svipText = Color(0xFFF2E8FF)

    Box(
        modifier.fillMaxWidth().aspectRatio(1.63f)
            .clip(cardShape)
            .border(1.dp, if (svip) Color(0xAA9E83FF) else Color(0xAADDBB70), cardShape)
    ) {
        Image(
            painter = painterResource(if (svip) R.drawable.member_svip_bg else R.drawable.member_vip_bg),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.matchParentSize()
        )
        // A restrained translucent wash keeps the foreground legible without hiding the artwork.
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(
                    listOf(Color(0x22101835), Color(0x080B1530), Color(0x30101835))
                )
            )
        )
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(0.50f).fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 14.dp, end = 92.dp, top = 13.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MemberAppIconAvatar(
                        isVip = avatarEnabled,
                        isSvip = avatarEnabled && svip,
                        modifier = Modifier.size(66.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(if (email.isNullOrBlank()) 7.dp else 4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                displayName,
                                color = Color.White,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            nicknameAction?.invoke()
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.Person, null, tint = Color(0xFFD8E1F5), modifier = Modifier.size(16.dp))
                            Text("账号：$username", color = Color(0xFFF0F3FA), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (!email.isNullOrBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.Mail, null, tint = Color(0xFFD8E1F5), modifier = Modifier.size(16.dp))
                                Text("邮箱：$email", color = Color(0xFFF0F3FA), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                Row(
                    Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 12.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(
                            Brush.horizontalGradient(
                                if (svip) listOf(Color(0xFF73DFFF), Color(0xFFB78BFF), Color(0xFFF18BDF))
                                else listOf(Color(0xFFFFE7A0), Color(0xFFFFC34E), Color(0xFFFFE7A0))
                            )
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.68f), RoundedCornerShape(28.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    PremiumCrownIcon(if (svip) Color(0xFF1A2358) else Color(0xFF4B2C0A), Modifier.size(19.dp))
                    Text(if (svip) "SVIP" else "VIP", color = if (svip) Color(0xFF17204B) else Color(0xFF4B2C0A), fontSize = 17.sp, fontWeight = FontWeight.Black)
                }
            }

            Row(
                Modifier.weight(0.30f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Icon(Icons.Default.CalendarMonth, null, tint = Color(0xFFE1E8F7), modifier = Modifier.size(18.dp))
                        Text("到期时间", color = Color(0xFFF0F3FA), fontSize = 13.sp)
                    }
                    Text(expiry, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 25.dp), maxLines = 1)
                }
                Box(Modifier.width(1.dp).height(42.dp).background(Color.White.copy(alpha = 0.48f)))
                Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Icon(Icons.Default.AccessTime, null, tint = Color(0xFFE1E8F7), modifier = Modifier.size(18.dp))
                        Text("剩余天数", color = Color(0xFFF0F3FA), fontSize = 13.sp)
                    }
                    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(start = 25.dp)) {
                        Text(remainingDays?.toString() ?: "—", color = Color(0xFFFFE36F), fontSize = 23.sp, fontWeight = FontWeight.Black)
                        Text(" 天", color = Color(0xFFFFE8A5), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Row(
                Modifier.weight(0.20f).fillMaxWidth()
                    .background(if (svip) Brush.horizontalGradient(listOf(Color(0xDD241744), Color(0xDD27245D), Color(0xDD17365F))) else Brush.horizontalGradient(listOf(Color(0xDD29252A), Color(0xDD2A2930), Color(0xDD29252A))))
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("YSMao", color = gold, fontSize = 19.sp, fontWeight = FontWeight.Black)
                Box(Modifier.padding(horizontal = 14.dp).width(1.dp).height(28.dp).background(Color(0xB8F4D68A)))
                Text(
                    if (svip) "◆  SVIP 专属特权 · 畅享极致体验" else "◆  尊享会员特权 · 畅享高清影视",
                    color = if (svip) svipText else Color(0xFFFFE3A3),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PremiumCrownIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val crown = Path().apply {
            moveTo(w * 0.08f, h * 0.30f)
            lineTo(w * 0.27f, h * 0.49f)
            lineTo(w * 0.39f, h * 0.12f)
            lineTo(w * 0.53f, h * 0.48f)
            lineTo(w * 0.72f, h * 0.10f)
            lineTo(w * 0.82f, h * 0.48f)
            lineTo(w * 0.98f, h * 0.29f)
            lineTo(w * 0.87f, h * 0.86f)
            lineTo(w * 0.17f, h * 0.86f)
            close()
        }
        drawPath(crown, color)
        drawRect(color, androidx.compose.ui.geometry.Offset(w * 0.17f, h * 0.83f), androidx.compose.ui.geometry.Size(w * 0.70f, h * 0.10f))
        drawCircle(color, h * 0.07f, androidx.compose.ui.geometry.Offset(w * 0.08f, h * 0.30f))
        drawCircle(color, h * 0.07f, androidx.compose.ui.geometry.Offset(w * 0.39f, h * 0.12f))
        drawCircle(color, h * 0.07f, androidx.compose.ui.geometry.Offset(w * 0.72f, h * 0.10f))
        drawCircle(color, h * 0.07f, androidx.compose.ui.geometry.Offset(w * 0.98f, h * 0.29f))
    }
}
