package cc.ysmao.appletv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

@Composable
internal fun PlayerEpisodeSourceControls(
    embedded: Boolean,
    episodes: List<PlayEpisode>,
    index: Int,
    onEpisodeIndexChange: (Int) -> Unit,
    selectedIndex: Int,
    onEpisodeSelected: (Int) -> Unit,
    episodeRows: List<List<PlayEpisode>>,
    episodeListState: LazyListState,
    episodeListHeight: Dp,
    episodeDescending: Boolean,
    onEpisodeDescendingChange: (Boolean) -> Unit,
    playerPanel: String,
    onPlayerPanelChange: (String) -> Unit,
    sourceOptions: List<PlaySource>,
    sourceDialog: Boolean,
    onSourceDialogChange: (Boolean) -> Unit,
    selectedSourceIndex: Int,
    onSourceSelected: (Int) -> Unit,
    onControlsVisible: (Boolean) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!embedded && episodes.size > 1) {
                                IconButton(
                                    onClick = { if (index > 0) { onEpisodeIndexChange(index - 1); onControlsVisible(true) } },
                                    enabled = index > 0,
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(Icons.Default.ChevronLeft, contentDescription = "上一集",
                                        tint = if (index > 0) Color.White else Color(0xFF777777))
                                }
                                IconButton(
                                    onClick = { if (index < episodes.lastIndex) { onEpisodeIndexChange(index + 1); onControlsVisible(true) } },
                                    enabled = index < episodes.lastIndex,
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(Icons.Default.ChevronRight, contentDescription = "下一集",
                                        tint = if (index < episodes.lastIndex) Color.White else Color(0xFF777777))
                                }
                            }
                            if (!embedded && episodes.isNotEmpty()) {
                                Box {
                                    TextButton(
                                        onClick = { onPlayerPanelChange(if (playerPanel == "episodes") "" else "episodes") },
                                        contentPadding = PaddingValues(horizontal = 4.dp)
                                    ) {
                                        Icon(Icons.Default.VideoLibrary, null, tint = Color.White,
                                            modifier = Modifier.size(if (embedded) 17.dp else 20.dp))
                                        Text("选集", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                    }
                                    if (playerPanel == "episodes") Popup(
                                        onDismissRequest = { onPlayerPanelChange("") },
                                        popupPositionProvider = object : androidx.compose.ui.window.PopupPositionProvider {
                                            override fun calculatePosition(
                                                anchorBounds: androidx.compose.ui.unit.IntRect,
                                                windowSize: androidx.compose.ui.unit.IntSize,
                                                layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                                                popupContentSize: androidx.compose.ui.unit.IntSize
                                            ): androidx.compose.ui.unit.IntOffset {
                                                val x = (anchorBounds.right - popupContentSize.width)
                                                    .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                                                val below = anchorBounds.bottom
                                                val above = anchorBounds.top - popupContentSize.height
                                                val y = if (below + popupContentSize.height <= windowSize.height) below
                                                    else above.coerceAtLeast(0)
                                                return androidx.compose.ui.unit.IntOffset(x, y)
                                            }
                                        },
                                        properties = androidx.compose.ui.window.PopupProperties(
                                            focusable = true,
                                            dismissOnBackPress = true,
                                            dismissOnClickOutside = true
                                        )
                                    ) {
                                        Surface(
                                            modifier = Modifier.width(300.dp).heightIn(max = 340.dp),
                                            shape = RoundedCornerShape(12.dp),
                                            color = Color(0xFF18212C),
                                            shadowElevation = 16.dp
                                        ) {
                                            Column(Modifier.fillMaxWidth()) {
                                                Row(
                                                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text("选择集数", color = Color.White, modifier = Modifier.weight(1f))
                                                    TextButton(onClick = { onEpisodeDescendingChange(!episodeDescending) }) {
                                                        Text(if (episodeDescending) "倒序" else "正序", color = ModernAccent)
                                                    }
                                                }
                                                LazyColumn(
                                                    state = episodeListState,
                                                    modifier = Modifier.fillMaxWidth().height(episodeListHeight),
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    items(episodeRows.size) { rowIndex ->
                                                        val row = episodeRows[rowIndex]
                                                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                            row.forEach { ep ->
                                                                val epIndex = episodes.indexOf(ep)
                                                                val selected = epIndex == selectedIndex
                                                                Surface(
                                                                    Modifier.weight(1f).padding(vertical = 3.dp).height(38.dp).clickable {
                                                                        onEpisodeIndexChange(epIndex)
                                                                        onEpisodeSelected(epIndex)
                                                                        onPlayerPanelChange("")
                                                                        onControlsVisible(true)
                                                                    },
                                                                    shape = RoundedCornerShape(9.dp),
                                                                    color = if (selected) Color(0xFF183B59) else Color(0xFF252D38)
                                                                ) {
                                                                    Box(contentAlignment = Alignment.Center) {
                                                                        Text(
                                                                            ep.name,
                                                                            modifier = Modifier.fillMaxWidth().then(
                                                                                if (selected) Modifier.basicMarquee(
                                                                                    iterations = Int.MAX_VALUE,
                                                                                    initialDelayMillis = 900,
                                                                                    repeatDelayMillis = 900
                                                                                ) else Modifier
                                                                            ),
                                                                            color = if (selected) ModernAccent else Color.White,
                                                                            style = MaterialTheme.typography.labelSmall,
                                                                            maxLines = 1,
                                                                            softWrap = false,
                                                                            textAlign = TextAlign.Center
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            if (!embedded && sourceOptions.size > 1) {
                                TextButton(
                                    onClick = {
                                        onSourceDialogChange(true)
                                        onPlayerPanelChange("source")
                                        onControlsVisible(true)
                                    },
                                    contentPadding = PaddingValues(horizontal = 4.dp)
                                ) {
                                    Text("线路", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            if (sourceDialog) Dialog(
                                onDismissRequest = { onSourceDialogChange(false); onPlayerPanelChange("") }
                            ) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(0.9f).widthIn(max = 360.dp),
                                    shape = RoundedCornerShape(20.dp),
                                    color = Color(0xFF20242B),
                                    shadowElevation = 20.dp
                                ) {
                                    Column(
                                        Modifier.fillMaxWidth().padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                "选择播放线路",
                                                color = Color.White, fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = { onSourceDialogChange(false); onPlayerPanelChange("") },
                                                modifier = Modifier.size(30.dp)
                                            ) {
                                                Icon(Icons.Default.Close, null,
                                                    tint = Color(0xFFADB5C0), modifier = Modifier.size(18.dp))
                                            }
                                        }
                                        Column(
                                            Modifier.fillMaxWidth().heightIn(max = 320.dp)
                                                .verticalScroll(rememberScrollState()),
                                            verticalArrangement = Arrangement.spacedBy(7.dp)
                                        ) {
                                            sourceOptions.forEachIndexed { sourceIndex, source ->
                                                val selected = sourceIndex == selectedSourceIndex
                                                Surface(
                                                    modifier = Modifier.fillMaxWidth().clickable {
                                                        // Route through the shared matcher. Matching episodes continue
                                                        // immediately; unmatched episodes enter explicit manual selection.
                                                        onSourceSelected(sourceIndex)
                                                        onSourceDialogChange(false)
                                                        onPlayerPanelChange("")
                                                        onControlsVisible(true)
                                                    },
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = if (selected) Color(0xFF293D38) else Color(0xFF2A2F38),
                                                    border = if (selected) androidx.compose.foundation.BorderStroke(
                                                        1.dp, Color(0xFF43B987)
                                                    ) else null
                                                ) {
                                                    Row(
                                                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 11.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                            Text(source.name, color = Color.White,
                                                                fontSize = 14.sp,
                                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                            Text("${source.episodes.size} 集", color = Color(0xFF9EA8B5),
                                                                fontSize = 11.sp)
                                                        }
                                                        Icon(Icons.Default.ChevronRight, null,
                                                            tint = Color(0xFF8993A0), modifier = Modifier.size(18.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
    }
}
