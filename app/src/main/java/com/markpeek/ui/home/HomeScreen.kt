package com.markpeek.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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

// ── 搜索控件尺寸常量──

/** 搜索控件折叠态直径（约 44dp，同时是胶囊高度） */
private val SearchCollapsedSize = 44.dp

/** 展开态宽度下限：低于这个值输入区放不下几个字，胶囊就没有意义了 */
private val SearchExpandedMinWidth = 168.dp

/** 展开态宽度上限：大屏上别拉成一整条，保持"控件"感 */
private val SearchExpandedMaxWidth = 260.dp

/** 顶栏同一行两个玻璃件共用的上边距（标题胶囊与搜索控件必须一致，否则不"同一行"） */
private val TopBarTopPadding = 6.dp

/**
 * 主页（2026-10-17 Compose 玻璃化重写）：历史阅读记录列表。
 *
 * 结构（统一玻璃设计）：
 *  - 内容捕获层：LazyColumn（纯 Compose 内容，滚动时自动重录采样层；层内自带不透明底色）
 *  - 悬浮件（捕获层之外）：玻璃标题胶囊 / 玻璃搜索控件 / 玻璃 FAB / 多选玻璃底栏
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

    // ── 搜索状态──
    // searchExpanded 是唯一开关；宽度 / 圆角 / 图标切换 / 输入区淡入全部由它派生出的
    // 同一个弹簧进度驱动（见 GlassSearchControl），因此不存在"先长宽、再淡入"的第二段动画。
    val focusManager = LocalFocusManager.current
    var searchExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    // 过滤口径：只比对 fileName、大小写不敏感；查询两端空白不参与匹配（" a " 等同 "a"）
    val visibleHistory = remember(history, searchQuery) {
        val keyword = searchQuery.trim()
        if (keyword.isEmpty()) history
        else history.filter { it.fileName.contains(keyword, ignoreCase = true) }
    }

    // 取消按钮与系统返回键共用一套收起动作：清空查询 + 收起；键盘由控件失焦时一并收起
    val collapseSearch: () -> Unit = {
        searchExpanded = false
        searchQuery = ""
    }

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

    // 搜索展开时的系统返回：先收起搜索。
    // BackHandler 后声明者先响应，所以本条写在多选那条之后即可确定优先级；
    // 两者可能同时成立（搜索中长按进多选），这时先收搜索、再按一次才退出多选。
    BackHandler(enabled = searchExpanded) {
        collapseSearch()
    }

    // 展开态宽度：屏幕宽 − 左右 16dp 内边距 − 标题胶囊实测宽 − 8dp 间隙。
    // 展开以右端为锚"向左生长"，所以宽度必须先给左边标题让位：可用空间不够 168dp 下限时
    // 以可用空间为准（宁可用窄一点也不盖标题）；首帧容器宽还是 0，用折叠直径兜底避免出现负宽。
    val density = LocalDensity.current
    var containerWidthPx by remember { mutableStateOf(0) }
    var titleWidthPx by remember { mutableStateOf(0) }
    val searchExpandedWidth = with(density) {
        val available = containerWidthPx.toDp() - 32.dp - titleWidthPx.toDp() - 8.dp
        available
            .coerceIn(minOf(SearchExpandedMinWidth, available), SearchExpandedMaxWidth)
            .coerceAtLeast(SearchCollapsedSize)
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(
        Modifier
            .fillMaxSize()
            // 只为量一次容器宽（算搜索胶囊展开宽度），不改布局
            .onSizeChanged { containerWidthPx = it.width }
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
            } else if (visibleHistory.isEmpty()) {
                // 有历史但被搜索过滤空：一句简短提示，不另做页面
                SearchNoResult(dark)
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        top = 56.dp + statusBarTop + 8.dp,
                        bottom = 108.dp
                    )
                ) {
                    items(visibleHistory, key = { it.id }) { item ->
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
                                    // 搜索展开时也允许长按进多选；顺手收键盘，别让键盘盖住底部多选栏
                                    if (searchExpanded) focusManager.clearFocus()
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
                .padding(start = 16.dp, top = TopBarTopPadding)
        ) {
            HomeTopBar(
                title = stringResource(R.string.title_history),
                backdrop = backdrop,
                dark = dark,
                // 量标题实际宽度，供搜索胶囊算展开宽度（避免窄屏展开盖住标题）
                modifier = Modifier.onSizeChanged { titleWidthPx = it.width }
            )
        }

        // ── 玻璃搜索控件（与标题同一行、贴右端；未搜索时多选隐藏，搜索中保留） ──
        // 它必须待在 layerBackdrop 捕获层之外——玻璃件自身要采样捕获层，
        // 放进层内就是自己采样自己（自指），轻则花屏重则崩溃。
        // 搜索展开状态下长按可进多选，此时搜索框必须留着，否则控件会在长按瞬间凭空消失。
        if (!multiSelect || searchExpanded) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(end = 16.dp, top = TopBarTopPadding)
            ) {
                GlassSearchControl(
                    backdrop = backdrop,
                    dark = dark,
                    expanded = searchExpanded,
                    query = searchQuery,
                    expandedWidth = searchExpandedWidth,
                    onExpand = { searchExpanded = true },
                    onCollapse = collapseSearch,
                    onQueryChange = { searchQuery = it }
                )
            }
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
    modifier: Modifier = Modifier,
) {
    val fg = if (dark) GlassColors.DarkForeground else GlassColors.LightForeground
    val shape = RoundedCornerShape(16.dp)

    Row(
        modifier
            .height(SearchCollapsedSize)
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
            .padding(horizontal = 16.dp),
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

/**
 * 玻璃搜索控件：折叠态是 44dp 圆形玻璃钮（放大镜），
 * 展开态右端固定、向左长成胶囊，原放大镜位置换成取消（关闭）按钮，左侧是输入区。
 *
 * 为什么只用一个进度值驱动全部动效：
 *  - 宽度、输入区淡入、两个图标的交叉淡入/旋转都读同一个 `progress`（一条弹簧曲线），
 *    结构上就不可能出现"先长宽、再淡入"的两段感，宽度与圆角也不会互相脱节；
 *  - 圆角用 RoundedCornerShape(percent = 50)：44dp 宽时正好是正圆，变宽后自然成为胶囊，
 *    圆角恒等于高度一半（圆角随高度），所以圆角不需要单独做动画。
 *
 * 为什么控件必须留在 layerBackdrop 捕获层之外：
 * 它自身用 drawBackdrop 采样捕获层；一旦被放进捕获层内部就是自己采样自己（自指），
 * 轻则画面花掉重则崩溃。它和标题胶囊 / FAB / 多选栏一样，是层外的悬浮件。
 *
 * @param expanded 是否展开（唯一状态源，由 HomeScreen 持有，返回键/取消按钮都改它）
 * @param expandedWidth 展开后的总宽（含右侧图标位；由外层按可用宽度算好，窄屏不压标题）
 */
@Composable
private fun GlassSearchControl(
    backdrop: Backdrop,
    dark: Boolean,
    expanded: Boolean,
    query: String,
    expandedWidth: Dp,
    onExpand: () -> Unit,
    onCollapse: () -> Unit,
    onQueryChange: (String) -> Unit,
) {
    val fg = if (dark) GlassColors.DarkForeground else GlassColors.LightForeground
    val accent = if (dark) Color(0xFF64B5F6) else Color(0xFF1976D2)
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    // 圆角 = 高度一半：percent 形式让圆角按"当前尺寸"解析——44dp 宽时是正圆，变宽即胶囊。
    // 形状只创建一次，但 drawBackdrop 内部每帧按新的 size 重建 outline（percent 也随之重算），
    // 所以宽度动画期间圆角不会停留在旧尺寸上。
    val shape = remember { RoundedCornerShape(percent = 50) }

    // 唯一进度：0 = 圆形，1 = 胶囊。spring 取轻微欠阻尼（0.78）让收尾更"活"；进度随后被夹到
    // [0,1]，所以过冲既不会把胶囊拉得超过目标宽度去压左边标题，也不会让 alpha/旋转越界。
    val progress by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "searchExpand"
    )
    val p = progress.coerceIn(0f, 1f)
    // 宽度：外层是 TopEnd 对齐，右边缘被钉住 → 宽度变大就等于"从圆形往左长"
    val width = SearchCollapsedSize + (expandedWidth - SearchCollapsedSize) * p
    // 输入区淡入落在进度 0.35→1 这一段：宽度还很窄时文字若已全亮，会被圆头切掉半截
    val inputAlpha = ((p - 0.35f) / 0.65f).coerceIn(0f, 1f)

    LaunchedEffect(expanded) {
        if (expanded) {
            // 展开即聚焦 → IME 与宽度动画同时起步。
            // 此时输入框已进组合（同一帧 expanded 已为 true），FocusRequester 必定已挂到节点上。
            focusRequester.requestFocus()
        } else {
            // 取消按钮 / 返回键收起都汇到这里：失焦即收键盘（"收起键盘"就靠这句）
            focusManager.clearFocus()
        }
    }

    Row(
        Modifier
            .width(width)
            .height(SearchCollapsedSize)
            .drawBackdrop(
                backdrop = backdrop,
                // 圆角 = 高度一半：percent 形式让轮廓跟着当前尺寸算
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
            // 展开途中有几帧比文字窄，按玻璃形状裁掉溢出的字（只裁内容，不影响玻璃本体）
            .clip(shape),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 左：输入区。weight 占满"总宽 − 44dp 图标位"，总宽动画时它自动跟着长。
        Box(
            Modifier
                .weight(1f)
                .graphicsLayer { alpha = inputAlpha }
                .padding(start = 18.dp, end = 4.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            // 完全收起时把输入框移出组合：免得 0 宽输入框留在焦点树里当一个隐形焦点位
            if (expanded || p > 0.01f) {
                // 用 String 版 BasicTextField（本版 Compose 已标记 deprecated）：
                // 它是最直接的 value/onValueChange 单向数据流，正好对应"查询即过滤"，且不引入
                // TextFieldState / TextFieldDecorator 这类状态持有者。迁到 state 版需重构输入状态管理，
                // 暂沿用 String 版。
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    singleLine = true,
                    textStyle = TextStyle(color = fg, fontSize = 14.sp),
                    cursorBrush = SolidColor(accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) {
                                Text(
                                    text = "搜索文件名",
                                    color = fg.copy(alpha = 0.5f),
                                    fontSize = 14.sp,
                                    maxLines = 1
                                )
                            }
                            innerTextField()
                        }
                    }
                )
            }
        }
        // 右：图标位。位置在折叠/展开两态完全一致 —— 放大镜原地变取消按钮
        GlassSearchIconSlot(
            expanded = expanded,
            progress = p,
            fg = fg,
            onExpand = onExpand,
            onCollapse = onCollapse
        )
    }
}

/**
 * 搜索控件右端的 44dp 圆形触控区：折叠时是放大镜（点击展开），展开时是关闭图标（点取消）。
 *
 * 两个图标共用 [progress]：放大镜逆时针转出并淡出，关闭图标顺时针转入并淡入，
 * 所以图标切换与宽度动画同一条曲线，不会出现"胶囊到位了图标还在换"。
 */
@Composable
private fun GlassSearchIconSlot(
    expanded: Boolean,
    progress: Float,
    fg: Color,
    onExpand: () -> Unit,
    onCollapse: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // 与阅读页 GlassKey 同款按压回弹（0.86 / spring 900），保持全 App 手感一致
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.86f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 900f),
        label = "searchPress"
    )

    Box(
        Modifier
            .size(SearchCollapsedSize)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = { if (expanded) onCollapse() else onExpand() }
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.Search,
            // 无障碍：收起态读"搜索"，展开态交给关闭图标，避免两个图标都被念出来
            contentDescription = if (expanded) null else "搜索",
            tint = fg,
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer {
                    alpha = 1f - progress
                    rotationZ = -90f * progress
                }
        )
        Icon(
            imageVector = Icons.Filled.Close,
            contentDescription = if (expanded) "取消搜索" else null,
            tint = fg,
            modifier = Modifier
                .size(20.dp)
                .graphicsLayer {
                    alpha = progress
                    rotationZ = 90f * (1f - progress)
                }
        )
    }
}

/** 搜索无匹配：列表上方不遮挡，居中给一句短提示即可 */
@Composable
private fun SearchNoResult(dark: Boolean) {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Filled.Search,
            contentDescription = null,
            tint = if (dark) Color(0xFF6B7280) else Color(0xFF9CA3AF),
            modifier = Modifier.size(30.dp)
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "没有匹配的记录",
            color = if (dark) Color(0xFFA0A6B0) else Color(0xFF6B7280),
            fontSize = 15.sp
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
