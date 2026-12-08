package com.markpeek.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.markpeek.HistoryItem
import com.markpeek.R
import com.markpeek.ui.GlassColors
import com.markpeek.ui.glassHighlight
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 主页（2026-10-17 Compose 玻璃化重写）：历史阅读记录列表。
 *
 * 结构（统一玻璃设计）：
 *  - 内容捕获层：LazyColumn（纯 Compose 内容，滚动时自动重录采样层；层内自带不透明底色）
 *  - 悬浮件（捕获层之外）：玻璃标题胶囊 / 玻璃 FAB / 多选玻璃底栏
 */
@Composable
fun HomeScreen(
    history: List<HistoryItem>,
    onOpenItem: (HistoryItem) -> Unit,
    onDeleteItems: (List<HistoryItem>) -> Unit,
    onPickFile: () -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val backdrop = rememberLayerBackdrop()

    // ── 多选状态 ──
    var multiSelect by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf<Int>() }

    // 列表变化（如删除后）时清理失效选择；空选自动退出多选
    LaunchedEffect(history) {
        selectedIds.removeAll { id -> history.none { it.id == id } }
        if (multiSelect && selectedIds.isEmpty()) multiSelect = false
    }

    // 多选态下系统返回：先退出多选
    BackHandler(enabled = multiSelect) {
        selectedIds.clear()
        multiSelect = false
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(
        Modifier
            .fillMaxSize()
            .background(if (dark) Color(0xFF121212) else Color(0xFFF5F7FA))
    ) {
        // ── 内容捕获层：历史列表 / 空状态 ──
        Box(
            Modifier
                .fillMaxSize()
                .layerBackdrop(backdrop)
                // 底色必须画在 layerBackdrop 之后（录制的是其后修饰符链）——采样不透明，
                // 否则玻璃身后锐利内容透出 + 模糊采样叠加 = 重影脏斑
                .background(if (dark) Color(0xFF121212) else Color(0xFFF5F7FA))
        ) {
            if (history.isEmpty()) {
                EmptyState(dark)
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        top = 56.dp + statusBarTop + 8.dp,
                        bottom = 108.dp
                    )
                ) {
                    items(history, key = { it.id }) { item ->
                        val selected = selectedIds.contains(item.id)
                        HistoryCard(
                            item = item,
                            dark = dark,
                            multiSelect = multiSelect,
                            selected = selected,
                            onClick = {
                                if (multiSelect) {
                                    if (selectedIds.contains(item.id)) selectedIds.remove(item.id)
                                    else selectedIds.add(item.id)
                                    if (selectedIds.isEmpty()) multiSelect = false
                                } else {
                                    onOpenItem(item)
                                }
                            },
                            onLongClick = {
                                if (!multiSelect) {
                                    multiSelect = true
                                    selectedIds.clear()
                                    selectedIds.add(item.id)
                                }
                            }
                        )
                    }
                }
            }
        }

        // ── 玻璃标题胶囊（小胶囊不占整行，左上角） ──
        Box(
            Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 16.dp, top = 6.dp)
        ) {
            HomeTopBar(
                title = stringResource(R.string.title_history),
                backdrop = backdrop,
                dark = dark
            )
        }

        // ── 玻璃 FAB（多选时隐藏） ──
        if (!multiSelect) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 20.dp, bottom = 20.dp)
            ) {
                GlassFab(
                    backdrop = backdrop,
                    dark = dark,
                    onClick = onPickFile
                )
            }
        }

        // ── 多选操作栏（底部玻璃条） ──
        if (multiSelect) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(start = 8.dp, end = 8.dp, bottom = 10.dp)
            ) {
                SelectionBar(
                    backdrop = backdrop,
                    dark = dark,
                    allSelected = history.isNotEmpty() && selectedIds.size == history.size,
                    selectedCount = selectedIds.size,
                    onSelectAllToggle = {
                        if (selectedIds.size == history.size) {
                            selectedIds.clear()
                            multiSelect = false
                        } else {
                            selectedIds.clear()
                            selectedIds.addAll(history.map { it.id })
                        }
                    },
                    onDelete = {
                        val selected = history.filter { selectedIds.contains(it.id) }
                        onDeleteItems(selected)
                    }
                )
            }
        }
    }
}

/**
 * 玻璃标题胶囊（2026-10-24：小胶囊不占整行）。
 *
 * 玻璃口径（2026-10-20 定版）：vibrancy + blur(2dp) + lens(12,24)、
 * 无深度无色散、近透明白膜——否决口径 blur(12dp)+lens(24,24)+色散 在实机上过糊，勿改回。
 * 多选计数不在这里显示，底部多选栏已有。
 */
@Composable
private fun HomeTopBar(
    title: String,
    backdrop: Backdrop,
    dark: Boolean,
) {
    val fg = if (dark) GlassColors.DarkForeground else GlassColors.LightForeground
    val shape = RoundedCornerShape(16.dp)

    Row(
        Modifier
            .drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    vibrancy()
                    blur(2f.dp.toPx())
                    lens(12f.dp.toPx(), 24f.dp.toPx())
                },
                highlight = { glassHighlight() },
                onDrawSurface = {
                    drawRect(if (dark) GlassColors.DarkSurface else GlassColors.LightSurface)
                }
            )
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            maxLines = 1,
            color = fg,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/** 玻璃 FAB：圆形玻璃钮 + 加号 */
@Composable
private fun GlassFab(
    backdrop: Backdrop,
    dark: Boolean,
    onClick: () -> Unit,
) {
    val fg = if (dark) GlassColors.DarkForeground else GlassColors.LightForeground

    Box(
        Modifier
            .size(56.dp)
            .drawBackdrop(
                backdrop = backdrop,
                shape = { CircleShape },
                effects = {
                    vibrancy()
                    blur(2f.dp.toPx())
                    lens(12f.dp.toPx(), 24f.dp.toPx())
                },
                highlight = { glassHighlight() },
                onDrawSurface = {
                    drawRect(if (dark) GlassColors.DarkSurface else GlassColors.LightSurface)
                }
            )
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.open_file), tint = fg, modifier = Modifier.size(26.dp))
    }
}

/** 多选操作栏：全选 / 已选数 / 删除（底部玻璃条） */
@Composable
private fun SelectionBar(
    backdrop: Backdrop,
    dark: Boolean,
    allSelected: Boolean,
    selectedCount: Int,
    onSelectAllToggle: () -> Unit,
    onDelete: () -> Unit,
) {
    val fg = if (dark) GlassColors.DarkForeground else GlassColors.LightForeground
    val accent = if (dark) Color(0xFF64B5F6) else Color(0xFF1976D2)
    val danger = if (dark) Color(0xFFEF5350) else Color(0xFFE53935)
    val shape = RoundedCornerShape(16.dp)

    Row(
        Modifier
            .fillMaxWidth()
            .drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    vibrancy()
                    blur(2f.dp.toPx())
                    lens(12f.dp.toPx(), 24f.dp.toPx())
                },
                highlight = { glassHighlight() },
                onDrawSurface = {
                    drawRect(if (dark) GlassColors.DarkSurface else GlassColors.LightSurface)
                }
            )
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onSelectAllToggle)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Text(
                text = if (allSelected) "取消全选" else "全选",
                color = accent,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Text(
            text = "已选 $selectedCount 项",
            modifier = Modifier.weight(1f),
            color = fg.copy(alpha = 0.7f),
            fontSize = 14.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        Box(
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onDelete)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Text(
                text = "删除",
                color = danger,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/** 空状态：图标 + 两行提示 */
@Composable
private fun EmptyState(dark: Boolean) {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
    ) {
        Box(
            Modifier
                .size(80.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(if (dark) Color(0xFF1E3A5F) else Color(0xFFE3F2FD)),
            contentAlignment = Alignment.Center
        ) {
            Text("📄", fontSize = 40.sp)
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.no_history),
            color = if (dark) Color(0xFFE6E6E6) else Color(0xFF1A1A2E),
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.tap_to_open),
            color = if (dark) Color(0xFFA0A6B0) else Color(0xFF6B7280),
            fontSize = 14.sp
        )
    }
}

/** 历史卡片（原有卡片样式的 Compose 版：半透明卡面 + 文件徽章 + 标题/时间 + 箭头或勾选） */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HistoryCard(
    item: HistoryItem,
    dark: Boolean,
    multiSelect: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    val accent = if (dark) Color(0xFF64B5F6) else Color(0xFF1976D2)

    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(shape)
            .background(
                when {
                    selected -> if (dark) Color(0x4D1976D2) else Color(0x331976D2)
                    else -> if (dark) Color(0xCC1E1E1E) else Color(0xCCFFFFFF)
                }
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 文件类型徽章
        Box(
            Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (!item.isAvailable) {
                        if (dark) Color(0xFF2A2A2A) else Color(0xFFE5E7EB)
                    } else {
                        if (dark) Color(0xFF1E3A5F) else Color(0xFFE3F2FD)
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = fileExtLabel(item.fileName),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = if (item.isAvailable) accent else (if (dark) Color(0xFF6B7280) else Color(0xFF9CA3AF))
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.fileName,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (item.isAvailable) {
                    if (dark) Color(0xFFE6E6E6) else Color(0xFF1A1A2E)
                } else {
                    if (dark) Color(0xFF6B7280) else Color(0xFF9CA3AF)
                },
                textDecoration = if (item.isAvailable) null else TextDecoration.LineThrough
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = relativeTime(item.lastReadTime),
                fontSize = 13.sp,
                color = if (dark) Color(0xFFA0A6B0) else Color(0xFF6B7280)
            )
        }
        Spacer(Modifier.width(8.dp))
        if (multiSelect) {
            Icon(
                imageVector = if (selected) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (selected) accent else (if (dark) Color(0xFF6B7280) else Color(0xFF9CA3AF)),
                modifier = Modifier.size(22.dp)
            )
        } else {
            Text(
                text = "›",
                fontSize = 20.sp,
                color = if (dark) Color(0xFF6B7280) else Color(0xFF9CA3AF)
            )
        }
    }
}

/** 文件类型徽章文字：扩展名前两个字符 */
private fun fileExtLabel(fileName: String): String {
    val dot = fileName.lastIndexOf('.')
    return if (dot >= 0 && dot < fileName.length - 1) {
        fileName.substring(dot + 1).take(2).uppercase()
    } else {
        "MD"
    }
}

/** 相对时间 */
private fun relativeTime(timestamp: Long): String {
    val diff = System.currentTimeMillis() - timestamp
    return when {
        diff < 60_000 -> "刚刚"
        diff < 3600_000 -> "${diff / 60_000}分钟前"
        diff < 86400_000 -> "${diff / 3600_000}小时前"
        diff < 604800_000 -> "${diff / 86400_000}天前"
        else -> SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))
    }
}
