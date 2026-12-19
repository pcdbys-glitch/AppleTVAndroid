package cc.ysmao.appletv

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup

internal object AccountUiColors {
    val Page = Color(0xFFF6F7F9)
    val Card = Color.White
    val Ink = Color(0xFF1D2735)
    val Muted = Color(0xFF687383)
    val Input = Color(0xFFF7F9FC)
    val Border = Color(0xFFE7EBF0)
    val Focus = Color(0xFF2878D0)
    val Primary = Color(0xFF1D2735)
    val CodeBackground = Color(0xFFEAF1FA)
    val CodeText = Color(0xFF315E8A)
    val DangerBackground = Color(0xFFFFF1F1)
    val DangerText = Color(0xFFC34B4B)
    val ToastSuccess = Color(0xFF238653)
    val ToastSuccessBg = Color(0xFFEAF6EF)
    val ToastErrorBg = Color(0xFFFFEEEE)
    val ToastSuccessBorder = Color(0xFFDCEDE3)
    val ToastErrorBorder = Color(0xFFF2DEDE)
    val ToastText = Color(0xFF263342)
}

@Composable
internal fun AccountToast(message: String, ok: Boolean) {
    if (message.isBlank()) return
    Popup(
        alignment = Alignment.BottomCenter,
        properties = androidx.compose.ui.window.PopupProperties(focusable = false)
    ) {
        AnimatedVisibility(
            visible = message.isNotBlank(),
            enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 })
        ) {
            Row(
                Modifier.padding(horizontal = 22.dp, vertical = 30.dp)
                    .shadow(14.dp, RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .background(AccountUiColors.Card)
                    .border(
                        1.dp,
                        if (ok) AccountUiColors.ToastSuccessBorder else AccountUiColors.ToastErrorBorder,
                        RoundedCornerShape(16.dp)
                    )
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(30.dp).clip(RoundedCornerShape(10.dp))
                        .background(if (ok) AccountUiColors.ToastSuccessBg else AccountUiColors.ToastErrorBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (ok) Icons.Default.CheckCircle else Icons.Default.Warning,
                        null,
                        tint = if (ok) AccountUiColors.ToastSuccess else AccountUiColors.DangerText,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    message,
                    color = AccountUiColors.ToastText,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.widthIn(max = 290.dp)
                )
            }
        }
    }
}

@Composable
internal fun AccountTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    colors: TextFieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = AccountUiColors.Focus,
        unfocusedBorderColor = AccountUiColors.Border,
        focusedContainerColor = AccountUiColors.Input,
        unfocusedContainerColor = AccountUiColors.Input
    ),
    leadingIcon: (@Composable () -> Unit)? = null
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = AccountUiColors.Muted, style = MaterialTheme.typography.labelMedium)
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(13.dp),
            colors = colors,
            leadingIcon = leadingIcon
        )
    }
}

@Composable
internal fun AccountPasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    colors: TextFieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = AccountUiColors.Focus,
        unfocusedBorderColor = AccountUiColors.Border,
        focusedContainerColor = AccountUiColors.Input,
        unfocusedContainerColor = AccountUiColors.Input
    ),
    leadingIcon: (@Composable () -> Unit)? = null
) {
    var visible by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = AccountUiColors.Muted, style = MaterialTheme.typography.labelMedium)
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(13.dp),
            colors = colors,
            leadingIcon = leadingIcon,
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                        if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = if (visible) "隐藏密码" else "显示密码"
                    )
                }
            }
        )
    }
}
