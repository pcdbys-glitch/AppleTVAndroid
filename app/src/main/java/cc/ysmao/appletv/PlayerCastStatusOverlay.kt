package cc.ysmao.appletv

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun PlayerCastStatusOverlay(
    device: DlnaDevice?,
    message: String,
    episodeName: String,
    onEndCast: () -> Unit
) {
    if (device == null) return
    Box(
        Modifier.fillMaxSize().zIndex(100f).background(Color(0xFF101820)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Icon(Icons.Default.Cast, contentDescription = null,
                tint = Color(0xFF8FC5FF), modifier = Modifier.size(36.dp))
            Text("正在投屏", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Text(device.name, color = Color(0xFFCBD5E1), fontSize = 13.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(episodeName, color = Color(0xFF94A3B8), fontSize = 12.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (message.isNotBlank()) {
                Text(message, color = Color(0xFF94A3B8), fontSize = 11.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
        IconButton(
            onClick = onEndCast,
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(44.dp)
        ) {
            Icon(
                Icons.Default.Close,
                contentDescription = "结束投屏",
                tint = Color.White,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}
