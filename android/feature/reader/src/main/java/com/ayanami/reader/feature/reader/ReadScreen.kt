package com.ayanami.reader.feature.reader

import com.ayanami.reader.ui.components.statusBarTopPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import com.ayanami.reader.data.Settings
import com.ayanami.reader.ui.ReaderUiState
import com.ayanami.reader.ui.ReaderViewModel
import com.ayanami.reader.ui.downloadTask
import com.ayanami.reader.ui.isPixivNovel
import com.ayanami.reader.ui.loadPixivChapter
import com.ayanami.reader.ui.loadRecentReading
import com.ayanami.reader.ui.components.EmptyHint
import com.ayanami.reader.ui.reader.ChapterPaginator
import com.ayanami.reader.ui.reader.ReaderQuickPanel
import com.ayanami.reader.ui.reader.ScrollAnchor
import com.ayanami.reader.ui.reader.ReaderPaper
import com.ayanami.reader.ui.reader.readerPaper
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.em
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import com.ayanami.reader.ui.addToShelf
import com.ayanami.reader.ui.isInShelf
import com.ayanami.reader.ui.removeFromShelf
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.awaitEachGesture

/**
 * 阅读页。
 *
 * ### 两种模式共用一个屏幕
 *
 * - **滚动**（默认）：`verticalScroll`，适合通读长章
 * - **翻页**：`HorizontalPager` + [ChapterPaginator] 精确分页
 *
 * 分页是**按真实视口测量**的，不是按字数估 —— 详见 [ChapterPaginator] 的注释。
 * 所以字号、行距、纸色、翻页方式一改，页数会立刻重算，
 * 并且尽量把用户留在同一段文字上（用字符下标做锚点）。
 *
 * ### 点击分区
 *
 * 左 1/3 → 上一页（翻页模式）/ 上翻一屏（滚动模式）
 * 中 1/3 → 呼出底部快捷面板
 * 右 1/3 → 下一页
 */
@OptIn(FlowPreview::class)
@Composable
fun ReadScreen(
    vm: ReaderViewModel,
    state: ReaderUiState,
    onBack: () -> Unit,
    /**
     * Pixiv 小说切章回调。
     *
     * Pixiv 的正文是一次请求拿回全文、本地按 `[chapter:]` 切的，
     * 所以切章不能走 `loadChapter`（那会去连书源）。传 null 时
     * 保持原行为（书源书）。
     */
    onPixivChapter: ((Int) -> Unit)? = null
) {
    // 进出阅读页时通知 VM：后台巡检靠这个标记让路
    DisposableEffect(Unit) {
        vm.setReading(true)
        onDispose { vm.setReading(false) }
    }

    val isPixiv = state.isPixivNovel()
    // 统一的上/下一章动作：Pixiv 走内存，书源走网络
    val goChapter: (Int) -> Unit = { idx ->
        if (isPixiv && onPixivChapter != null) onPixivChapter(idx)
        else state.toc.getOrNull(idx)?.let { vm.loadChapter(it, idx) }
    }
    // 读设置计数，让改动立刻生效
    vm.settingsTick()
    val cfg = vm.settings
    val paper = readerPaper(
        theme = cfg.readerTheme,
        customFg = cfg.customTextColor?.let { Color(it) },
        customBg = cfg.customBackgroundColor?.let { Color(it) }
    )
    val ctx = LocalContext.current

    // 正文行高 = 字号 × 倍数。Compose 的 lineHeight 是绝对值，必须自己乘
    val bodySize = cfg.fontSize.sp
    val bodyLine = (cfg.fontSize * cfg.lineHeightPercent / 100f).sp

    var panelOpen by rememberSaveable { mutableStateOf(false) }

    // 首次进入的操作引导：只弹一次，关掉就写标记。
    // 用 remember 而不是 rememberSaveable —— 同一个会话里也不该再弹。
    var showGuide by remember { mutableStateOf(!cfg.readerGuideShown) }
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()

    val chapter = state.chapter
    val pageMode = cfg.pageMode == Settings.PageMode.PAGE

    // 当前章内锚点（字符下标）—— 切换模式时用它保持位置
    var anchorChar by remember { mutableIntStateOf(0) }

    /**
     * [anchorChar] 属于哪一章（章节 url）。
     *
     * 换章时它和 anchorChar 不同步：副作用里的 LaunchedEffect 执行顺序
     * 不保证，保存用的那个可能先跑到。用它做守卫，锚点没更新到新章就
     * 拒绝写盘 —— 否则会把上一章的位置错记成新章的。
     */
    var anchorOwnedBy by remember { mutableStateOf<String?>(null) }

    // ---------------- 精准进度恢复 ----------------
    // 打开一章时，如果设置里允许恢复，就把锚点设回上次的字符位置。
    // 只在 chapter 真正变化时跑，不能每帧都跑（会覆盖用户的翻页）。
    //
    // 读的是 `charOffset` —— 磁盘上只存字符下标，不存页码也不存像素。
    //
    // ⚠️ 必须同时记住「这个锚点属于哪一章」。
    // 换章时 anchorChar 还留着上一章的值，而保存 effect 可能比这个
    // 恢复 effect 先跑到 —— 会把上一章的偏移当成新章的位置写进磁盘，
    // 下一章一打开就跳到错误位置。用所属章节做守卫才是安全的。
    LaunchedEffect(chapter?.url, cfg.restoreProgress) {
        val url = chapter?.url ?: return@LaunchedEffect
        val book = state.openedBook ?: return@LaunchedEffect
        val saved = vm.repo.loadProgressOf(book.bookUrl)
        if (!cfg.restoreProgress || saved == null) {
            anchorChar = 0
            anchorOwnedBy = url
            return@LaunchedEffect
        }
        // 章节对得上才恢复页内位置（否则说明是用户主动跳章）
        anchorChar = if (saved.chapterIndex == state.chapterIndex) {
            saved.charOffset.coerceAtLeast(0)
        } else {
            0
        }
        anchorOwnedBy = url
    }

    // 滚动模式下把字符锚点换算成像素位置还原。
    //
    // 必须等布局测完（scroll.maxValue > 0）才能换算，否则比例分母是 0。
    // ⚠️ 每章只能还原一次：`scroll.maxValue` 会在插图加载完、系统字体变化时
    // 二次触发这个 effect，没有一次性守卫的话用户往下滚着读，
    // 一张图加载完就把人弹回章节开头 —— 非常恼人。
    var restoredForChapter by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(anchorChar, pageMode, chapter?.url, scroll.maxValue) {
        if (pageMode || chapter == null) return@LaunchedEffect
        if (restoredForChapter == chapter.url) return@LaunchedEffect
        if (scroll.maxValue <= 0) return@LaunchedEffect
        restoredForChapter = chapter.url
        if (anchorChar <= 0) return@LaunchedEffect
        val target = ScrollAnchor.charToPixels(
            charOffset = anchorChar,
            charCount = chapter.text.length,
            scrollRange = scroll.maxValue
        )
        if (target > 0 && kotlin.math.abs(scroll.value - target) > 8) {
            scroll.scrollTo(target)
        }
    }

    // ---------------- 保存进度 ----------------
    // ⚠️ 不能把 `scroll.value` 直接当 LaunchedEffect 的 key ——
    // 滚动时它每帧都变，那等于每帧写一次 JSON 文件（实测卡到掉帧）。
    // 用 snapshotFlow + debounce，手指停下来 400ms 才写一次。
    //
    // 两种模式都存**字符下标**：
    // - 翻页模式：anchorChar 就是当前页起始字符，直接用
    // - 滚动模式：把像素按比例换算成字符（ScrollAnchor），
    //   这样换字号/换屏宽之后恢复位置仍然对得上
    LaunchedEffect(chapter?.url, pageMode, anchorChar) {
        val book = state.openedBook ?: return@LaunchedEffect
        if (chapter == null) return@LaunchedEffect
        // 锚点还没为这一章就绪（换章瞬间）→ 一个字都不许写，
        // 否则会把上一章的位置存成新章的进度
        if (anchorOwnedBy != chapter.url) return@LaunchedEffect
        val textLen = chapter.text.length
        val save: (Int) -> Unit = { charOffset ->
            vm.repo.saveProgress(
                bookUrl = book.bookUrl,
                chapterIndex = state.chapterIndex,
                chapterTitle = chapter.title,
                bookName = book.name,
                charOffset = charOffset
            )
            vm.loadRecentReading()
        }
        if (pageMode) {
            save(anchorChar)
        } else {
            snapshotFlow { scroll.value to scroll.maxValue }
                .debounce(400)
                .collect { (px, range) ->
                    save(ScrollAnchor.pixelsToChar(px, textLen, range))
                }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(paper.bg)) {
        Column(modifier = Modifier.fillMaxSize()) {
            // ---------------- 顶栏 ----------------
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, top = statusBarTopPadding() + 4.dp, end = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = paper.fg)
                }
                Text(
                    chapter?.title ?: state.openedBook?.name ?: "阅读",
                    style = MaterialTheme.typography.titleMedium,
                    color = paper.fg,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                val idx = state.chapterIndex
                val toc = state.toc
                IconButton(
                    enabled = idx > 0,
                    onClick = { if (idx > 0) goChapter(idx - 1) }
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "上一章",
                        tint = if (idx > 0) paper.fg else paper.fg.copy(alpha = 0.28f))
                }
                IconButton(
                    enabled = idx in 0 until toc.size - 1,
                    onClick = { if (idx in 0 until toc.size - 1) goChapter(idx + 1) }
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "下一章",
                        tint = if (idx in 0 until toc.size - 1) paper.fg else paper.fg.copy(alpha = 0.28f))
                }
                IconButton(onClick = { panelOpen = !panelOpen }) {
                    Icon(Icons.AutoMirrored.Filled.List, contentDescription = "阅读设置", tint = paper.fg)
                }
            }

            if (state.loadingChapter) {
                Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(26.dp), color = paper.accent, strokeWidth = 2.dp
                    )
                }
                return@Column
            }

            if (chapter == null) {
                EmptyHint("选择一章开始读")
                return@Column
            }

            val downloading = vm.downloadTask(state.openedBook?.bookUrl ?: "") != null

            // ---- 滚动触底自动进下一章 ----
            // `maxValue - value <= 2` 表示已经到底；再用「是否已经到底过一次」
            // 做守卫，避免到底后停在那里每帧都触发切章。
            // `chapter` 在上面已经判过非空，这里直接用 `chapter.url`
            // （写成 `chapter?.url` 会让 val/var 推断跑偏，编译给出
            //  "Unnecessary safe call" 与 "Condition is always false" 两条警告）
            // ⚠️ `maxValue == 0` 表示**内容不足一屏、根本无法滚动**。
            //
            // 旧判断要求 `maxValue > 0` 才算「滚到了」，于是短章节（很常见：
            // 一章只有两三段）永远等不到自动跳章 —— 模拟器实测就是这个现象。
            // 语义上「滚不动」就是已经在底部，必须算到底。
            // ⚠️ 自动跳章必须**等用户真的动过**才允许触发。
            //
            // 不设这道闸的话，短章节（内容不足一屏）在打开的瞬间就满足
            // 「到底」条件 → 立刻跳到下一章 → 再跳下一章…
            // 实测表现：点「开始阅读」直接落在最后一章，中途的章根本没机会显示。
            // `scroll.maxValue > 0` 也无法解决，因为短章节的 maxValue 本来就是 0。
            var armed by remember(chapter.url) { mutableStateOf(false) }
            var atBottomOnce by remember(chapter.url) { mutableStateOf(false) }
            LaunchedEffect(scroll.value, scroll.maxValue, pageMode) {
                if (pageMode) return@LaunchedEffect
                // 用户还没滚动过 → 不自动跳章
                if (!armed) return@LaunchedEffect
                val cannotScroll = scroll.maxValue <= 0
                val atEnd = scroll.maxValue > 0 && scroll.value >= scroll.maxValue - 2
                if (!cannotScroll && !atEnd) {
                    atBottomOnce = false
                    return@LaunchedEffect
                }
                if (atBottomOnce) return@LaunchedEffect
                atBottomOnce = true
                // 只有「还有下一章」才自动跳。到底了还硬跳会让用户以为卡住。
                val idx = state.chapterIndex
                if (idx in 0 until state.toc.size - 1) {
                    anchorChar = 0
                    goChapter(idx + 1)
                }
            }

            if (pageMode) {
                PagedReader(
                    chapterText = chapter.text,
                    title = chapter.title,
                    bodySize = bodySize,
                    bodyLine = bodyLine,
                    fg = paper.fg,
                    initialChar = anchorChar,
                    onPageAnchorChanged = { anchorChar = it },
                    onTogglePanel = { panelOpen = !panelOpen },
                    onOverflowNext = {
                        val idx = state.chapterIndex
                        if (idx in 0 until state.toc.size - 1) {
                            anchorChar = 0
                            goChapter(idx + 1)
                        }
                    },
                    onOverflowPrev = {
                        val idx = state.chapterIndex
                        if (idx > 0) {
                            // 上一章要落在**末页**，这里把锚点设成极大值，
                            // 由恢复 effect 的 coerce 收敛到最后一页
                            anchorChar = Int.MAX_VALUE / 2
                            goChapter(idx - 1)
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(scroll)
                        .pointerInput(chapter.url) {
                            // 任何一次真实拖动都视为「用户开始读了」，解除自动跳章闸门。
                            // 不用 detectDragGestures：它会吃掉滚动所需的手势；
                            // 这里只**观察**垂直拖动是否发生，不消费事件。
                            var lastY = 0f
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                lastY = down.position.y
                                drag(down.id) { change ->
                                    if (kotlin.math.abs(change.position.y - lastY) > 60f) {
                                        armed = true
                                    }
                                    lastY = change.position.y
                                }
                            }
                        }
                        .pointerInput(chapter.url) {
                            detectTapGestures { offset ->
                                val third = size.width / 3f
                                val canScrollDown = scroll.value < scroll.maxValue - 2
                                val canScrollUp = scroll.value > 2
                                when {
                                    offset.x < third ->
                                        if (canScrollUp) {
                                            scope.launch { scroll.animateScrollBy(-size.height * 0.85f) }
                                        } else {
                                            // 已经在顶部，继续上翻 = 上一章
                                            val idx = state.chapterIndex
                                            if (idx > 0) {
                                                anchorChar = Int.MAX_VALUE / 2
                                                goChapter(idx - 1)
                                            }
                                        }
                                    offset.x > third * 2 ->
                                        if (canScrollDown) {
                                            scope.launch { scroll.animateScrollBy(size.height * 0.85f) }
                                        } else {
                                            // 滚不动了还往下点 = 下一章（短章节的主要入口）
                                            val idx = state.chapterIndex
                                            if (idx in 0 until state.toc.size - 1) {
                                                anchorChar = 0
                                                goChapter(idx + 1)
                                            }
                                        }
                                    else -> panelOpen = !panelOpen
                                }
                            }
                        }
                        .padding(horizontal = 24.dp)
                ) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        chapter.title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = paper.fg,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(20.dp))
                    Text(
                        // 排版设置在这里真正落地：字重 / 字距 / 首行缩进 / 段距。
                        // 不接进来的话，设置面板调了也没变化 —— 那比没有更糟。
                        text = formatBody(
                            text = chapter.text,
                            indent = cfg.indentFirstLine,
                            paragraphSpacing = cfg.paragraphSpacing
                        ),
                        fontSize = bodySize,
                        lineHeight = bodyLine,
                        letterSpacing = (cfg.letterSpacingPercent / 100f).em,
                        fontWeight = FontWeight(cfg.fontWeight),
                        fontFamily = fontFamilyOf(cfg.fontFamily),
                        color = paper.fg
                    )
                    ChapterImages(chapter.images, chapter.title)
                    Spacer(Modifier.height(24.dp))

                    // ---- 章尾：主动「继续下一章」----
                    //
                    // 滚动模式没有「翻页触底」这种明确边界，所以给一个按钮。
                    // 光靠自动跳章会让想回看的人被甩走，所以两者都要：
                    // 按钮是显式动作，滚到底再继续上拉才是自动。
                    val hasNext = state.chapterIndex in 0 until state.toc.size - 1
                    if (hasNext) {
                        NextChapterButton(
                            text = "下一章 · ${state.toc[state.chapterIndex + 1].title}",
                            paper = paper,
                            onClick = {
                                anchorChar = 0
                                goChapter(state.chapterIndex + 1)
                            }
                        )
                        Spacer(Modifier.height(14.dp))
                    }

                    Text(
                        buildString {
                            append("${state.chapterIndex + 1} / ${state.toc.size} 章")
                            if (downloading) append(" · 已离线缓存")
                            if (!hasNext) append(" · 已是最后一章")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = paper.fg.copy(alpha = 0.4f),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    Spacer(Modifier.height(60.dp))
                }
            }
        }

        // ---------------- 首次引导 ----------------
        if (showGuide) {
            FirstRunGuide(paper = paper) {
                showGuide = false
                cfg.readerGuideShown = true
            }
        }

        // ---------------- 底部快捷面板 ----------------
        if (panelOpen) {
            Column(modifier = Modifier.align(Alignment.BottomCenter)) {
                ReaderQuickPanel(
                    settings = cfg,
                    paper = paper,
                    onChange = { vm.notifySettingsChanged() },
                    inShelf = state.openedBook?.let { vm.isInShelf(it.bookUrl) } == true,
                    onToggleShelf = state.openedBook?.let { book ->
                        {
                            if (vm.isInShelf(book.bookUrl)) vm.removeFromShelf(book.bookUrl)
                            else vm.addToShelf(book)
                        }
                    },
                    catalog = {
                        CatalogPanel(
                            toc = state.toc,
                            current = state.chapterIndex,
                            paper = paper,
                            onPick = { idx ->
                                anchorChar = 0
                                goChapter(idx)
                                panelOpen = false
                            }
                        )
                    }
                )
            }
        }
    }
}

/**
 * 翻页模式的阅读区。
 *
 * 分页结果用 `remember` 缓存，键包含所有影响排版的参数。
 * 缓存失效时（改字号/转屏）重算，并把 [initialChar] 所在页作为起点 ——
 * 这样「调大字号」不会把你弹回章首。
 *
 * 点击分区：左 1/3 上一页、右 1/3 下一页、中 1/3 开关快捷面板。
 * 到头了不循环 —— 翻页到最后一页继续往右没有反应，而不是跳回第一页
 * （看书时误触跳回第一页是最烦的事）。
 */
@Composable
private fun PagedReader(
    chapterText: String,
    title: String,
    bodySize: androidx.compose.ui.unit.TextUnit,
    bodyLine: androidx.compose.ui.unit.TextUnit,
    fg: androidx.compose.ui.graphics.Color,
    initialChar: Int,
    onPageAnchorChanged: (Int) -> Unit,
    onTogglePanel: () -> Unit,
    /** 末页继续往后翻 / 首页往前翻 —— 交给调用方切章。 */
    onOverflowNext: () -> Unit = {},
    onOverflowPrev: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val style = MaterialTheme.typography.bodyLarge.copy(
        fontSize = bodySize,
        lineHeight = bodyLine
    )

    // 可视区域：屏高减去顶栏、状态栏、底部留白。
    // 这里用 Configuration 估一个保守值，真实测量在 BoxWithConstraints 里。
    var pages by remember { mutableStateOf<List<ChapterPaginator.Page>>(emptyList()) }
    var viewport by remember { mutableStateOf(0 to 0) }

    val pagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { pages.size.coerceAtLeast(1) }
    )

    // 分页：viewport 变化或排版参数变化时重算
    LaunchedEffect(chapterText, bodySize, bodyLine, viewport, style) {
        val (w, h) = viewport
        if (w <= 0 || h <= 0) return@LaunchedEffect
        pages = ChapterPaginator.paginate(
            text = chapterText,
            measurer = measurer,
            style = style,
            widthPx = w,
            heightPx = h
        )
    }

    // 分页算好之后跳到 initialChar 所在页（切换模式/改字号时保持阅读位置）
    LaunchedEffect(pages, initialChar) {
        if (pages.isEmpty()) return@LaunchedEffect
        val target = ChapterPaginator.pageOfChar(pages, initialChar)
        if (target != pagerState.currentPage) {
            pagerState.scrollToPage(target.coerceIn(0, pages.size - 1))
        }
    }

    // 翻页时把当前页的起始字符回报给外层，供进度保存/模式切换
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { p ->
            pages.getOrNull(p)?.let { onPageAnchorChanged(it.start) }
        }
    }

    androidx.compose.foundation.layout.BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val wPx = with(density) { (maxWidth - 48.dp).toPx().toInt() }
        val hPx = with(density) { (maxHeight - 24.dp).toPx().toInt() }
        LaunchedEffect(wPx, hPx) {
            if (wPx != viewport.first || hPx != viewport.second) viewport = wPx to hPx
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            pageSpacing = 0.dp
        ) { pageIndex ->
            val page = pages.getOrNull(pageIndex)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(pageIndex) {
                        detectTapGestures { offset: Offset ->
                            val third = size.width / 3f
                            // ⚠️ 用 scrollToPage（瞬时）而不是 animateScrollToPage。
                            // 实测：animate 有 ~300ms 滑动，快速连点会在动画中途
                            // 被下一次点击打断，结果 20 次点击只翻了几页。
                            // 翻页阅读本来就该干脆到位 —— 纸书翻页也没有过渡动画。
                            when {
                                offset.x < third -> scope.launch {
                                    if (pagerState.currentPage > 0) {
                                        pagerState.scrollToPage(pagerState.currentPage - 1)
                                    } else {
                                        // 已经是本章第一页，继续往前 = 上一章末页
                                        onOverflowPrev()
                                    }
                                }
                                offset.x > third * 2 -> scope.launch {
                                    val last = (pages.size - 1).coerceAtLeast(0)
                                    if (pagerState.currentPage < last) {
                                        pagerState.scrollToPage(pagerState.currentPage + 1)
                                    } else {
                                        // 已经是本章末页，继续往后 = 下一章第一页
                                        onOverflowNext()
                                    }
                                }
                                else -> onTogglePanel()
                            }
                        }
                    }
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
                    if (pageIndex == 0) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            title,
                            style = MaterialTheme.typography.titleMedium,
                            color = fg.copy(alpha = 0.75f),
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(14.dp))
                    }
                    Text(
                        text = if (page != null) {
                            ChapterPaginator.textOfPage(chapterText, page)
                        } else "",
                        fontSize = bodySize,
                        lineHeight = bodyLine,
                        color = fg
                    )
                }

                // 页码
                Text(
                    "${pageIndex + 1} / ${pages.size.coerceAtLeast(1)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = fg.copy(alpha = 0.35f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 6.dp)
                )
            }
        }
    }
}

/**
 * 正文插图。
 *
 * 书源给的图片地址（`chapter.images`）直接渲染成自适应宽度的 `AsyncImage`。
 * 之前只把 URL 列出来当文本，轻小说和图源基本没法看。
 *
 * 加载失败不显示破图占位，直接折叠 —— 图源站会 403（缺 Referer），
 * 满屏"加载失败"比不显示更烦人。
 */
@Composable
private fun ChapterImages(images: List<String>, chapterTitle: String) {
    if (images.isEmpty()) return
    val ctx = LocalContext.current
    Spacer(Modifier.height(16.dp))
    images.forEachIndexed { i, url ->
        AsyncImage(
            model = ImageRequest.Builder(ctx)
                .data(url)
                .crossfade(180)
                .build(),
            contentDescription = "$chapterTitle 插图 ${i + 1}",
            contentScale = ContentScale.FillWidth,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .padding(vertical = 4.dp)
        )
    }
}

// ==================== 排版辅助 ====================

/**
 * 正文排版预处理：首行缩进 + 段距。
 *
 * ### 为什么在文本层做，而不是用 `TextStyle`
 *
 * Compose 的 `Text` 没有「段间距」这个概念，只有 `lineHeight`（行间距）。
 * 想让段落之间比行间更空，只能在字符串里插空行 ——
 * 另一个选择是「每个段落一个 Text」，但那会毁掉文本选择和整体滚动性能。
 *
 * 缩进同理：`TextStyle` 没有首行缩进，用全角空格是两个字符的宽度，
 * 正好是中文排版惯例的 2 字符缩进。
 *
 * @param indent 是否首行缩进
 * @param paragraphSpacing 段间额外空行对应的「行高倍数」，
 *        0 = 只用一个换行（靠 lineHeight 撑开），越大段落越疏
 */
internal fun formatBody(text: String, indent: Boolean, paragraphSpacing: Int): String {
    if (text.isEmpty()) return text
    // 段距换算成额外的换行数：每 8 单位 ≈ 半行
    val extraBreaks = when {
        paragraphSpacing <= 0 -> 0
        paragraphSpacing <= 8 -> 0
        paragraphSpacing <= 16 -> 1
        paragraphSpacing <= 28 -> 2
        else -> 3
    }
    val sep = "\n" + "\n".repeat(extraBreaks)

    return text.split('\n')
        .joinToString(sep) { line ->
            when {
                line.isBlank() -> ""
                indent -> "　　" + line.trimStart()
                else -> line
            }
        }
}

/** 字体族映射。 */
internal fun fontFamilyOf(choice: com.ayanami.reader.data.Settings.FontFamilyChoice): FontFamily =
    when (choice) {
        com.ayanami.reader.data.Settings.FontFamilyChoice.SANS -> FontFamily.SansSerif
        com.ayanami.reader.data.Settings.FontFamilyChoice.SERIF -> FontFamily.Serif
        com.ayanami.reader.data.Settings.FontFamilyChoice.MONO -> FontFamily.Monospace
    }

/** 章尾的「下一章」按钮。 */
@Composable
private fun NextChapterButton(text: String, paper: ReaderPaper, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(paper.accent.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            fontSize = 13.sp,
            color = paper.accent,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
    }
}

/**
 * 首次进入阅读器的操作引导。
 *
 * ### 为什么必须有一次
 *
 * 阅读器是全区块手势（左/中/右三分），没有任何可见按钮告诉用户
 * 「中间是设置、两边翻页」。第一次用的人基本都会先乱点。
 *
 * 只显示一次，点任意位置关闭并写标记 —— 每次进都弹就是骚扰。
 */
@Composable
private fun FirstRunGuide(paper: ReaderPaper, onDismiss: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(paper.fg.copy(alpha = 0.18f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 34.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(lerp(paper.bg, paper.fg, 0.08f))
                .padding(horizontal = 22.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "阅读操作",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = paper.fg
            )
            Spacer(Modifier.height(12.dp))
            listOf(
                "点击屏幕中间 → 呼出设置与目录",
                "点击左侧 → 上一页 / 上滑",
                "点击右侧 → 下一页 / 下滑",
                "翻到章末 → 自动进入下一章"
            ).forEach { line ->
                Text(
                    "· $line",
                    fontSize = 13.sp,
                    color = paper.fg.copy(alpha = 0.82f),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "点击任意位置关闭",
                fontSize = 11.sp,
                color = paper.fg.copy(alpha = 0.5f)
            )
        }
    }
}

/**
 * 目录面板。
 *
 * 为什么放正文里而不是单独一页：翻章是最频繁的动作，
 * 跳出去再跳回来会丢滚动位置（重进要重新排版）。
 */
@Composable
private fun CatalogPanel(
    toc: List<com.ayanami.reader.core.model.BookChapter>,
    current: Int,
    paper: ReaderPaper,
    onPick: (Int) -> Unit
) {
    if (toc.isEmpty()) {
        Text(
            "目录为空",
            fontSize = 13.sp,
            color = paper.fg.copy(alpha = 0.6f),
            modifier = Modifier.padding(vertical = 18.dp)
        )
        return
    }
    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
        itemsIndexed(toc) { idx, ch ->
            val on = idx == current
            Text(
                ch.title.ifBlank { "第 ${idx + 1} 章" },
                fontSize = 13.sp,
                color = if (on) paper.accent else paper.fg,
                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPick(idx) }
                    .padding(vertical = 9.dp, horizontal = 4.dp)
            )
        }
    }
}
