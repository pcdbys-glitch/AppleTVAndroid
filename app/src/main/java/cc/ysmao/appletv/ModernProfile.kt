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
import androidx.core.content.ContextCompat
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
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.ui.platform.LocalConfiguration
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
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun ModernProfile(
    scrollState: androidx.compose.foundation.ScrollState,
    onResumeHistory: (WatchHistoryEntry) -> Unit,
    onHistory: () -> Unit,
    onFavorites: () -> Unit,
    onDownloads: () -> Unit,
    onSettings: () -> Unit,
    onCache: () -> Unit,
    onAnnouncements: () -> Unit,
    onMember: () -> Unit,
    onAbout: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("cms_session", Context.MODE_PRIVATE) }
    val favoritePrefs = remember(context) { context.getSharedPreferences("favorites", Context.MODE_PRIVATE) }
    var user by remember(context) { mutableStateOf(prefs.getString("username", "").orEmpty()) }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "username") user = prefs.getString("username", "").orEmpty()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val memberPrefs = remember(context, user) { context.getSharedPreferences("member_cache", Context.MODE_PRIVATE) }
    var memberVip by remember(user) { mutableStateOf(memberPrefs.getBoolean("vip_$user", false)) }
    var memberGroup by remember(user) { mutableStateOf(memberPrefs.getString("group_$user", "").orEmpty()) }
    var memberType by remember(user) { mutableStateOf(memberPrefs.getString("type_$user", "vip").orEmpty()) }
    var memberVipExpires by remember(user) { mutableLongStateOf(memberPrefs.getLong("vip_expires_$user", 0L)) }
    var memberExperienceExpires by remember(user) { mutableLongStateOf(memberPrefs.getLong("experience_expires_$user", 0L)) }
    var memberUserId by remember(user) { mutableIntStateOf(0) }
    var memberLoading by remember(user) { mutableStateOf(false) }
    var noticeCount by remember { mutableIntStateOf(0) }
    val devicePrefs = remember(context) { context.getSharedPreferences("app_device", Context.MODE_PRIVATE) }
    val deviceKey = remember(context) {
        devicePrefs.getString("device_key", null) ?: run {
            val androidId = android.provider.Settings.Secure.getString(context.contentResolver, android.provider.Settings.Secure.ANDROID_ID).orEmpty()
            val source = if (androidId.isNotBlank()) androidId + ":" + context.packageName else java.util.UUID.randomUUID().toString()
            val digest = java.security.MessageDigest.getInstance("SHA-256").digest(source.toByteArray())
            val stableKey = digest.joinToString("") { byte -> "%02x".format(byte) }
            devicePrefs.edit().putString("device_key", stableKey).apply()
            stableKey
        }
    }
    var emailRegister by remember { mutableStateOf(true) }
    var appConfig by remember { mutableStateOf<AppConfigData?>(null) }
    LaunchedEffect(Unit) {
        appConfig = StartupDataCache.loadAppConfig(context)
        appConfig?.let {
            emailRegister = it.registrationEmailEnabled == 1 && it.cmsEmailRegistration == 1 && it.cmsPhoneRegistration != 1
        }
    }
    LaunchedEffect(user) {
        noticeCount = StartupDataCache.loadAnnouncements(context).size
        if (user.isNotBlank()) {
            memberLoading = true
            val memberData = StartupDataCache.loadMemberInfo(context, user)
            if (memberData == null && StartupDataCache.isSessionExpired(context)) {
                SecureSessionStore.remove(context, "session_token", "cookies")
                prefs.edit().remove("username").remove("nickname").apply()
                StartupDataCache.clearMemberInfo(context)
                user = ""
                memberVip = false
                memberGroup = ""
                memberType = "none"
                memberVipExpires = 0L
                memberExperienceExpires = 0L
                android.widget.Toast.makeText(context, "登录状态已失效，请重新登录", android.widget.Toast.LENGTH_LONG).show()
            } else if (memberData != null) {
                memberVip = memberData.isVip
                memberGroup = memberData.groupName.orEmpty()
                memberType = memberData.memberType
                memberVipExpires = memberData.vipExpiresAt
                memberExperienceExpires = memberData.experienceExpiresAt
                memberUserId = memberData.userId
                memberPrefs.edit().putBoolean("vip_$user", memberVip).putString("group_$user", memberGroup)
                    .putString("type_$user", memberType).putLong("expires_$user", memberData.expiresAt)
                    .putLong("vip_expires_$user", memberVipExpires).putLong("experience_expires_$user", memberExperienceExpires)
                    .putLong("sync_$user", System.currentTimeMillis()).apply()
            }
            memberLoading = false
        }
    }
    val historyCount = readWatchHistory(context).size
    val downloads = OfflineDownloads.entries
    val favoriteCount = favoritePrefs.all.values.count { it == true }
    var cardCode by remember { mutableStateOf("") }
    var redeemMessage by remember { mutableStateOf("") }
    var redeemLoading by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var emailCode by remember { mutableStateOf("") }
    var register by remember { mutableStateOf(false) }
    val registrationAvailable = appConfig?.let { config ->
        config.registrationEnabled == 1 &&
            config.cmsRegistrationOpen == 1 &&
            config.cmsUserStatus == 1 &&
            ((config.registrationEmailEnabled == 1 && config.cmsEmailRegistration == 1 && config.cmsPhoneRegistration != 1) ||
                config.registrationUsernameEnabled == 1)
    } == true
    LaunchedEffect(registrationAvailable, appConfig) {
        if (appConfig != null && !registrationAvailable) register = false
    }
    var forgotPassword by remember { mutableStateOf(false) }
    var resetAccount by remember { mutableStateOf("") }
    var resetCode by remember { mutableStateOf("") }
    var resetNewPassword by remember { mutableStateOf("") }
    var resetConfirmPassword by remember { mutableStateOf("") }
    var sendingResetCode by remember { mutableStateOf(false) }
    var resetCodeCooldown by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var sendingCode by remember { mutableStateOf(false) }
    var codeCooldown by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("") }
    var messageOk by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(codeCooldown) {
        if (codeCooldown > 0) {
            delay(1000)
            codeCooldown = (codeCooldown - 1).coerceAtLeast(0)
        }
    }
    LaunchedEffect(resetCodeCooldown) {
        if (resetCodeCooldown > 0) {
            delay(1000)
            resetCodeCooldown = (resetCodeCooldown - 1).coerceAtLeast(0)
        }
    }
    LaunchedEffect(message) {
        if (message.isNotBlank()) {
            delay(3200)
            message = ""
            messageOk = false
        }
    }
    if (user.isNotBlank()) {
    val memberTier = resolveMemberTier(memberType, memberVip)
    val watchHistory = readWatchHistory(context)
    val recentWatch = watchHistory.firstOrNull()
    val recentProgress = recentWatch?.let {
        context.getSharedPreferences("play_progress", Context.MODE_PRIVATE).getLong("progress_" + it.url, 0L)
    } ?: 0L
    Column(
        Modifier.fillMaxSize().background(Color(0xFFF6F7F9))
            .verticalScroll(scrollState).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("我的", color = Color(0xFF17202D), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
        if (memberTier != MemberTier.NONE) {
            val vipAvatarStyleEnabled = (appConfig?.vipAvatarEnabled ?: 1) == 1
            val displayName = prefs.getString("nickname", "").orEmpty().ifBlank { user }
            val expiry = if (memberTier == MemberTier.VIP) memberExperienceExpires else memberVipExpires
            PremiumIdentityCard(
                tier = memberTier,
                displayName = displayName,
                username = user,
                expiresAtSeconds = expiry,
                avatarEnabled = vipAvatarStyleEnabled,
                modifier = Modifier.fillMaxWidth().clickable(onClick = onSettings)
            )
        } else {
            MemberTierSurface(
                tier = memberTier,
                modifier = Modifier.fillMaxWidth().clickable(onClick = onSettings),
                cornerRadius = 20.dp,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
                variant = MemberSurfaceVariant.IDENTITY
            ) {
                val displayName = prefs.getString("nickname", "").orEmpty().ifBlank { user }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MemberAppIconAvatar(isVip = false, isSvip = false, modifier = Modifier.size(56.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(displayName, color = Color(0xFF1D2735), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("账号 $user · 点击管理账号", color = ModernMuted, fontSize = 12.sp)
                    }
                    Icon(Icons.Default.ChevronRight, null, tint = Color(0xFF9AA5B3))
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White)
                .clickable(onClick = onMember).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(Color(0xFFEAF1FA)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.WorkspacePremium, null, tint = Color(0xFF5279A8), modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("会员中心", color = Color(0xFF253449), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text("查看会员状态、有效期与兑换记录", color = Color(0xFF7A8798), fontSize = 11.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text("进入", color = ModernAccent, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            Spacer(Modifier.width(3.dp))
            Icon(Icons.Default.ChevronRight, null, tint = Color(0xFF9AA5B3), modifier = Modifier.size(18.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ProfileTile(Icons.Default.History, historyCount.toString(), "历史", onHistory, Modifier.weight(1f))
            ProfileTile(Icons.Default.FavoriteBorder, favoriteCount.toString(), "收藏", onFavorites, Modifier.weight(1f))
            ProfileTile(Icons.Default.Download, downloads.size.toString(), "下载", onDownloads, Modifier.weight(1f))
            ProfileTile(Icons.Default.Campaign, noticeCount.toString(), "公告", onAnnouncements, Modifier.weight(1f))
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("继续观看", color = Color(0xFF202B39), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (historyCount > 0) TextButton(onClick = onHistory, contentPadding = PaddingValues(0.dp)) { Text("全部", color = ModernAccent) }
            }
            if (recentWatch == null) {
                Text("还没有观看记录", color = ModernMuted, style = MaterialTheme.typography.bodySmall)
            } else {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onResumeHistory(recentWatch) },
                    verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(posterUrl(recentWatch.poster), recentWatch.title,
                        Modifier.size(58.dp, 78.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(recentWatch.title, color = Color(0xFF202B39), fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(recentWatch.episode.ifBlank { "继续播放" }, color = ModernMuted, style = MaterialTheme.typography.bodySmall)
                        Text(if (recentProgress > 0L) "看到 " + formatWatchClock(recentProgress) else "点击继续播放",
                            color = ModernAccent, style = MaterialTheme.typography.labelMedium)
                    }
                    Icon(Icons.Default.PlayCircle, null, tint = ModernAccent)
                }
                val historyRail = watchHistory.drop(1).distinctBy { it.title.ifBlank { it.url } }.take(8)
                if (historyRail.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(historyRail, key = { it.url }) { item ->
                            Column(Modifier.width(72.dp).clickable { onResumeHistory(item) },
                                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box {
                                    AsyncImage(posterUrl(item.poster), item.title,
                                        Modifier.size(72.dp, 100.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                                    Text(item.episode.ifBlank { java.text.SimpleDateFormat("MM-dd", java.util.Locale.getDefault()).format(java.util.Date(item.timestamp)) },
                                        color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                                        modifier = Modifier.align(Alignment.BottomStart).padding(4.dp).clip(RoundedCornerShape(6.dp))
                                            .background(Color(0x99000000)).padding(horizontal = 4.dp, vertical = 2.dp))
                                }
                                Text(item.title, color = Color(0xFF202B39), style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White)
            .padding(horizontal = 16.dp, vertical = 7.dp)) {
            Text("其他功能", color = Color(0xFF202B39), fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
            ProfileSettingRow(Icons.Default.Campaign, "公告中心", if (noticeCount > 0) "有 $noticeCount 条可查看公告" else "查看站点公告", onAnnouncements)
            Divider(color = Color(0xFFF0F2F5))
            ProfileSettingRow(Icons.Default.Security, "账号与安全", "个人资料、邮箱与密码管理", onSettings)
            Divider(color = Color(0xFFF0F2F5))
            ProfileSettingRow(Icons.Default.CleaningServices, "缓存管理", "查看占用空间并清理过期缓存", onCache)
            Divider(color = Color(0xFFF0F2F5))
            ProfileSettingRow(Icons.Default.Info, "关于", "版本信息与应用说明", onAbout)
        }
        Spacer(Modifier.height(12.dp))
    }
    } else {
            val fieldColors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = AccountUiColors.Ink, unfocusedTextColor = AccountUiColors.Ink,
                focusedLabelColor = AccountUiColors.Focus, unfocusedLabelColor = AccountUiColors.Muted,
                focusedBorderColor = AccountUiColors.Focus, unfocusedBorderColor = AccountUiColors.Border,
                cursorColor = AccountUiColors.Focus, focusedContainerColor = AccountUiColors.Input, unfocusedContainerColor = AccountUiColors.Input
            )
            Column(Modifier.fillMaxSize().background(AccountUiColors.Page).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(AccountUiColors.Card).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (forgotPassword) {
                    Text("01  验证身份", color = AccountUiColors.Muted, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { forgotPassword = false; message = ""; messageOk = false }) {
                            Icon(Icons.Default.ArrowBack, "返回登录", tint = AccountUiColors.CodeText.copy(alpha = 0.55f))
                        }
                        Column(Modifier.weight(1f)) {
                            Text("找回密码", color = Color(0xFF20242B), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                            Text("通过账号绑定邮箱验证身份", color = ModernMuted, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    AccountTextField(resetAccount, { resetAccount = it }, "用户名或邮箱", Modifier.fillMaxWidth(), fieldColors)
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AccountTextField(resetCode, { resetCode = it }, "邮箱验证码", Modifier.weight(1f), fieldColors)
                        OutlinedButton(modifier = Modifier.height(56.dp), onClick = {
                            messageOk = false
                            if (resetAccount.isBlank()) message = "请先输入用户名或邮箱"
                            else {
                                sendingResetCode = true
                                scope.launch {
                                    val config = StartupDataCache.loadAppConfig(context, force = true)
                                        ?: StartupDataCache.cachedAppConfig(context)
                                    val wait = (config?.emailSendInterval ?: 60).coerceIn(0, 3600)
                                    runCatching { CmsClient.api.sendPasswordResetCode(resetAccount.trim()) }
                                        .onSuccess { response ->
                                            val body = response.body()
                                            val errorBodyText = runCatching { response.errorBody()?.string() }.getOrNull()
                                            val errorText = body?.msg ?: errorBodyText
                                            messageOk = response.isSuccessful && body?.code == 1
                                            message = if (response.isSuccessful && body?.code == 1) {
                                                body.msg ?: "请求已受理；如果账号已绑定邮箱，请留意邮箱。"
                                            } else {
                                                body?.msg?.takeIf { it.isNotBlank() }
                                                    ?: safeRegistrationErrorMessage(errorBodyText)
                                                    ?: emailCodeHttpFailure(response.code())
                                            }
                                            resetCodeCooldown = when {
                                                response.isSuccessful && body?.code == 1 -> (body?.retryAfterSeconds ?: 0).coerceIn(0, 3600)
                                                (body?.retryAfterSeconds ?: 0) > 0 -> body!!.retryAfterSeconds.coerceIn(1, 3600)
                                                else -> serverSendRateLimitCooldown(errorText, wait)
                                            }
                                        }.onFailure { message = emailCodeTransportFailure(it) }
                                    sendingResetCode = false
                                }
                            }
                        }, enabled = !sendingResetCode && resetCodeCooldown == 0 && !loading,
                            shape = RoundedCornerShape(11.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = AccountUiColors.CodeText,
                                disabledContentColor = AccountUiColors.CodeText.copy(alpha = 0.55f),
                                containerColor = AccountUiColors.CodeBackground
                            )) {
                            Text(when { sendingResetCode -> "发送中"; resetCodeCooldown > 0 -> "${resetCodeCooldown}s"; else -> "获取验证码" },
                                color = AccountUiColors.CodeText, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Text("02  设置新密码", color = AccountUiColors.Muted, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    AccountPasswordField(resetNewPassword, { resetNewPassword = it }, "新密码（至少6位）", Modifier.fillMaxWidth(), fieldColors, leadingIcon = { Icon(Icons.Default.Lock, null, tint = AccountUiColors.Muted) })
                    AccountPasswordField(resetConfirmPassword, { resetConfirmPassword = it }, "确认新密码", Modifier.fillMaxWidth(), fieldColors, leadingIcon = { Icon(Icons.Default.Lock, null, tint = AccountUiColors.Muted) })
                    Button(onClick = {
                        messageOk = false
                        when {
                            resetAccount.isBlank() || resetCode.isBlank() -> message = "请填写账号和邮箱验证码"
                            resetNewPassword.length < 6 -> message = "新密码至少需要6位"
                            resetNewPassword != resetConfirmPassword -> message = "两次输入的新密码不一致"
                            else -> {
                                loading = true
                                scope.launch {
                                    runCatching { CmsClient.api.resetPassword(resetAccount.trim(), resetCode.trim(), resetNewPassword, resetConfirmPassword) }
                                        .onSuccess { response ->
                                            val body = response.body()
                                            if (response.isSuccessful && body?.code == 1) {
                                                messageOk = true
                                                message = body.msg ?: "密码重置成功，请使用新密码登录"
                                                name = resetAccount.trim()
                                                password = ""; resetCode = ""; resetNewPassword = ""; resetConfirmPassword = ""
                                                forgotPassword = false; register = false
                                            } else message = body?.msg ?: "密码重置失败，请检查验证码"
                                        }.onFailure { message = it.message ?: "网络请求失败" }
                                    loading = false
                                }
                            }
                        }
                    }, modifier = Modifier.fillMaxWidth().height(48.dp), enabled = !loading, shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                        containerColor = AccountUiColors.Primary,
                        contentColor = Color.White,
                        disabledContainerColor = AccountUiColors.Primary,
                        disabledContentColor = Color.White
                    )) {
                        if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                        else Text("确认重置密码")
                    }
                    TextButton(onClick = { forgotPassword = false; message = ""; messageOk = false }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text("想起密码了？返回登录", color = AccountUiColors.Muted)
                    }
                } else {
                if (registrationAvailable) {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(AccountUiColors.Input).padding(4.dp)) {
                        listOf(false to "账号登录", true to "注册账号").forEach { (isRegister, label) ->
                            Box(Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                                .background(if (register == isRegister) Color.White else Color.Transparent)
                                .clickable {
                                    register = isRegister
                                    message = ""
                                    messageOk = false
                                    if (register) emailRegister = appConfig?.registrationEmailEnabled == 1 &&
                                        appConfig?.cmsEmailRegistration == 1 && appConfig?.cmsPhoneRegistration != 1
                                }.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                                Text(label, color = if (register == isRegister) ModernAccent else ModernMuted,
                                    fontWeight = if (register == isRegister) FontWeight.Bold else FontWeight.Medium)
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFEAF2FD)),
                        contentAlignment = Alignment.Center) {
                        Icon(if (register) Icons.Default.PersonAddAlt1 else Icons.Default.AccountCircle, null,
                            tint = ModernAccent, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.width(11.dp))
                    Column {
                        Text(if (register) "创建会员账号" else "欢迎回来", color = Color(0xFF20242B), fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium)
                        Text(if (register) "填写信息，开启观影体验" else "登录账号，同步会员与观影记录",
                            color = ModernMuted, style = MaterialTheme.typography.labelSmall)
                    }
                }
                AccountTextField(
                    name, { name = if (register) limitAccountNameLength(it) else it }, if (register) "用户名（6～16位）" else "用户名或邮箱",
                    Modifier.fillMaxWidth(), fieldColors,
                    leadingIcon = { Icon(Icons.Default.PersonOutline, null, tint = AccountUiColors.Muted) }
                )
                AccountPasswordField(password, { password = it }, "密码", Modifier.fillMaxWidth(), fieldColors, leadingIcon = { Icon(Icons.Default.Lock, null, tint = AccountUiColors.Muted) })
                if (register) AccountPasswordField(confirm, { confirm = it }, "确认密码", Modifier.fillMaxWidth(), fieldColors, leadingIcon = { Icon(Icons.Default.Lock, null, tint = AccountUiColors.Muted) })
                if (register) {
                    if (appConfig?.registrationEmailEnabled == 1 && appConfig?.registrationUsernameEnabled == 1 && appConfig?.cmsEmailRegistration == 1 && appConfig?.cmsPhoneRegistration != 1) {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
                                .background(AccountUiColors.Input).padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(false to "普通注册", true to "邮箱验证码注册").forEach { (useEmail, title) ->
                                Box(
                                    Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                                        .background(if (emailRegister == useEmail) Color.White else Color.Transparent)
                                        .clickable {
                                            emailRegister = useEmail
                                            message = ""
                                            messageOk = false
                                            emailCode = ""
                                        }.padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        title,
                                        color = if (emailRegister == useEmail) AccountUiColors.Focus else AccountUiColors.Muted,
                                        fontWeight = if (emailRegister == useEmail) FontWeight.SemiBold else FontWeight.Medium,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    } else if (appConfig?.registrationEmailEnabled != 1 && appConfig?.registrationUsernameEnabled == 1) {
                        emailRegister = false
                        Text("当前仅开放原账号注册", color = ModernMuted, style = MaterialTheme.typography.labelSmall)
                    } else if (appConfig?.registrationEmailEnabled == 1 && appConfig?.cmsEmailRegistration != 1) {
                        Text("请先在 AppleCMS 后台启用邮箱验证码注册", color = ModernMuted, style = MaterialTheme.typography.labelSmall)
                    }
                    if (emailRegister && appConfig?.registrationEmailEnabled == 1) {
                        AccountTextField(
                            email, { email = it }, "邮箱地址", Modifier.fillMaxWidth(), fieldColors,
                            leadingIcon = { Icon(Icons.Default.MailOutline, null, tint = AccountUiColors.Muted) }
                        )
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AccountTextField(emailCode, { emailCode = it }, "邮箱验证码", Modifier.weight(1f), fieldColors)
                            OutlinedButton(
                                modifier = Modifier.height(56.dp),
                                onClick = {
                                    messageOk = false
                                    if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()) message = "请输入正确的邮箱地址"
                                    else {
                                        sendingCode = true
                                        scope.launch {
                                            val config = StartupDataCache.loadAppConfig(context, force = true)
                                                ?: StartupDataCache.cachedAppConfig(context)
                                            val wait = (config?.emailSendInterval ?: 60).coerceIn(0, 3600)
                                            runCatching { CmsClient.api.sendRegistrationCode("email", email.trim(), name.trim()) }
                                                .onSuccess { response ->
                                                    val body = response.body()
                                                    val errorText = body?.msg ?: runCatching { response.errorBody()?.string() }.getOrNull()
                                                    messageOk = response.isSuccessful && body?.code == 1
                                                    message = body?.msg?.takeIf { it.isNotBlank() }
                                                        ?: safeRegistrationErrorMessage(errorText)
                                                        ?: if (!response.isSuccessful) emailCodeHttpFailure(response.code())
                                                        else "验证码发送未成功，请稍后重试。"
                                                    codeCooldown = when {
                                                        response.isSuccessful && body?.code == 1 -> (body?.retryAfterSeconds ?: 0).coerceIn(0, 3600)
                                                        (body?.retryAfterSeconds ?: 0) > 0 -> body!!.retryAfterSeconds.coerceIn(1, 3600)
                                                        else -> serverSendRateLimitCooldown(errorText, wait)
                                                    }
                                                }
                                                .onFailure { message = emailCodeTransportFailure(it) }
                                            sendingCode = false
                                        }
                                    }
                                },
                                enabled = !sendingCode && codeCooldown == 0 && !loading,
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = AccountUiColors.CodeText,
                                    disabledContentColor = AccountUiColors.CodeText.copy(alpha = 0.55f),
                                    containerColor = AccountUiColors.CodeBackground,
                                    disabledContainerColor = AccountUiColors.CodeBackground
                                )
                            ) {
                                Text(when { sendingCode -> "发送中"; codeCooldown > 0 -> "${codeCooldown}s"; else -> "获取验证码" },
                                    color = AccountUiColors.CodeText, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                if (!register && appConfig?.passwordResetEnabled != 0) {
                    TextButton(onClick = { forgotPassword = true; resetAccount = name; resetCode = ""; resetNewPassword = ""; resetConfirmPassword = ""; message = ""; messageOk = false },
                        modifier = Modifier.align(Alignment.End), contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)) {
                        Text("忘记密码？", color = AccountUiColors.Muted, fontWeight = FontWeight.Medium)
                    }
                }
                Button(onClick = {
                    messageOk = false
                    if (name.isBlank() || password.isBlank() || (register && password != confirm)) message = "请检查账号和密码"
                    else if (register && name.codePointCount(0, name.length) !in 6..16) message = "账号长度需为 6～16 位"
                    else if (register && !registrationAvailable) message = "当前暂不支持注册"
                    else if (register && emailRegister && (!android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches() || emailCode.isBlank())) message = "请填写邮箱和验证码"
                    else {
                        loading = true
                        scope.launch {
                            runCatching {
                                if (register) {
                                    val gate = CmsClient.api.checkRegistration(deviceKey, if (emailRegister) "email" else "username")
                                    if (!gate.isSuccessful || gate.body()?.code != 1) {
                                        val gateErrorBody = runCatching { gate.errorBody()?.string() }.getOrNull()
                                        val gateMessage = gate.body()?.msg
                                            ?: safeRegistrationErrorMessage(gateErrorBody)
                                            ?: "当前设备暂不能注册"
                                        throw IllegalStateException(gateMessage)
                                    }
                                }
                                if (register && emailRegister) CmsClient.api.registerByEmail(name.trim(), password, confirm, email.trim(), emailCode.trim(), deviceKey)
                                else if (register) CmsClient.api.register(name.trim(), password, confirm, deviceKey)
                                else CmsClient.api.login(name.trim(), password)
                            }.onSuccess { response ->
                                val body = response.body()
                                if (response.isSuccessful && body?.code == 1) {
                                    if (register) {
                                        val loginResult = runCatching { CmsClient.api.login(name.trim(), password) }.getOrNull()
                                        if (loginResult?.isSuccessful == true && loginResult.body()?.code == 1) {
                                            val sessionResult = runCatching { CmsClient.api.sessionStart(android.os.Build.MODEL) }.getOrNull()
                                            val sessionToken = sessionResult?.body()?.data?.token.orEmpty()
                                            if (sessionResult?.isSuccessful != true || sessionResult?.body()?.code != 1 || sessionToken.isBlank()) {
                                                message = sessionResult?.body()?.msg ?: "登录会话创建失败，请重试"
                                            } else {
                                                SecureSessionStore.put(context, "session_token", sessionToken)
                                            runCatching { CmsClient.api.trackEvent("active") }
                                                StartupDataCache.clearMemberInfo(context)
                                                val registeredProfile = runCatching { CmsClient.api.memberInfo(System.currentTimeMillis()).data }.getOrNull()
                                                prefs.edit()
                                                    .putString("username", registeredProfile?.userName?.takeIf { it.isNotBlank() } ?: name.trim())
                                                    .putString("nickname", registeredProfile?.nickname.orEmpty())
                                                    .apply()
                                                user = registeredProfile?.userName?.takeIf { it.isNotBlank() } ?: name.trim()
                                                val complete = runCatching { CmsClient.api.registrationComplete(deviceKey, android.os.Build.MODEL) }.getOrNull()
                                                val completeBody = complete?.body()
                                                messageOk = true
                                                message = if (complete?.isSuccessful == true && completeBody?.code == 1) {
                                                    completeBody.msg ?: "注册成功，已自动登录"
                                                } else "注册成功，已自动登录；设备或奖励信息同步失败，请重新进入会员中心"
                                                password = ""; confirm = ""; emailCode = ""
                                            }
                                        } else { messageOk = true; message = "注册成功，请使用新账号登录" }
                                    } else {
                                        // Create the independent server session after AppleCMS validates the password.
                                        val sessionResult = runCatching { CmsClient.api.sessionStart(android.os.Build.MODEL) }.getOrNull()
                                        val sessionToken = sessionResult?.body()?.data?.token.orEmpty()
                                        if (sessionResult?.isSuccessful != true || sessionResult?.body()?.code != 1 || sessionToken.isBlank()) {
                                            message = sessionResult?.body()?.msg ?: "登录会话创建失败，请重试"
                                        } else {
                                            SecureSessionStore.put(context, "session_token", sessionToken)
                                            runCatching { CmsClient.api.trackEvent("active") }
                                                StartupDataCache.clearMemberInfo(context)
                                            val loginProfile = runCatching { CmsClient.api.memberInfo(System.currentTimeMillis()).data }.getOrNull()
                                            val canonicalUsername = loginProfile?.userName?.takeIf { it.isNotBlank() } ?: name.trim()
                                            prefs.edit()
                                                .putString("username", canonicalUsername)
                                                .putString("nickname", loginProfile?.nickname.orEmpty())
                                                .apply()
                                            user = canonicalUsername
                                            messageOk = true
                                            message = "登录成功"
                                            password = ""
                                        }
                                    }
                                } else if (!response.isSuccessful) {
                                    // 网络/网关/服务器状态不能误报为账号密码错误。
                                    message = when (response.code()) {
                                        401 -> "登录验证未通过，请检查账号和密码。"
                                        429 -> "登录请求过于频繁，请稍后再试。"
                                        in 500..599 -> "登录服务暂时异常（HTTP ${response.code()}），请稍后重试。"
                                        in 300..399 -> "登录服务返回了异常跳转，请稍后重试。"
                                        else -> "登录请求未成功（HTTP ${response.code()}），请稍后重试。"
                                    }
                                } else if (!register) {
                                    // HTTP 200 下的业务失败才按服务端返回的登录结果提示。
                                    message = body?.msg?.takeIf { it.isNotBlank() }
                                        ?: "账号或密码不正确，请重新输入。"
                                } else {
                                    message = body?.msg?.takeIf { it.isNotBlank() }
                                        ?: "注册未成功，请检查注册信息后重试。"
                                }
                            }.onFailure { error ->
                                val detail = error.message?.trim()
                                message = when {
                                    error is java.net.SocketTimeoutException ||
                                        error is java.net.UnknownHostException ||
                                        error is java.io.IOException -> "网络连接较慢，请稍后重试。"
                                    register && !detail.isNullOrBlank() -> {
                                        val safeDetail = safeRegistrationErrorMessage(
                                            runCatching { org.json.JSONObject().put("msg", detail).toString() }.getOrNull()
                                        )
                                        safeDetail ?: "服务器暂时无法响应，请稍后再试。"
                                    }
                                    else -> "服务器暂时无法响应，请稍后再试。"
                                }
                            }
                            loading = false
                        }
                    }
                }, modifier = Modifier.fillMaxWidth().height(48.dp), enabled = !loading, shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccountUiColors.Primary,
                        contentColor = Color.White,
                        disabledContainerColor = AccountUiColors.Primary,
                        disabledContentColor = Color.White
                    )) {
                    if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                    else Text(if (register) "注册" else "登录")
                }
                }
            }
            AccountToast(message, messageOk)
        }
    }
}

private fun emailCodeHttpFailure(statusCode: Int): String = when (statusCode) {
    400 -> "邮箱信息不正确，请检查后重试。"
    401, 403 -> "当前请求未获授权，请检查账号状态或稍后重试。"
    404 -> "邮箱验证码服务暂不可用，请稍后重试。"
    408 -> "验证码请求超时，请稍后重试。"
    429 -> "验证码发送过于频繁，请等待倒计时结束后重试。"
    in 500..599 -> "邮件服务暂时异常（HTTP $statusCode），请稍后重试。"
    in 300..399 -> "验证码服务发生异常跳转，请稍后重试。"
    else -> "验证码发送请求失败（HTTP $statusCode），请稍后重试。"
}

private fun emailCodeTransportFailure(error: Throwable): String = when (error) {
    is java.net.SocketTimeoutException -> "邮件服务响应超时，请稍后重试。"
    is java.net.UnknownHostException -> "无法连接邮件服务，请检查网络后重试。"
    is java.net.ConnectException -> "邮件服务连接失败，请检查网络或稍后重试。"
    is java.io.IOException -> "网络连接异常，请检查网络后重试。"
    else -> "验证码发送遇到异常，请稍后重试。"
}

@Composable
internal fun ProfileStat(value: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(value, color = Color(0xFF25364A), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
        Text(label, color = ModernMuted, style = MaterialTheme.typography.labelSmall)
    }
}
@Composable
internal fun ProfileTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    value: String,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val iconTint = when (label) {
        "历史" -> Color(0xFF6485B0)
        "收藏" -> Color(0xFFD8798C)
        "下载" -> Color(0xFF57977B)
        else -> Color(0xFF8A72C5)
    }
    val iconBackground = when (label) {
        "历史" -> Color(0xFFEDF3FF)
        "收藏" -> Color(0xFFFFF0F2)
        "下载" -> Color(0xFFEDF7F2)
        else -> Color(0xFFF2EEFF)
    }
    Column(
        modifier = modifier.height(108.dp).clip(RoundedCornerShape(16.dp))
            .background(Color.White).clickable(onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically)
    ) {
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(iconBackground),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = iconTint, modifier = Modifier.size(19.dp))
        }
        Text(
            label,
            color = Color(0xFF526071),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1
        )
        Text(
            value,
            color = Color(0xFF25364A),
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1
        )
    }
}

@Composable
internal fun ProfileService(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Column(Modifier.width(66.dp).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(15.dp)).background(Color(0xFFF0F4F9)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color(0xFF5C789A), modifier = Modifier.size(23.dp))
        }
        Text(label, color = Color(0xFF354255), style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}
@Composable
internal fun ProfileSettingRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Color(0xFF7188A3), modifier = Modifier.size(22.dp)); Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = Color(0xFF263446), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, color = ModernMuted, style = MaterialTheme.typography.labelSmall)
        }
        Icon(Icons.Default.ChevronRight, null, tint = Color(0xFF9AA5B3))
    }
}
