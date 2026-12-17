package cc.ysmao.appletv

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch


@Composable
fun SvipCrownAvatar(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val violet = Color(0xFF7054B5)
        val bright = Color(0xFFC7B4FF)
        drawCircle(
            color = Color(0xFF9B83E0),
            radius = w * 0.47f,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = w * 0.055f)
        )
        val diamond = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.50f, h * 0.12f)
            lineTo(w * 0.82f, h * 0.43f)
            lineTo(w * 0.50f, h * 0.84f)
            lineTo(w * 0.18f, h * 0.43f)
            close()
        }
        drawPath(diamond, color = bright)
        drawLine(
            color = violet,
            start = androidx.compose.ui.geometry.Offset(w * 0.18f, h * 0.43f),
            end = androidx.compose.ui.geometry.Offset(w * 0.82f, h * 0.43f),
            strokeWidth = w * 0.045f
        )
        drawLine(
            color = violet.copy(alpha = 0.75f),
            start = androidx.compose.ui.geometry.Offset(w * 0.50f, h * 0.12f),
            end = androidx.compose.ui.geometry.Offset(w * 0.50f, h * 0.84f),
            strokeWidth = w * 0.035f
        )
        drawCircle(color = Color.White, radius = w * 0.045f, center = androidx.compose.ui.geometry.Offset(w * 0.50f, h * 0.43f))
    }
}

@Composable
fun VipCrownAvatar(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val gold = Color(0xFFB77B1C)
        val brightGold = Color(0xFFE0B04F)
        drawCircle(
            color = Color(0xFFD69B35),
            radius = w * 0.47f,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = w * 0.055f)
        )
        val crown = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.17f, h * 0.32f)
            lineTo(w * 0.36f, h * 0.49f)
            lineTo(w * 0.50f, h * 0.19f)
            lineTo(w * 0.65f, h * 0.49f)
            lineTo(w * 0.83f, h * 0.32f)
            lineTo(w * 0.75f, h * 0.72f)
            lineTo(w * 0.25f, h * 0.72f)
            close()
        }
        drawPath(crown, color = brightGold)
        drawRoundRect(
            color = gold,
            topLeft = androidx.compose.ui.geometry.Offset(w * 0.25f, h * 0.68f),
            size = androidx.compose.ui.geometry.Size(w * 0.50f, h * 0.13f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.05f, w * 0.05f)
        )
        listOf(
            androidx.compose.ui.geometry.Offset(w * 0.17f, h * 0.30f),
            androidx.compose.ui.geometry.Offset(w * 0.50f, h * 0.17f),
            androidx.compose.ui.geometry.Offset(w * 0.83f, h * 0.30f)
        ).forEach {
            drawCircle(color = Color(0xFFFFD979), radius = w * 0.065f, center = it)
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
    var vipAppearance by remember { mutableStateOf(false) }
    var svipAppearance by remember { mutableStateOf(false) }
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
            vipAppearance = config.vipAvatarEnabled == 1 && memberData?.isVip == true
            svipAppearance = vipAppearance && memberData?.memberType != "experience"
        }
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

        // 名称卡片：回到简洁白卡，铅笔改昵称
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(58.dp).clip(RoundedCornerShape(50))
                        .background(if (svipAppearance) Color(0xFFEDE8FF) else if (vipAppearance) Color(0xFFFFE8B8) else Color(0xFFE7F0FA))
                        .then(if (vipAppearance) Modifier.padding(2.dp).background(
                            if (svipAppearance) Color(0xFFEDE8FF) else Color(0xFFFFE8B8), RoundedCornerShape(50)
                        ) else Modifier),
                    contentAlignment = Alignment.Center
                ) {
                    if (vipAppearance) {
                        if (svipAppearance) SvipCrownAvatar(Modifier.size(40.dp))
                        else VipCrownAvatar(Modifier.size(40.dp))
                    } else {
                        Text(
                            displayName.take(1).ifBlank { "用" },
                            color = SettingsAccent,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            displayName,
                            color = if (svipAppearance) Color(0xFF6550A4) else if (vipAppearance) Color(0xFFB77B1C) else Color(0xFF1D2735),
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (vipAppearance) {
                            Spacer(Modifier.width(6.dp))
                            Surface(
                                color = if (svipAppearance) Color(0xFFEDE8FF) else Color(0xFFFFF1D2),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Text(
                                    if (svipAppearance) "SVIP" else "VIP",
                                    color = if (svipAppearance) Color(0xFF7054B5) else Color(0xFF9B6415),
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            Icons.Default.Edit,
                            contentDescription = "修改昵称",
                            tint = SettingsAccent,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable {
                                    editingNickname = !editingNickname
                                    if (!editingNickname) nickname = prefs.getString("nickname", "").orEmpty()
                                }
                        )
                    }
                    Text("账号 $username", color = SettingsMuted, style = MaterialTheme.typography.bodySmall)
                    Text("邮箱 $maskedEmail", color = SettingsMuted, style = MaterialTheme.typography.bodySmall)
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

        if (message.isNotBlank()) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(if (messageOk) Color(0xFFE8F6EE) else Color(0xFFFDECEC))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    if (messageOk) Icons.Default.CheckCircle else Icons.Default.Warning,
                    null,
                    tint = if (messageOk) Color(0xFF1F8A4C) else Color(0xFFC0392B),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    message,
                    color = if (messageOk) Color(0xFF1F5E3A) else Color(0xFF8A2B2B),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
            }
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
                                runCatching { CmsClient.api.sendBindEmailCode("email", newEmail.trim()) }.onSuccess { response ->
                                    val body = response.body()
                                    val ok = response.isSuccessful && body?.code == 1
                                    flash(body?.msg ?: if (ok) "验证码已发送" else "验证码发送失败", ok)
                                    if (ok) {
                                        val wait = StartupDataCache.cachedAppConfig(context)?.emailSendInterval ?: 60
                                        emailCooldown = wait.coerceIn(30, 600)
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
                    Text(when { sendingEmailCode -> "发送中"; emailCooldown > 0 -> "${emailCooldown}s"; else -> "获取验证码" },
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
                                    runCatching { CmsClient.api.sendPasswordCode() }.onSuccess { response ->
                                        val body = response.body()
                                        val ok = response.isSuccessful && body?.code == 1
                                        flash(body?.msg ?: if (ok) "验证码已发送" else "验证码发送失败", ok)
                                        if (ok) {
                                            val wait = runCatching { CmsClient.api.appConfig().data?.emailSendInterval ?: 60 }.getOrDefault(60)
                                            passwordCodeCooldown = wait.coerceIn(30, 600)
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
                        Text(when { sendingPasswordCode -> "发送中"; passwordCodeCooldown > 0 -> "${passwordCodeCooldown}s"; else -> "获取验证码" },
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
}
