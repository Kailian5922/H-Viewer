package ml.puredark.hviewer.ui.compose

import android.webkit.WebView
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed as lazyListItemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import ml.puredark.hviewer.beans.Collection
import ml.puredark.hviewer.beans.CollectionGroup
import ml.puredark.hviewer.beans.Comment
import ml.puredark.hviewer.beans.Picture
import ml.puredark.hviewer.beans.Tag
import ml.puredark.hviewer.beans.Video
import ml.puredark.hviewer.ui.activities.BaseActivity
import ml.puredark.hviewer.ui.compose.components.HViewerCard
import ml.puredark.hviewer.ui.compose.components.HViewerIcons
import ml.puredark.hviewer.ui.compose.components.InputSheetDialog
import ml.puredark.hviewer.ui.compose.components.OptionSheetDialog
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme
import ml.puredark.hviewer.ui.compose.components.EnterAnim
import ml.puredark.hviewer.ui.compose.components.popEnter
import ml.puredark.hviewer.ui.compose.components.rememberAdaptiveGridImageRequest
import ml.puredark.hviewer.ui.compose.components.staggerEnter

/**
 * Shared pure native Jetpack Compose UI for CollectionActivity and DownloadTaskActivity.
 */
object CollectionComposeHost {

    interface Callbacks {
        fun onBack()
        fun onRefresh()
        fun onPictureClick(index: Int)
        fun onVideoClick(index: Int)
        fun onTagClick(tag: Tag)
        fun onOpenBrowser()
        fun onFavor()
        fun onRequestFavorGroups()
        fun onFavorToGroup(gid: Int)
        fun onCreateGroupAndFavor(title: String)
        fun onDownload()
        fun onCopyText(text: String)
    }

    class Controller(
        private val activity: BaseActivity,
        private val showDownloadAction: Boolean = true,
        private val showCommentTab: Boolean = false,
    ) {
        val title = mutableStateOf("")
        val coverUrl = mutableStateOf<String?>(null)
        val siteName = mutableStateOf("")
        val category = mutableStateOf("")
        val uploader = mutableStateOf("")
        val datetime = mutableStateOf("")
        val rating = mutableStateOf(0f)
        val description = mutableStateOf("")
        val loading = mutableStateOf(false)
        val favored = mutableStateOf(false)
        val showVideoTab = mutableStateOf(false)
        val pictures = mutableStateListOf<Picture>()
        val videos = mutableStateListOf<Video>()
        val tags = mutableStateListOf<Tag>()
        val comments = mutableStateListOf<Comment>()
        val headlessWebView = mutableStateOf<WebView?>(null)
        val favPickerVisible = mutableStateOf(false)
        val favGroups = mutableStateListOf<CollectionGroup>()
        val currentFavGid = mutableStateOf(-1)

        @JvmOverloads
        fun showFavGroupPicker(groups: List<CollectionGroup>, currentGid: Int = -1) {
            favGroups.clear()
            favGroups.addAll(groups)
            currentFavGid.value = currentGid
            favPickerVisible.value = true
        }

        fun dismissFavGroupPicker() {
            favPickerVisible.value = false
        }

        fun updateCollection(collection: Collection, siteTitle: String?) {
            // Preserve favored: CollectionActivity / DownloadTaskActivity set it
            // from FavouriteHolder.isFavourite(), and syncDescription() calls
            // updateCollection() after detail pages finish parsing.
            title.value = collection.title ?: ""
            coverUrl.value = collection.cover
            siteName.value = siteTitle ?: ""
            category.value = collection.category ?: ""
            uploader.value = collection.uploader ?: ""
            datetime.value = collection.datetime ?: ""
            rating.value = collection.rating
            description.value = collection.description ?: ""
            tags.clear()
            collection.tags?.let { tags.addAll(it) }
            comments.clear()
            collection.comments?.let { comments.addAll(it) }
        }

        fun updatePictures(list: List<Picture>) {
            if (list.isEmpty()) {
                pictures.clear()
                return
            }
            val curSize = pictures.size
            if (curSize > 0 && list.size >= curSize) {
                var prefixMatches = true
                for (i in 0 until curSize) {
                    if (pictures[i] !== list[i]) {
                        prefixMatches = false
                        break
                    }
                }
                if (prefixMatches) {
                    if (list.size > curSize) {
                        pictures.addAll(list.subList(curSize, list.size))
                    }
                    return
                }
            }
            pictures.clear()
            pictures.addAll(list)
        }

        fun updateVideos(list: List<Video>) {
            if (list.isEmpty()) {
                videos.clear()
                return
            }
            val curSize = videos.size
            if (curSize > 0 && list.size >= curSize) {
                var prefixMatches = true
                for (i in 0 until curSize) {
                    if (videos[i] !== list[i]) {
                        prefixMatches = false
                        break
                    }
                }
                if (prefixMatches) {
                    if (list.size > curSize) {
                        videos.addAll(list.subList(curSize, list.size))
                    }
                    return
                }
            }
            videos.clear()
            videos.addAll(list)
        }

        fun attach(callbacks: Callbacks) {
            activity.setContent {
                HViewerTheme {
                    CollectionDetailScreen(
                        controller = this,
                        showDownloadAction = showDownloadAction,
                        showCommentTab = showCommentTab,
                        callbacks = callbacks,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun HeroHeader(
    controller: CollectionComposeHost.Controller,
    heroFractionProvider: () -> Float,
    onBack: () -> Unit,
) {
    val heroAnimState = animateFloatAsState(
        targetValue = heroFractionProvider(),
        animationSpec = spring(dampingRatio = 0.9f, stiffness = 300f),
        label = "heroCollapse",
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val h = (76f + 134f * heroAnimState.value).dp.roundToPx()
                    .coerceIn(0, constraints.maxHeight)
                val placeable = measurable.measure(
                    constraints.copy(minHeight = h, maxHeight = h),
                )
                layout(placeable.width, h) {
                    placeable.placeRelative(0, 0)
                }
            }
            .background(MaterialTheme.colorScheme.surfaceContainer),
    ) {
        val coverUrl = controller.coverUrl.value
        if (!coverUrl.isNullOrEmpty()) {
            // Identical request to the cover-expand overlay on the
            // list page (hero size + shared memory-cache key), so
            // arriving from the expand animation the bitmap is
            // already decoded and no placeholder frame flashes.
            val heroContext = LocalContext.current
            val heroDensity = LocalDensity.current
            val heroWidthPx = with(heroDensity) {
                LocalConfiguration.current.screenWidthDp.dp.roundToPx()
            }
            val heroHeightPx = with(heroDensity) { 210.dp.roundToPx() }
            val heroRequest = remember(coverUrl, heroWidthPx) {
                ImageRequest.Builder(heroContext)
                    .data(coverUrl)
                    .size(heroWidthPx, heroHeightPx)
                    .memoryCacheKey("${coverUrl}#hero")
                    .placeholderMemoryCacheKey(coverUrl)
                    .build()
            }
            AsyncImage(
                model = heroRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = 0.35f),
                            Color.Black.copy(alpha = 0.15f),
                            Color.Black.copy(alpha = 0.72f),
                        ),
                    ),
                ),
        )
        Row(
            modifier = Modifier
                .statusBarsPadding()
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.4f))
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = HViewerIcons.ArrowBack,
                    contentDescription = "返回",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Column(
            modifier = Modifier
                .graphicsLayer { alpha = heroAnimState.value.coerceIn(0f, 1f) }
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Text(
                text = controller.title.value.ifEmpty { "加载中…" },
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = buildList {
                if (controller.siteName.value.isNotEmpty()) add(controller.siteName.value)
                if (controller.category.value.isNotEmpty()) add(controller.category.value)
                if (controller.pictures.isNotEmpty()) add("${controller.pictures.size}P")
                if (controller.videos.isNotEmpty()) add("${controller.videos.size}V")
            }.joinToString(" · ")
            if (meta.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun CapsuleTabBar(
    tabTitles: List<String>,
    pagerState: PagerState,
    onTabClick: (Int) -> Unit,
) {
    // Capsule segmented control: pill container, sliding
    // indicator follows the pager (finger included) without
    // triggering composition on every offset fraction tick.
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .height(44.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer),
    ) {
        val tabCount = tabTitles.size.coerceAtLeast(1)
        val tabWidth = (maxWidth - 8.dp) / tabCount
        Box(
            modifier = Modifier
                .offset {
                    val pos = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                        .coerceIn(0f, (tabCount - 1).toFloat())
                    IntOffset(
                        x = (4.dp + tabWidth * pos).roundToPx(),
                        y = 4.dp.roundToPx(),
                    )
                }
                .width(tabWidth)
                .height(36.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
        )
        Row(modifier = Modifier.fillMaxSize()) {
            tabTitles.forEachIndexed { idx, label ->
                val selected = pagerState.currentPage == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { onTabClick(idx) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 14.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun CollectionDetailScreen(
    controller: CollectionComposeHost.Controller,
    showDownloadAction: Boolean,
    showCommentTab: Boolean,
    callbacks: CollectionComposeHost.Callbacks,
) {
    val tabTitles = remember(controller.showVideoTab.value, showCommentTab) {
        buildList {
            add("目录")
            if (controller.showVideoTab.value) add("视频")
            add("详情")
            if (showCommentTab) add("评论")
        }
    }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { tabTitles.size })
    // Play-once keys for thumbnail entrances, same logic as the main
    // list cards: new pages animate, scroll-back does not replay.
    val seenThumbKeys = remember { mutableSetOf<String>() }
    val scope = rememberCoroutineScope()
    var fabExpanded by remember { mutableStateOf(false) }
    var showCreateFavGroupDialog by remember { mutableStateOf(false) }
    // Hero top bar collapses as content scrolls up, expands back at top.
    var heroFraction by remember { mutableFloatStateOf(1f) }
    val heroScroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < -2f) heroFraction = 0f
                else if (available.y > 2f) heroFraction = 1f
                return Offset.Zero
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .nestedScroll(heroScroll),
    ) {
        // Optional headless WebView for JS-rendered sites
        controller.headlessWebView.value?.let { wv ->
            AndroidView(
                factory = { wv },
                modifier = Modifier
                    .size(1.dp)
                    .alpha(0f),
            )
        }

        Column(modifier = Modifier.fillMaxSize()) {
            HeroHeader(
                controller = controller,
                heroFractionProvider = { heroFraction },
                onBack = remember(callbacks) { { callbacks.onBack() } },
            )

            if (controller.loading.value) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                )
            }

            CapsuleTabBar(
                tabTitles = tabTitles,
                pagerState = pagerState,
                onTabClick = remember(scope, pagerState) {
                    { idx -> scope.launch { pagerState.animateScrollToPage(idx) } }
                },
            )

            PullToRefreshBox(
                isRefreshing = controller.loading.value,
                onRefresh = remember(callbacks) { { callbacks.onRefresh() } },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                when (tabTitles.getOrNull(page)) {
                    "目录" -> {
                        val picCount = controller.pictures.size
                        val vidCount = controller.videos.size
                        if (picCount == 0 && vidCount == 0 && !controller.loading.value) {
                            LazyColumn(Modifier.fillMaxSize()) {
                                item(contentType = "empty") {
                                    Box(
                                        Modifier.fillParentMaxSize(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "暂无内容，下拉刷新",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 108.dp),
                                contentPadding = PaddingValues(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .navigationBarsPadding(),
                            ) {
                                itemsIndexed(
                                    controller.pictures,
                                    key = { idx, pic -> "pic_${idx}_${pic.thumbnail ?: pic.url}" },
                                    contentType = { _, _ -> "pic_thumb" },
                                ) { idx, pic ->
                                    EnterAnim(
                                        index = idx,
                                        replayKey = "pic_${idx}_${pic.thumbnail ?: pic.url}",
                                        seenKeys = seenThumbKeys,
                                        active = pagerState.currentPage == page,
                                    ) {
                                        ThumbnailCell(
                                            imageUrl = pic.thumbnail ?: pic.url,
                                            badge = "${idx + 1}",
                                            isVideo = false,
                                            onClick = remember(idx, callbacks) { { callbacks.onPictureClick(idx) } },
                                        )
                                    }
                                }
                                itemsIndexed(
                                    controller.videos,
                                    key = { idx, vid -> "vid_${idx}_${vid.thumbnail}" },
                                    contentType = { _, _ -> "vid_thumb" },
                                ) { idx, vid ->
                                    EnterAnim(
                                        index = picCount + idx,
                                        replayKey = "vid_${idx}_${vid.thumbnail}",
                                        seenKeys = seenThumbKeys,
                                        active = pagerState.currentPage == page,
                                    ) {
                                        ThumbnailCell(
                                            imageUrl = vid.thumbnail,
                                            badge = "视频 ${idx + 1}",
                                            isVideo = true,
                                            onClick = remember(idx, callbacks) { { callbacks.onVideoClick(idx) } },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    "视频" -> {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 148.dp),
                            contentPadding = PaddingValues(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .navigationBarsPadding(),
                        ) {
                            itemsIndexed(
                                controller.videos,
                                key = { idx, vid -> "vid_${idx}_${vid.thumbnail}" },
                                contentType = { _, _ -> "vid_thumb_wide" },
                            ) { idx, vid ->
                                EnterAnim(
                                    index = idx,
                                    replayKey = "vid_${idx}_${vid.thumbnail}",
                                    seenKeys = seenThumbKeys,
                                    active = pagerState.currentPage == page,
                                ) {
                                    ThumbnailCell(
                                        imageUrl = vid.thumbnail,
                                        badge = "视频 ${idx + 1}",
                                        isVideo = true,
                                        aspectRatio = 16f / 10f,
                                        minCellWidth = 148.dp,
                                        onClick = remember(idx, callbacks) { { callbacks.onVideoClick(idx) } },
                                    )
                                }
                            }
                        }
                    }

                    "详情" -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp)
                                .navigationBarsPadding(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            HViewerCard {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = controller.title.value,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.combinedClickable(
                                            onClick = {},
                                            onLongClick = { callbacks.onCopyText(controller.title.value) },
                                        ),
                                    )
                                    if (controller.uploader.value.isNotEmpty()) {
                                        InfoRow("作者 / 上传", controller.uploader.value)
                                    }
                                    if (controller.category.value.isNotEmpty()) {
                                        InfoRow("分类", controller.category.value)
                                    }
                                    if (controller.datetime.value.isNotEmpty()) {
                                        InfoRow("时间", controller.datetime.value)
                                    }
                                    if (controller.rating.value > 0f) {
                                        InfoRow("评分", String.format("%.1f", controller.rating.value))
                                    }
                                }
                            }
                            if (controller.tags.isNotEmpty()) {
                                HViewerCard {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Text(
                                            text = "标签",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            controller.tags.forEach { tag ->
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .clickable { callbacks.onTagClick(tag) },
                                                ) {
                                                    Text(
                                                        text = tag.title ?: "",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            if (controller.description.value.isNotEmpty()) {
                                HViewerCard {
                                    Text(
                                        text = controller.description.value,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(22.dp))
                                            .combinedClickable(
                                                onClick = {},
                                                onLongClick = { callbacks.onCopyText(controller.description.value) },
                                            )
                                            .padding(16.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(72.dp))
                        }
                    }

                    "评论" -> {
                        if (controller.comments.isEmpty()) {
                            LazyColumn(Modifier.fillMaxSize()) {
                                item(contentType = "empty") {
                                    Box(
                                        Modifier.fillParentMaxSize(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "暂无评论，下拉刷新",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .navigationBarsPadding(),
                            ) {
                                lazyListItemsIndexed(
                                    controller.comments,
                                    key = { idx, c -> "cmt_${idx}_${c.author}_${c.datetime}" },
                                    contentType = { _, _ -> "comment" },
                                ) { _, comment ->
                                    HViewerCard {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = comment.author ?: "匿名",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                if (!comment.datetime.isNullOrEmpty()) {
                                                    Text(
                                                        text = comment.datetime,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                            Text(
                                                text = comment.content ?: "",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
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

        // Expandable floating action menu
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(16.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (fabExpanded) {
                MiniActionRow(2, "浏览器打开", HViewerIcons.OpenInBrowser) {
                    fabExpanded = false
                    callbacks.onOpenBrowser()
                }
                MiniActionRow(
                    index = 1,
                    label = if (controller.favored.value) "已收藏" else "收藏",
                    icon = if (controller.favored.value) HViewerIcons.Favorite else HViewerIcons.FavoriteBorder,
                    active = controller.favored.value,
                    onLongClick = if (controller.favored.value) {
                        {
                            fabExpanded = false
                            callbacks.onRequestFavorGroups()
                        }
                    } else null,
                ) {
                    fabExpanded = false
                    if (controller.favored.value) {
                        callbacks.onFavor()
                    } else {
                        callbacks.onRequestFavorGroups()
                    }
                }
                if (showDownloadAction) {
                    MiniActionRow(0, "下载", HViewerIcons.Download) {
                        fabExpanded = false
                        callbacks.onDownload()
                    }
                }
            }
            FloatingActionButton(
                modifier = Modifier.popEnter(),
                onClick = { fabExpanded = !fabExpanded },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(
                    imageVector = if (fabExpanded) HViewerIcons.Close else HViewerIcons.Add,
                    contentDescription = "操作菜单",
                )
            }
        }

        if (controller.favPickerVisible.value) {
            val existingGroups = controller.favGroups.toList()
            val entries = buildList {
                existingGroups.forEach { group ->
                    val label = group.title?.takeIf { it.isNotBlank() } ?: "未命名分组"
                    add(label)
                }
                add("+ 新建分组并收藏")
            }
            val selectedIndex = existingGroups.indexOfFirst {
                it.gid > 0 && it.gid == controller.currentFavGid.value
            }
            OptionSheetDialog(
                title = "选择收藏夹",
                entries = entries,
                selectedIndex = selectedIndex,
                onSelected = { idx ->
                    if (idx in existingGroups.indices) {
                        callbacks.onFavorToGroup(existingGroups[idx].gid)
                    } else if (idx == existingGroups.size) {
                        showCreateFavGroupDialog = true
                    }
                },
                onDismiss = { controller.dismissFavGroupPicker() },
            )
        }

        if (showCreateFavGroupDialog) {
            InputSheetDialog(
                title = "新建收藏夹",
                hint = "输入分组名称",
                confirmText = "创建并收藏",
                onConfirm = { name ->
                    val trimmed = name.trim()
                    if (trimmed.isNotEmpty()) {
                        callbacks.onCreateGroupAndFavor(trimmed)
                    }
                },
                onDismiss = { showCreateFavGroupDialog = false },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MiniActionRow(
    index: Int,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(modifier = Modifier.staggerEnter(index, replayKey = label), verticalAlignment = Alignment.CenterVertically) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = HViewerTheme.extendedColors.oiSurface,
            tonalElevation = 2.dp,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .let { mod ->
                    if (onLongClick != null) {
                        mod.combinedClickable(onClick = onClick, onLongClick = onLongClick)
                    } else {
                        mod.clickable(onClick = onClick)
                    }
                },
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        if (onLongClick != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (active) Color(0xFFFF4D6D)
                        else MaterialTheme.colorScheme.primaryContainer,
                contentColor = if (active) Color.White
                               else MaterialTheme.colorScheme.onPrimaryContainer,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .combinedClickable(onClick = onClick, onLongClick = onLongClick),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        } else {
            SmallFloatingActionButton(
                onClick = onClick,
                containerColor = if (active) Color(0xFFFF4D6D)
                                 else MaterialTheme.colorScheme.primaryContainer,
                contentColor = if (active) Color.White
                               else MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ThumbnailCell(
    imageUrl: String?,
    badge: String,
    isVideo: Boolean,
    aspectRatio: Float = 0.75f,
    minCellWidth: Dp = 108.dp,
    onClick: () -> Unit,
) {
    val thumbModel = rememberAdaptiveGridImageRequest(
        url = imageUrl,
        minCellWidth = minCellWidth,
        aspectRatio = aspectRatio,
        horizontalPadding = 20.dp,
        columnSpacing = 8.dp,
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = thumbModel,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (isVideo) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = HViewerIcons.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(5.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color.Black.copy(alpha = 0.6f))
                .padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = Color.White,
            )
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(80.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}
