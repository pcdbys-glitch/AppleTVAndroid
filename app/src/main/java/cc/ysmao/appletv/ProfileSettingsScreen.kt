package cc.ysmao.appletv

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch


@Composable
fun SvipCrownAvatar(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "svip-avatar")
    val rotation by transition.animateFloat(0f, 360f, animationSpec = infiniteRepeatable(tween(6800, easing = LinearEasing)), label = "svip-avatar-rotation")
    Canvas(modifier = modifier) {
        val w=size.width; val h=size.height; val c=androidx.compose.ui.geometry.Offset(w*.5f,h*.5f)
        drawCircle(Brush.radialGradient(listOf(Color(0xFFB99AFF),Color(0xFF552B9A),Color(0xFF160D2B)),c,w*.5f),w*.48f)
        drawCircle(Color(0xFFE8D8FF),w*.455f,style=androidx.compose.ui.graphics.drawscope.Stroke(w*.025f))
        drawCircle(Color(0xFF9C70E8).copy(alpha=.5f),w*.40f,style=androidx.compose.ui.graphics.drawscope.Stroke(w*.018f))
        drawArc(Brush.sweepGradient(listOf(Color.Transparent,Color.White,Color(0xFFB88AFF),Color.Transparent)),rotation,105f,false,
            style=androidx.compose.ui.graphics.drawscope.Stroke(w*.055f,cap=androidx.compose.ui.graphics.StrokeCap.Round),
            topLeft=androidx.compose.ui.geometry.Offset(w*.045f,h*.045f),size=androidx.compose.ui.geometry.Size(w*.91f,h*.91f))
        val gem=androidx.compose.ui.graphics.Path().apply { moveTo(w*.5f,h*.12f);lineTo(w*.82f,h*.34f);lineTo(w*.73f,h*.72f);lineTo(w*.5f,h*.88f);lineTo(w*.27f,h*.72f);lineTo(w*.18f,h*.34f);close() }
        drawPath(gem,Brush.linearGradient(listOf(Color.White,Color(0xFFBFA0FF),Color(0xFF7442C8),Color(0xFF32105F)),androidx.compose.ui.geometry.Offset(w*.18f,h*.12f),androidx.compose.ui.geometry.Offset(w*.82f,h*.88f)))
        val left=androidx.compose.ui.graphics.Path().apply { moveTo(w*.18f,h*.34f);lineTo(w*.5f,h*.44f);lineTo(w*.27f,h*.72f);close() }
        val right=androidx.compose.ui.graphics.Path().apply { moveTo(w*.82f,h*.34f);lineTo(w*.5f,h*.44f);lineTo(w*.73f,h*.72f);close() }
        drawPath(left,Color(0xFFDBCBFF).copy(alpha=.72f));drawPath(right,Color(0xFF3E176F).copy(alpha=.62f))
        drawLine(Color.White.copy(alpha=.9f),androidx.compose.ui.geometry.Offset(w*.5f,h*.12f),androidx.compose.ui.geometry.Offset(w*.5f,h*.44f),w*.018f)
        drawPath(gem,Color(0xFFE8D8FF),style=androidx.compose.ui.graphics.drawscope.Stroke(w*.018f))
        drawCircle(Color.White.copy(alpha=.92f),w*.035f,androidx.compose.ui.geometry.Offset(w*.5f,h*.44f))
        listOf(androidx.compose.ui.geometry.Offset(w*.18f,h*.32f),androidx.compose.ui.geometry.Offset(w*.82f,h*.32f),androidx.compose.ui.geometry.Offset(w*.5f,h*.12f)).forEach { drawCircle(Color.White.copy(alpha=.9f),w*.035f,it) }
        drawCircle(Color.White.copy(alpha=.75f),w*.018f,androidx.compose.ui.geometry.Offset(w*.12f,h*.66f))
        drawCircle(Color(0xFFD8C2FF).copy(alpha=.85f),w*.022f,androidx.compose.ui.geometry.Offset(w*.88f,h*.62f))
    }
}

@Composable
fun VipCrownAvatar(modifier: Modifier = Modifier) {
    val transition=rememberInfiniteTransition(label="vip-avatar")
    val rotation by transition.animateFloat(0f,360f,animationSpec=infiniteRepeatable(tween(7600,easing=LinearEasing)),label="vip-avatar-rotation")
    val pulse by transition.animateFloat(.78f,1f,animationSpec=infiniteRepeatable(tween(1800,easing=FastOutSlowInEasing),RepeatMode.Reverse),label="vip-avatar-pulse")
    Canvas(modifier=modifier) {
        val w=size.width;val h=size.height;val c=androidx.compose.ui.geometry.Offset(w*.5f,h*.5f)
        drawCircle(Brush.radialGradient(listOf(Color(0xFFFFE9A5),Color(0xFFB87920),Color(0xFF271506)),c,w*.5f),w*.48f)
        drawCircle(Color(0xFFFFE7A1),w*.455f,style=androidx.compose.ui.graphics.drawscope.Stroke(w*.026f))
        drawCircle(Color(0xFFFFC94F).copy(alpha=.55f),w*.40f,style=androidx.compose.ui.graphics.drawscope.Stroke(w*.018f))
        drawArc(Brush.sweepGradient(listOf(Color.Transparent,Color.White,Color(0xFFFFC64D),Color.Transparent)),rotation,100f,false,
            style=androidx.compose.ui.graphics.drawscope.Stroke(w*.055f,cap=androidx.compose.ui.graphics.StrokeCap.Round),
            topLeft=androidx.compose.ui.geometry.Offset(w*.045f,h*.045f),size=androidx.compose.ui.geometry.Size(w*.91f,h*.91f))
        val crown=androidx.compose.ui.graphics.Path().apply { moveTo(w*.13f,h*.30f);lineTo(w*.33f,h*.45f);lineTo(w*.5f,h*.16f);lineTo(w*.67f,h*.45f);lineTo(w*.87f,h*.30f);lineTo(w*.77f,h*.75f);lineTo(w*.23f,h*.75f);close() }
        drawPath(crown,Brush.linearGradient(listOf(Color.White,Color(0xFFFFE69A),Color(0xFFE5A52E),Color(0xFF75400C)),androidx.compose.ui.geometry.Offset(w*.18f,h*.15f),androidx.compose.ui.geometry.Offset(w*.82f,h*.8f)))
        val left=androidx.compose.ui.graphics.Path().apply { moveTo(w*.13f,h*.30f);lineTo(w*.5f,h*.48f);lineTo(w*.23f,h*.75f);close() }
        val right=androidx.compose.ui.graphics.Path().apply { moveTo(w*.87f,h*.30f);lineTo(w*.5f,h*.48f);lineTo(w*.77f,h*.75f);close() }
        drawPath(left,Color(0xFFFFF1C8).copy(alpha=.58f));drawPath(right,Color(0xFF8A4B0B).copy(alpha=.55f))
        drawPath(crown,Color(0xFFFFF0BD),style=androidx.compose.ui.graphics.drawscope.Stroke(w*.018f))
        drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFFFF0B8),Color(0xFFC17A16),Color(0xFF61330A))),androidx.compose.ui.geometry.Offset(w*.22f,h*.68f),androidx.compose.ui.geometry.Size(w*.56f,h*.14f),cornerRadius=androidx.compose.ui.geometry.CornerRadius(w*.04f))
        listOf(androidx.compose.ui.geometry.Offset(w*.13f,h*.29f),androidx.compose.ui.geometry.Offset(w*.5f,h*.15f),androidx.compose.ui.geometry.Offset(w*.87f,h*.29f)).forEach { drawCircle(Color(0xFFFFF8DC),w*.06f,it);drawCircle(Color(0xFFFFB72E),w*.026f,it) }
        drawLine(Color.White.copy(alpha=.85f),androidx.compose.ui.geometry.Offset(w*.31f,h*.53f),androidx.compose.ui.geometry.Offset(w*.69f,h*.53f),w*.02f)
        drawCircle(Color.White.copy(alpha=pulse),w*.032f,androidx.compose.ui.geometry.Offset(w*.5f,h*.53f))
    }
}

@Composable
fun MemberAppIconAvatar(isVip: Boolean, isSvip: Boolean, modifier: Modifier = Modifier) {
    val frameColors = when {
        isSvip -> listOf(IdentitySvipAvatarStart, IdentitySvipAvatarMiddle, IdentitySvipAvatarEnd)
        isVip -> listOf(IdentityVipAvatarStart, IdentityVipAvatarMiddle, IdentityVipAvatarEnd)
        else -> listOf(Color(0xFFE7F0FA), Color(0xFFD5E1EF))
    }
    Box(
        modifier.size(56.dp).shadow(6.dp, RoundedCornerShape(18.dp), ambientColor = Color.Black.copy(alpha = 0.35f), spotColor = Color.Black.copy(alpha = 0.35f)).clip(RoundedCornerShape(18.dp))
            .background(
                brush = when {
                    isSvip -> Brush.linearGradient(listOf(IdentitySvipAvatarStart, IdentitySvipAvatarMiddle))
                    isVip -> Brush.linearGradient(listOf(IdentityVipAvatarStart, IdentityVipAvatarStart))
                    else -> Brush.linearGradient(listOf(Color(0xFFE7F0FA), Color(0xFFE7F0FA)))
                },
                shape = RoundedCornerShape(18.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.ysmao_launcher),
            contentDescription = "影视猫应用头像",
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.fillMaxSize().padding(2.dp)
                .clip(RoundedCornerShape(16.dp))
        )
        Canvas(Modifier.fillMaxSize()) {
            val stroke = if (isSvip) 1.8.dp.toPx() else 1.4.dp.toPx()
            val inset = stroke / 2f
            val frame = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke)
            val corner = androidx.compose.ui.geometry.CornerRadius(18.dp.toPx())
            drawRoundRect(
                brush = Brush.linearGradient(frameColors),
                topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                size = frame,
                cornerRadius = corner,
                style = androidx.compose.ui.graphics.drawscope.Stroke(stroke)
            )
            if (isSvip) {
                drawRoundRect(
                    brush = Brush.linearGradient(listOf(Color(0xFFEAF2FF), Color(0xFF7FA6D9), Color(0xFFDCE7FF))),
                    topLeft = androidx.compose.ui.geometry.Offset(3.dp.toPx(), 3.dp.toPx()),
                    size = androidx.compose.ui.geometry.Size(size.width - 6.dp.toPx(), size.height - 6.dp.toPx()),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(15.dp.toPx()),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(0.8.dp.toPx())
                )
            }
        }
    }
}

private val SettingsBg = Color(0xFFF6F7F9)
private val SettingsAccent = Color(0xFF2878D0)
private val SettingsMuted = Color(0xFF687383)
private val SettingsInk = Color(0xFF17202D)

@Composable
fun ModernProfileSettings(scrollState: androidx.compose.foundation.ScrollState, onBack: () -> Unit, onLogout: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("cms_session", Context.MODE_PRIVATE) }
    val username = prefs.getString("username", "").orEmpty()
    var nickname by remember { mutableStateOf(prefs.getString("nickname", "").orEmpty()) }
    var editingNickname by remember { mutableStateOf(false) }
    var currentEmail by remember { mutableStateOf("") }
    var newEmail by remember { mutableStateOf("") }
    var emailVerifyCode by remember { mutableStateOf("") }
    var emailCooldown by remember { mutableIntStateOf(0) }
    var sendingEmailCode by remember { mutableStateOf(false) }
    var oldPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordVerifyMode by remember { mutableStateOf("old") }
    var passwordEmailCode by remember { mutableStateOf("") }
    var passwordCodeCooldown by remember { mutableIntStateOf(0) }
    var sendingPasswordCode by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var messageOk by remember { mutableStateOf(true) }
    var memberTier by remember { mutableStateOf(MemberTier.NONE) }
    val vipAppearance = memberTier != MemberTier.NONE
    val svipAppearance = memberTier == MemberTier.SVIP
    var vipAvatarStyleEnabled by remember { mutableStateOf(true) }
    var memberIdentityFooter by remember { mutableStateOf("会员信息同步中") }
    var memberIdentityUserId by remember { mutableIntStateOf(0) }
    var memberIdentityExpiry by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = SettingsInk, unfocusedTextColor = SettingsInk,
        focusedLabelColor = SettingsAccent, unfocusedLabelColor = SettingsMuted,
        focusedBorderColor = SettingsAccent, unfocusedBorderColor = Color(0xFFD8DEE8),
        cursorColor = SettingsAccent, focusedContainerColor = Color.White, unfocusedContainerColor = Color.White
    )

    fun flash(text: String, ok: Boolean = true) {
        message = text
        messageOk = ok
    }

    LaunchedEffect(message, messageOk) {
        if (message.isNotBlank()) {
            delay(if (messageOk) 2800L else 4200L)
            message = ""
        }
    }

    LaunchedEffect(username) {
        if (username.isBlank()) {
            nickname = ""
            prefs.edit().remove("nickname").apply()
            return@LaunchedEffect
        }
        val memberData = StartupDataCache.loadMemberInfo(context, username)
        if (memberData != null) {
            currentEmail = memberData.userEmail
            // The server is authoritative, including an intentionally empty nickname.
            val serverNickname = memberData.nickname
            nickname = serverNickname
            prefs.edit().putString("nickname", serverNickname).apply()
        }
        val config = StartupDataCache.loadAppConfig(context)
        if (config != null) {
            passwordVerifyMode = config.passwordChangeVerifyMode
        }
        memberIdentityUserId = memberData?.userId ?: 0
        memberTier = resolveMemberTier(
            memberData?.memberType,
            memberData?.isVip == true,
            memberData?.isExperience == true
        )
        val isExperienceMember = memberTier == MemberTier.VIP
        val isPaidSvipMember = memberTier == MemberTier.SVIP
        val identityExpiresAt = if (isExperienceMember) memberData?.experienceExpiresAt ?: 0L
            else memberData?.vipExpiresAt ?: 0L
        val identityExpiryText = if (identityExpiresAt > 0L) {
            java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
                .format(java.util.Date(identityExpiresAt * 1000L))
        } else ""
        memberIdentityExpiry = identityExpiryText
        memberIdentityFooter = when {
            memberData?.memberType == "expired" -> "会员已过期"
            isExperienceMember -> "VIP会员" + if (identityExpiryText.isNotBlank()) " · 有效期至 $identityExpiryText" else " · 权益已生效"
            isPaidSvipMember -> "SVIP会员" + if (identityExpiryText.isNotBlank()) " · 有效期至 $identityExpiryText" else " · 权益已生效"
            else -> "普通用户 · 暂未开通会员"
        }
        // This admin switch controls avatar decoration and nickname styling only, not the identity card.
        vipAvatarStyleEnabled = (config?.vipAvatarEnabled ?: 1) == 1
    }
    LaunchedEffect(emailCooldown) { if (emailCooldown > 0) { delay(1000); emailCooldown-- } }
    LaunchedEffect(passwordCodeCooldown) { if (passwordCodeCooldown > 0) { delay(1000); passwordCodeCooldown-- } }

    val displayName = nickname.ifBlank { username }
    val maskedEmail = if (currentEmail.isBlank()) "未绑定"
    else currentEmail.take(1) + "****" + currentEmail.substringAfter("@", "")
    val emailBound = currentEmail.isNotBlank()

    fun saveNickname() {
        if (nickname.isBlank()) {
            flash("昵称不能为空", false)
            return
        }
        loading = true
        scope.launch {
            runCatching {
                val profileResponse = CmsClient.api.updateNickname(nickname.trim())
                val profileBody = profileResponse.body()
                if (profileResponse.isSuccessful && profileBody?.code == 1) {
                    val expectedNickname = nickname.trim()
                    val responseNickname = profileBody.data?.nickname.orEmpty()
                    if (responseNickname != expectedNickname) {
                        throw IllegalStateException("服务器保存结果与提交内容不一致，当前返回：${responseNickname.ifBlank { "（空）" }}")
                    }
                    val freshProfile = CmsClient.api.memberInfo(System.currentTimeMillis())
                    val confirmedNickname = freshProfile.data?.nickname.orEmpty()
                    if (freshProfile.code != 1 || confirmedNickname != expectedNickname) {
                        throw IllegalStateException("昵称已写入，但会员资料接口回读不一致；请退出后重新登录再核实。服务器回读：${confirmedNickname.ifBlank { "（空）" }}")
                    }
                    nickname = confirmedNickname
                    freshProfile.data?.let { StartupDataCache.cacheMemberInfo(context, username, it) }
                    prefs.edit().putString("nickname", confirmedNickname).apply()
                    editingNickname = false
                    flash(profileBody.msg ?: "昵称已保存")
                } else flash(profileBody?.msg ?: "资料保存失败", false)
            }.onFailure { flash(it.message ?: "网络请求失败", false) }
            loading = false
        }
    }

    Column(
        Modifier.fillMaxSize().background(SettingsBg).verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "返回", tint = Color(0xFF20242B)) }
            Text("账号与安全", color = Color(0xFF20242B), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }

        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color.White)
                .then(if (vipAppearance) Modifier
                    .border(1.5.dp, Brush.linearGradient(
                        if (svipAppearance) listOf(Color(0xFF233D79), Color(0xFFD4E2F8), Color(0xFFA3C9EB))
                        else listOf(Color(0xFFB77B1C), Color(0xFFFFE7A6), Color(0xFFC38A2A))
                    ), RoundedCornerShape(20.dp))
                    .drawWithContent {
                        val glowCenter = androidx.compose.ui.geometry.Offset(size.width * 0.82f, size.height * 0.12f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                if (svipAppearance) listOf(Color(0x335D9BE8), Color.Transparent)
                                else listOf(Color(0x22D39A31), Color.Transparent),
                                center = glowCenter, radius = size.width * 0.62f),
                            radius = size.width * 0.62f, center = glowCenter)
                        drawContent()
                    } else Modifier)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (vipAppearance) {
                MemberTierSurface(
                    tier = memberTier,
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 20.dp,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
                    variant = MemberSurfaceVariant.IDENTITY
                ) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(17.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            MemberAppIconAvatar(
                                isVip = vipAvatarStyleEnabled,
                                isSvip = svipAppearance && vipAvatarStyleEnabled,
                                modifier = Modifier.size(56.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                    Text(
                                        displayName,
                                        color = if (svipAppearance) IdentitySvipName else IdentityVipName,
                                        fontSize = 16.sp, fontWeight = FontWeight.Bold,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = true)
                                    )
                                    Row(
                                        Modifier.clip(RoundedCornerShape(20.dp))
                                            .background(if (svipAppearance) IdentitySvipBadgeBackground else IdentityVipBadgeBackground)
                                            .border(1.dp, if (svipAppearance) IdentitySvipBadgeBorder else IdentityVipBadgeBorder, RoundedCornerShape(20.dp))
                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(if (svipAppearance) Icons.Default.WorkspacePremium else Icons.Default.Star, null,
                                            tint = if (svipAppearance) IdentitySvipBadgeText else IdentityVipBadgeText,
                                            modifier = Modifier.size(12.dp))
                                        Text(if (svipAppearance) "SVIP" else "VIP",
                                            color = if (svipAppearance) IdentitySvipBadgeText else IdentityVipBadgeText,
                                            fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("账号 $username · 点击管理账号",
                                        color = if (svipAppearance) IdentitySvipSubtitle else IdentityVipSubtitle,
                                        fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f))
                                    Icon(Icons.Default.Edit, contentDescription = "修改昵称",
                                        tint = if (svipAppearance) IdentitySvipSubtitle else IdentityVipSubtitle,
                                        modifier = Modifier.size(16.dp).clickable {
                                            editingNickname = !editingNickname
                                            if (!editingNickname) nickname = prefs.getString("nickname", "").orEmpty()
                                        })
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Y S M A O", color = if (svipAppearance) IdentitySvipFooter else IdentityVipFooter,
                                fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                            Spacer(Modifier.weight(1f))
                            val idPart = if (memberIdentityUserId > 0) "ID. $memberIdentityUserId · " else ""
                            Text(idPart + if (memberIdentityExpiry.isNotBlank()) "有效期至 $memberIdentityExpiry" else "权益已生效",
                                color = if (svipAppearance) IdentitySvipFooter else IdentityVipFooter,
                                fontSize = 11.sp, letterSpacing = 1.2.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            } else {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(13.dp)
                ) {
                    MemberAppIconAvatar(isVip = false, isSvip = false)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                displayName,
                                color = Color(0xFF1D2735),
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = "修改昵称",
                                tint = SettingsAccent,
                                modifier = Modifier.size(18.dp).clickable {
                                    editingNickname = !editingNickname
                                    if (!editingNickname) nickname = prefs.getString("nickname", "").orEmpty()
                                }
                            )
                        }
                        Text("账号 $username", color = SettingsMuted, style = MaterialTheme.typography.bodySmall)
                        Text("邮箱 $maskedEmail", color = SettingsMuted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            if (editingNickname) {
                HorizontalDivider(color = Color(0xFFF0F2F5))
                OutlinedTextField(
                    value = nickname,
                    onValueChange = { nickname = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("昵称") },
                    singleLine = true,
                    colors = fieldColors
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            editingNickname = false
                            nickname = prefs.getString("nickname", "").orEmpty()
                        },
                        modifier = Modifier.weight(1f).height(42.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("取消") }
                    Button(
                        onClick = { saveNickname() },
                        modifier = Modifier.weight(1f).height(42.dp),
                        enabled = !loading,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF242424),
                            contentColor = Color.White
                        )
                    ) {
                        if (loading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                        else Text("保存")
                    }
                }
            }
        }

        OutlinedButton(
            onClick = onLogout,
            modifier = Modifier.fillMaxWidth().height(46.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = Color(0xFF343434),
                containerColor = Color.White
            )
        ) {
            Icon(Icons.Default.Logout, null, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(7.dp))
            Text("退出登录")
        }


        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Email, null, tint = SettingsAccent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("邮箱绑定", color = Color(0xFF202B39), fontWeight = FontWeight.Bold)
            }
            Text(
                if (emailBound) "当前邮箱：$maskedEmail" else "绑定邮箱后可用于验证码改密",
                color = SettingsMuted,
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(newEmail, { newEmail = it }, Modifier.fillMaxWidth(), label = { Text("新邮箱地址") }, singleLine = true, colors = fieldColors)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    emailVerifyCode, { emailVerifyCode = it }, Modifier.weight(1f),
                    label = { Text("邮箱验证码") }, singleLine = true, colors = fieldColors
                )
                OutlinedButton(
                    onClick = {
                        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(newEmail.trim()).matches()) flash("请输入正确的新邮箱", false)
                        else {
                            sendingEmailCode = true
                            scope.launch {
                                val config = StartupDataCache.loadAppConfig(context, force = true)
                                    ?: StartupDataCache.cachedAppConfig(context)
                                val wait = (config?.emailSendInterval ?: 60).coerceIn(0, 3600)
                                runCatching { CmsClient.api.sendBindEmailCode("email", newEmail.trim()) }.onSuccess { response ->
                                    val body = response.body()
                                    val ok = response.isSuccessful && body?.code == 1
                                    val errorText = body?.msg ?: runCatching { response.errorBody()?.string() }.getOrNull()
                                    flash(body?.msg ?: if (ok) "验证码已发送" else "验证码发送失败", ok)
                                    emailCooldown = when {
                                        ok -> (body?.retryAfterSeconds ?: 0).coerceIn(0, 3600)
                                        (body?.retryAfterSeconds ?: 0) > 0 -> body!!.retryAfterSeconds.coerceIn(1, 3600)
                                        else -> serverSendRateLimitCooldown(errorText, wait)
                                    }
                                }.onFailure { flash(it.message ?: "验证码发送失败", false) }
                                sendingEmailCode = false
                                }
                            }
                    },
                    enabled = !sendingEmailCode && emailCooldown == 0 && !loading,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = Color(0xFF315E8A),
                        disabledContentColor = Color(0xFF52647A),
                        containerColor = Color(0xFFEAF1FA)
                    )
                ) {
                    if (sendingEmailCode) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF315E8A))
                    else Text(if (emailCooldown > 0) "${emailCooldown}s" else "获取验证码",
                        color = Color(0xFF315E8A), fontWeight = FontWeight.SemiBold)
                }
            }
            Button(
                onClick = {
                    if (!android.util.Patterns.EMAIL_ADDRESS.matcher(newEmail.trim()).matches() || emailVerifyCode.isBlank()) {
                        flash("请填写正确的新邮箱和验证码", false)
                    } else {
                        loading = true
                        scope.launch {
                            runCatching { CmsClient.api.bindEmail("email", newEmail.trim(), emailVerifyCode.trim()) }.onSuccess { response ->
                                val body = response.body()
                                if (response.isSuccessful && body?.code == 1) {
                                    currentEmail = newEmail.trim()
                                    newEmail = ""; emailVerifyCode = ""
                                    flash(body.msg ?: "邮箱更换成功")
                                } else flash(body?.msg ?: "邮箱更换失败", false)
                            }.onFailure { flash(it.message ?: "网络请求失败", false) }
                            loading = false
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(46.dp),
                enabled = !loading && newEmail.isNotBlank() && emailVerifyCode.isNotBlank(),
                shape = RoundedCornerShape(12.dp)
            ) { Text("验证并更换邮箱") }
        }

        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Lock, null, tint = SettingsAccent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("修改密码", color = Color(0xFF202B39), fontWeight = FontWeight.Bold)
            }
            Text(
                if (passwordVerifyMode == "email") "验证方式：绑定邮箱验证码" else "验证方式：当前密码",
                color = SettingsMuted,
                style = MaterialTheme.typography.bodySmall
            )
            if (passwordVerifyMode == "old") {
                OutlinedTextField(
                    oldPassword, { oldPassword = it }, Modifier.fillMaxWidth(),
                    label = { Text("当前密码") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), colors = fieldColors
                )
            } else {
                Text(
                    if (!emailBound) "请先绑定邮箱后再用验证码改密" else "验证码将发送至 $maskedEmail",
                    color = SettingsMuted,
                    style = MaterialTheme.typography.bodySmall
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        passwordEmailCode, { passwordEmailCode = it }, Modifier.weight(1f),
                        label = { Text("邮箱验证码") }, singleLine = true, colors = fieldColors
                    )
                    OutlinedButton(
                        onClick = {
                            if (!emailBound) flash("请先绑定邮箱", false)
                            else {
                                sendingPasswordCode = true
                                scope.launch {
                                    val config = StartupDataCache.loadAppConfig(context, force = true)
                                        ?: StartupDataCache.cachedAppConfig(context)
                                    val wait = (config?.emailSendInterval ?: 60).coerceIn(0, 3600)
                                    runCatching { CmsClient.api.sendPasswordCode() }.onSuccess { response ->
                                        val body = response.body()
                                        val ok = response.isSuccessful && body?.code == 1
                                        val errorText = body?.msg ?: runCatching { response.errorBody()?.string() }.getOrNull()
                                        flash(body?.msg ?: if (ok) "验证码已发送" else "验证码发送失败", ok)
                                        passwordCodeCooldown = when {
                                            ok -> (body?.retryAfterSeconds ?: 0).coerceIn(0, 3600)
                                            (body?.retryAfterSeconds ?: 0) > 0 -> body!!.retryAfterSeconds.coerceIn(1, 3600)
                                            else -> serverSendRateLimitCooldown(errorText, wait)
                                        }
                                    }.onFailure { flash(it.message ?: "验证码发送失败", false) }
                                    sendingPasswordCode = false
                                    }
                                }
                        },
                        enabled = !sendingPasswordCode && passwordCodeCooldown == 0 && !loading,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = Color(0xFF315E8A),
                            disabledContentColor = Color(0xFF52647A),
                            containerColor = Color(0xFFEAF1FA)
                        )
                    ) {
                        if (sendingPasswordCode) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF315E8A))
                        else Text(if (passwordCodeCooldown > 0) "${passwordCodeCooldown}s" else "获取验证码",
                            color = Color(0xFF315E8A), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            OutlinedTextField(
                newPassword, { newPassword = it }, Modifier.fillMaxWidth(),
                label = { Text("新密码（至少 6 位）") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), colors = fieldColors
            )
            OutlinedTextField(
                confirmPassword, { confirmPassword = it }, Modifier.fillMaxWidth(),
                label = { Text("确认新密码") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), colors = fieldColors
            )
            Button(
                onClick = {
                    when {
                        newPassword.length < 6 -> flash("新密码至少需要 6 位", false)
                        newPassword != confirmPassword -> flash("两次新密码不一致", false)
                        passwordVerifyMode == "old" && oldPassword.isBlank() -> flash("请输入当前密码", false)
                        passwordVerifyMode == "email" && passwordEmailCode.isBlank() -> flash("请输入邮箱验证码", false)
                        else -> {
                            loading = true
                            scope.launch {
                                runCatching {
                                    val response = CmsClient.api.changePassword(
                                        passwordVerifyMode, oldPassword, passwordEmailCode, newPassword, confirmPassword
                                    )
                                    val body = response.body()
                                    if (response.isSuccessful && body?.code == 1) {
                                        flash(body.msg ?: "密码修改成功")
                                        oldPassword = ""; passwordEmailCode = ""; newPassword = ""; confirmPassword = ""
                                    } else flash(body?.msg ?: "密码修改失败", false)
                                }.onFailure { flash(it.message ?: "网络请求失败", false) }
                                loading = false
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(46.dp),
                enabled = !loading,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF242424),
                    contentColor = Color.White
                )
            ) {
                if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                else Text("更新密码")
            }
        }

        Spacer(Modifier.height(16.dp))
    }
    if (message.isNotBlank()) {
        Popup(
            alignment = Alignment.BottomCenter,
            properties = androidx.compose.ui.window.PopupProperties(focusable = false)
        ) {
            AnimatedVisibility(
                visible = message.isNotBlank(),
                enter = fadeIn(tween(180)) + slideInVertically(initialOffsetY = { it / 2 }),
                exit = fadeOut(tween(180)) + slideOutVertically(targetOffsetY = { it / 2 })
            ) {
                Row(
                    Modifier.padding(horizontal = 22.dp, vertical = 30.dp)
                        .shadow(14.dp, RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White)
                        .border(1.dp, if (messageOk) Color(0xFFDCEDE3) else Color(0xFFF2DEDE), RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(30.dp).clip(RoundedCornerShape(10.dp))
                            .background(if (messageOk) Color(0xFFEAF6EF) else Color(0xFFFFEEEE)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (messageOk) Icons.Default.CheckCircle else Icons.Default.Warning,
                            null,
                            tint = if (messageOk) Color(0xFF238653) else Color(0xFFC34B4B),
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(message, color = Color(0xFF263342), style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.widthIn(max = 290.dp))
                }
            }
        }
    }
}
