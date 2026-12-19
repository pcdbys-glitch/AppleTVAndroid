package cc.ysmao.appletv

import android.content.Context
import android.media.AudioManager
import android.app.DownloadManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.content.pm.ActivityInfo
import android.view.View
import android.view.WindowManager
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Popup
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.C
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt


private val ModernBg = Color(0xFFF6F7F9)
private val ModernAccent = Color(0xFF2878D0)
private val ModernMuted = Color(0xFF687383)

@Composable
private fun formatEpochDate(epochSeconds: Long): String =
    java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
        .format(java.util.Date(epochSeconds * 1000L))


@Composable
internal fun ModernMemberCenterPage(scrollState: androidx.compose.foundation.ScrollState, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("cms_session", Context.MODE_PRIVATE) }
    val user = prefs.getString("username", "").orEmpty()
    val memberPrefs = remember(context) { context.getSharedPreferences("member_cache", Context.MODE_PRIVATE) }
    var memberVip by remember { mutableStateOf(memberPrefs.getBoolean("vip_$user", false)) }
    var memberGroup by remember { mutableStateOf(memberPrefs.getString("group_$user", "").orEmpty()) }
    var memberType by remember { mutableStateOf(memberPrefs.getString("type_$user", "").orEmpty()) }
    var memberExpires by remember { mutableLongStateOf(memberPrefs.getLong("expires_$user", 0L)) }
    var memberVipExpires by remember { mutableLongStateOf(memberPrefs.getLong("vip_expires_$user", 0L)) }
    var memberExperienceExpires by remember { mutableLongStateOf(memberPrefs.getLong("experience_expires_$user", 0L)) }
    var memberLoading by remember { mutableStateOf(true) }
    var cardCode by remember { mutableStateOf("") }
    var redeemMessage by remember { mutableStateOf("") }
    var redeemLoading by remember { mutableStateOf(false) }
    var records by remember { mutableStateOf<List<RedeemRecord>>(emptyList()) }
    val scope = rememberCoroutineScope()
    fun cacheMember() {
        memberPrefs.edit().putBoolean("vip_$user", memberVip).putString("group_$user", memberGroup)
            .putString("type_$user", memberType).putLong("expires_$user", memberExpires)
            .putLong("vip_expires_$user", memberVipExpires).putLong("experience_expires_$user", memberExperienceExpires)
            .putLong("sync_$user", System.currentTimeMillis()).apply()
    }
    LaunchedEffect(Unit) {
        memberLoading = true
        val member = StartupDataCache.loadMemberInfo(context, user)
        if (member != null) {
            memberVip = member.isVip
            memberGroup = member.groupName
            memberType = member.memberType
            memberExpires = member.expiresAt
            memberVipExpires = member.vipExpiresAt
            memberExperienceExpires = member.experienceExpiresAt
            cacheMember()
        }
        runCatching { CmsClient.api.redeemHistory() }.onSuccess { records = it.data }
        memberLoading = false
    }
    Column(
        Modifier.fillMaxSize().background(ModernBg).verticalScroll(scrollState).padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "返回", tint = Color(0xFF20242B)) }
            Text("会员中心", color = Color(0xFF20242B), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        val isExperienceMember = memberType == "experience"
        val hasPremiumMembership = memberVip || isExperienceMember
        MemberTierSurface(
            tier = resolveMemberTier(memberType, memberVip),
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 22.dp,
            contentPadding = PaddingValues(18.dp),
            variant = MemberSurfaceVariant.CENTER
        ) {
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                if (hasPremiumMembership) {
                    Box(Modifier.size(68.dp), contentAlignment = Alignment.Center) {
                        MemberAppIconAvatar(
                            isVip = true,
                            isSvip = !isExperienceMember,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(when {
                        memberLoading -> "正在同步"
                        memberType == "experience" -> "VIP会员"
                        memberVip -> "SVIP会员"
                        memberType == "expired" -> "会员已过期"
                        else -> "普通用户"
                    }, color = Color.White, fontWeight = FontWeight.Black, style = MaterialTheme.typography.headlineSmall)
                    if (hasPremiumMembership) Text(if (isExperienceMember) "ROYAL GOLD  ·  PREMIUM" else "COSMIC  ·  ELITE",
                        color = if (isExperienceMember) Color(0xFFFFD77D) else Color(0xFFB9C9F5),
                        style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }
            Text(when {
                memberLoading -> "正在获取会员信息"
                memberType == "experience" -> "VIP 会员权益已生效"
                memberVip -> "SVIP 高级会员权益已生效"
                memberType == "expired" -> "会员已过期"
                else -> "普通用户 · 兑换卡密后可开通会员"
            }, color = Color(0xFFEAF1FF), style = MaterialTheme.typography.bodySmall)
            if (memberType == "vip" && memberVipExpires > 0L) Text("SVIP 有效期至 " + formatEpochDate(memberVipExpires), color = Color(0xFFB9C9F5), style = MaterialTheme.typography.bodySmall)
            if (memberType == "experience" && memberExperienceExpires > 0L) Text("VIP 有效期至 " + formatEpochDate(memberExperienceExpires), color = Color(0xFFE7C77F), style = MaterialTheme.typography.bodySmall)
            }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("卡密兑换", color = Color(0xFF202B39), fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = cardCode,
                onValueChange = { cardCode = it.uppercase() },
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.titleMedium.copy(
                    color = Color(0xFF17243A),
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp
                ),
                label = {
                    Text("会员卡密 / VIP 体验卡密", color = Color(0xFF52647B), fontWeight = FontWeight.Medium)
                },
                placeholder = { Text("请输入卡密", color = Color(0xFF9AA6B5)) },
                leadingIcon = {
                    Icon(Icons.Default.Key, contentDescription = null, tint = Color(0xFF5279D8))
                },
                trailingIcon = {
                    if (cardCode.isNotEmpty()) {
                        IconButton(onClick = { cardCode = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "清空卡密", tint = Color(0xFF7B8798))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color(0xFF17243A),
                    unfocusedTextColor = Color(0xFF17243A),
                    cursorColor = Color(0xFF5279D8),
                    focusedBorderColor = Color(0xFF5279D8),
                    unfocusedBorderColor = Color(0xFFD8E0EA),
                    focusedLabelColor = Color(0xFF5279D8),
                    unfocusedLabelColor = Color(0xFF718096),
                    focusedContainerColor = Color(0xFFF9FBFF),
                    unfocusedContainerColor = Color(0xFFF9FBFF)
                )
            )
            Button(onClick = {
                if (cardCode.isBlank()) redeemMessage = "请先输入卡密" else {
                    redeemLoading = true
                    scope.launch {
                        runCatching { CmsClient.api.redeemCard(cardCode.trim()) }.onSuccess { response ->
                            val body = response.body()
                            if (response.isSuccessful && body?.code == 1) {
                                redeemMessage = body.msg ?: "兑换成功"
                                cardCode = ""
                                runCatching { StartupDataCache.loadMemberInfo(context, user, force = true) }.onSuccess { member ->
                                    if (member != null) {
                                        memberVip = member.isVip
                                        memberGroup = member.groupName
                                        memberType = member.memberType
                                        memberExpires = member.expiresAt
                                        memberVipExpires = member.vipExpiresAt
                                        memberExperienceExpires = member.experienceExpiresAt
                                        cacheMember()
                                    }
                                }
                                runCatching { CmsClient.api.redeemHistory() }.onSuccess { records = it.data }
                            } else redeemMessage = body?.msg ?: "兑换失败"
                        }.onFailure { redeemMessage = it.message ?: "网络请求失败" }
                        redeemLoading = false
                    }
                }
            }, modifier = Modifier.fillMaxWidth().height(48.dp), enabled = !redeemLoading, shape = RoundedCornerShape(12.dp)) {
                if (redeemLoading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("立即兑换")
            }
            if (redeemMessage.isNotBlank()) Text(redeemMessage, color = ModernAccent, style = MaterialTheme.typography.bodySmall)
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("兑换记录", color = Color(0xFF202B39), fontWeight = FontWeight.Bold)
            if (records.isEmpty()) Text(if (memberLoading) "正在读取" else "暂无兑换记录", color = ModernMuted, style = MaterialTheme.typography.bodySmall)
            records.take(8).forEach { record ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text((if (record.cardType == "experience") "VIP 体验卡" else "SVIP 卡") + " · " + record.days + " 天", color = Color(0xFF34465C), style = MaterialTheme.typography.bodySmall)
                    Text(formatEpochDate(record.createdAt), color = ModernMuted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}
