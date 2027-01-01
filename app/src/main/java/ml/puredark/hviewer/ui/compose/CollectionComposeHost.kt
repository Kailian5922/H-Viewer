package ml.puredark.hviewer.ui.compose

import android.graphics.Bitmap
import android.graphics.Typeface
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.URLSpan
import android.text.style.UnderlineSpan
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.text.HtmlCompat
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.transformations
import coil3.size.Size as CoilSize
import coil3.transform.Transformation
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import kotlinx.coroutines.flow.collectLatest
import ml.puredark.hviewer.ui.compose.components.liquid.DampedDragAnimation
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
import ml.puredark.hviewer.ui.compose.components.rememberBoundedImageRequest
import ml.puredark.hviewer.ui.compose.components.staggerEnter
import ml.puredark.hviewer.utils.RegexValidateUtil
import org.jsoup.Jsoup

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
        fun onUploaderClick(uploader: String)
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
        val collectionReferer = mutableStateOf<String?>(null)
        val repeatedThumbnail = mutableStateOf(false)
        val loading = mutableStateOf(false)
        val favored = mutableStateOf(false)
        val showVideoTab = mutableStateOf(false)
        val pictures = mutableStateListOf<Picture>()
        val videos = mutableStateListOf<Video>()
        val tags = mutableStateListOf<Tag>()
        val comments = mutableStateListOf<Comment>()
        val headlessWebView = mutableStateOf<WebView?>(null)
        // Set by the activity right before a cover-expand return so
        // the title/capsule chrome fades out before the cover
        // shrinks back into the list card, instead of vanishing.
        val chromeExiting = mutableStateOf(false)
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
            if (!collection.referer.isNullOrBlank()) {
                collectionReferer.value = collection.referer
            }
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
    chromeProgressProvider: () -> Float,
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
            val heroReferer = controller.collectionReferer.value
            val heroRequest = remember(coverUrl, heroWidthPx, heroReferer) {
                val builder = ImageRequest.Builder(heroContext)
                    .data(coverUrl)
                    .size(heroWidthPx, heroHeightPx)
                    .memoryCacheKey("${coverUrl}#hero")
                    .placeholderMemoryCacheKey(coverUrl)
                if (!heroReferer.isNullOrBlank()) {
                    builder.httpHeaders(NetworkHeaders.Builder().set("Referer", heroReferer).build())
                }
                builder.build()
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
                // The gradient belongs to the chrome, not the cover:
                // fade it in with the title so the hero matches the
                // bare cover overlay at handover, then darkens.
                .graphicsLayer {
                    alpha = 0.25f + 0.75f * chromeProgressProvider().coerceIn(0f, 1f)
                }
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
                .graphicsLayer { alpha = chromeProgressProvider().coerceIn(0f, 1f) }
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
                .graphicsLayer {
                    val chrome = chromeProgressProvider().coerceIn(0f, 1f)
                    alpha = heroAnimState.value.coerceIn(0f, 1f) * chrome
                    translationY = (1f - chrome) * 10.dp.toPx()
                }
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
    chromeProgressProvider: () -> Float,
    onTabClick: (Int) -> Unit,
) {
    // Liquid-motion capsule segmented control, adapted from the
    // LiquidBottomTabs example in Kyant0/AndroidLiquidGlass (Apache 2.0):
    // a solid theme-color indicator driven by DampedDragAnimation, so it
    // stretches with velocity, can be dragged follow-finger and snaps to
    // a tab on release; tapping a label still switches, and pager swipes
    // move it through the same animation. Motion only, no glass material.
    val tabCount = tabTitles.size.coerceAtLeast(1)
    val density = LocalDensity.current
    val animationScope = rememberCoroutineScope()
    var dragging by remember { mutableStateOf(false) }
    var didDrag by remember { mutableStateOf(false) }
    var downX by remember { mutableStateOf(0f) }
    var dragValue by remember { mutableStateOf(pagerState.currentPage.toFloat()) }
    var containerWidthPx by remember { mutableStateOf(0f) }
    // Tab chosen on the capsule whose pager animation has not caught up
    // yet. While set, pager progress must not drive the indicator: the
    // pager still reports the old page, which snapped the indicator
    // back to the old tab before following the pager over (flash-back).
    var pendingTarget by remember { mutableStateOf<Int?>(null) }
    val currentOnTabClick by rememberUpdatedState(onTabClick)
    // Capsule drags drive the pager through one draining job so queued
    // scrollBy deltas cannot land after release and cancel the settle
    // animation (which left indicator and pager stuck mid-page).
    var queuedPagerDelta by remember { mutableFloatStateOf(0f) }
    var pagerScrollJob by remember { mutableStateOf<Job?>(null) }

    fun cancelQueuedPagerScroll() {
        queuedPagerDelta = 0f
        pagerScrollJob?.cancel()
        pagerScrollJob = null
    }

    // Ask the pager to settle on [target] unless it is already exactly
    // there. This must also run when target == currentPage: a capsule
    // drag that does not cross to the next tab has already scrolled the
    // pager part-way via scrollBy, and programmatic scrollBy does not
    // snap, so without this both pager and indicator stick mid-page.
    fun requestPagerSettle(target: Int) {
        val pos = pagerState.currentPage + pagerState.currentPageOffsetFraction
        if (kotlin.math.abs(pos - target) > 0.001f || pagerState.isScrollInProgress) {
            pendingTarget = target
            currentOnTabClick(target)
        }
    }
    val dampedDragAnimation = remember(animationScope, tabCount) {
        DampedDragAnimation(
            animationScope = animationScope,
            initialValue = pagerState.currentPage.toFloat(),
            valueRange = 0f..(tabCount - 1).toFloat(),
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 1.12f,
            onDragStarted = { position ->
                dragging = true
                pendingTarget = null
                didDrag = false
                downX = position.x
                dragValue = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                    .fastCoerceIn(0f, (tabCount - 1).toFloat())
            },
            onDragStopped = {
                dragging = false
                cancelQueuedPagerScroll()
                if (didDrag) {
                    val targetIndex = dragValue.fastRoundToInt()
                        .fastCoerceIn(0, tabCount - 1)
                    settleToValue(targetIndex.toFloat())
                    requestPagerSettle(targetIndex)
                } else if (containerWidthPx > 0f) {
                    // Plain tap anywhere on the capsule: select by position.
                    val tabWidthPx = containerWidthPx / tabCount
                    val targetIndex = (downX / tabWidthPx).toInt()
                        .fastCoerceIn(0, tabCount - 1)
                    settleToValue(targetIndex.toFloat())
                    requestPagerSettle(targetIndex)
                }
                didDrag = false
            },
            onDragAborted = {
                // Parent stole the gesture mid-drag: settle indicator and
                // pager on the nearest tab instead of freezing mid-page.
                dragging = false
                cancelQueuedPagerScroll()
                if (didDrag) {
                    val targetIndex = dragValue.fastRoundToInt()
                        .fastCoerceIn(0, tabCount - 1)
                    settleToValue(targetIndex.toFloat())
                    requestPagerSettle(targetIndex)
                }
                didDrag = false
            },
            onDrag = { size, dragAmount ->
                if (dragAmount.x != 0f) didDrag = true
                val tabWidthPx = size.width.toFloat() / tabCount
                if (tabWidthPx > 0f) {
                    val previous = dragValue
                    dragValue = (dragValue + dragAmount.x / tabWidthPx)
                        .fastCoerceIn(0f, (tabCount - 1).toFloat())
                    snapToValue(dragValue)
                    // Drive the pager content live with the capsule drag,
                    // not just the indicator; release then settles both.
                    val pageSize = pagerState.layoutInfo.pageSize
                    val deltaPx = (dragValue - previous) * pageSize
                    if (pageSize > 0 && deltaPx != 0f) {
                        queuedPagerDelta += deltaPx
                        if (pagerScrollJob?.isActive != true) {
                            pagerScrollJob = animationScope.launch {
                                while (queuedPagerDelta != 0f) {
                                    val delta = queuedPagerDelta
                                    queuedPagerDelta = 0f
                                    pagerState.scrollBy(delta)
                                }
                                pagerScrollJob = null
                            }
                        }
                    }
                }
            },
        )
    }
    // Pager finger swipes drive the indicator when it is not being
    // dragged directly and no capsule-chosen tab is still animating in.
    LaunchedEffect(dampedDragAnimation, pagerState) {
        snapshotFlow {
            Triple(
                pagerState.currentPage + pagerState.currentPageOffsetFraction,
                pagerState.isScrollInProgress,
                pagerState.currentPage,
            )
        }.collectLatest { (pos, scrolling, page) ->
            val pending = pendingTarget
            if (pending != null) {
                if (!scrolling && page == pending &&
                    kotlin.math.abs(pos - pending) <= 0.001f
                ) {
                    pendingTarget = null
                    dampedDragAnimation.snapToValue(pending.toFloat())
                    dampedDragAnimation.resetVelocity()
                }
                // Otherwise the pager is still catching up; leave the
                // indicator settled on the chosen tab.
            } else if (!dragging) {
                dampedDragAnimation.snapToValue(
                    pos.fastCoerceIn(0f, (tabCount - 1).toFloat()),
                )
                if (!scrolling) {
                    dampedDragAnimation.resetVelocity()
                }
            }
        }
    }
    // Safety: keep checking while a target is pending (the old one-shot
    // check gave up if the pager was still scrolling at 800ms, leaving
    // the guard up forever). Once the pager stops: arrived -> clear;
    // stopped mid-page on the target page -> re-issue the settle;
    // stopped on another page (user grabbed it) -> drop the guard and
    // resync to wherever the pager actually is.
    LaunchedEffect(pendingTarget) {
        val pending = pendingTarget ?: return@LaunchedEffect
        while (pendingTarget == pending) {
            kotlinx.coroutines.delay(800)
            if (pendingTarget != pending || pagerState.isScrollInProgress) continue
            val pos = pagerState.currentPage + pagerState.currentPageOffsetFraction
            when {
                kotlin.math.abs(pos - pending) <= 0.001f -> {
                    pendingTarget = null
                    dampedDragAnimation.snapToValue(pending.toFloat())
                    dampedDragAnimation.resetVelocity()
                }
                pagerState.currentPage == pending -> currentOnTabClick(pending)
                else -> {
                    pendingTarget = null
                    dampedDragAnimation.snapToValue(
                        pos.fastCoerceIn(0f, (tabCount - 1).toFloat()),
                    )
                    dampedDragAnimation.resetVelocity()
                }
            }
        }
    }

    val trackColor = MaterialTheme.colorScheme.surfaceContainer
    val indicatorColor = MaterialTheme.colorScheme.primaryContainer

    BoxWithConstraints(
        modifier = Modifier
            .graphicsLayer {
                val chrome = chromeProgressProvider().coerceIn(0f, 1f)
                alpha = chrome
                translationY = (1f - chrome) * 14.dp.toPx()
            }
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .height(44.dp)
            .onSizeChanged { containerWidthPx = it.width.toFloat() }
            .then(dampedDragAnimation.modifier),
    ) {
        val tabWidth = (maxWidth - 8.dp) / tabCount
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(999.dp))
                .drawBehind { drawRect(trackColor) },
        )
        // Solid liquid indicator, draggable follow-finger; press swell and
        // velocity stretch give the liquid feel.
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        x = (4.dp + tabWidth * dampedDragAnimation.value).roundToPx(),
                        y = 4.dp.roundToPx(),
                    )
                }
                .width(tabWidth)
                .height(36.dp)
                .graphicsLayer {
                    scaleX = dampedDragAnimation.scaleX
                    scaleY = dampedDragAnimation.scaleY
                    val speed = kotlin.math.abs(dampedDragAnimation.velocity) / 50f
                    scaleX /= 1f - (speed * 0.75f).fastCoerceIn(0f, 0.2f)
                    scaleY *= 1f - (speed * 0.25f).fastCoerceIn(0f, 0.2f)
                }
                .clip(RoundedCornerShape(percent = 50))
                .background(indicatorColor),
        )
        Row(modifier = Modifier.fillMaxSize()) {
            tabTitles.forEachIndexed { idx, label ->
                val selected = pagerState.currentPage == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(999.dp)),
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
    // The video tab is inserted between 目录 and 详情 once videos load,
    // shifting 详情 from index 1 to 2. Keep the user on the same tab by
    // identity instead of leaving the pager (and capsule) pointing at
    // whatever page now occupies the old index.
    var previousTabTitles by remember { mutableStateOf(tabTitles) }
    LaunchedEffect(tabTitles) {
        if (previousTabTitles != tabTitles) {
            val currentTitle = previousTabTitles.getOrNull(pagerState.currentPage)
            val newIndex = currentTitle?.let { tabTitles.indexOf(it) } ?: -1
            previousTabTitles = tabTitles
            if (newIndex >= 0 && newIndex != pagerState.currentPage) {
                pagerState.scrollToPage(newIndex)
            }
        }
    }
    // Play-once keys for thumbnail entrances, same logic as the main
    // list cards: new pages animate, scroll-back does not replay.
    val seenThumbKeys = remember { mutableSetOf<String>() }
    val scope = rememberCoroutineScope()
    var fabExpanded by remember { mutableStateOf(false) }
    var showCreateFavGroupDialog by remember { mutableStateOf(false) }
    // Chrome entrance: the cover expand hands over a bare hero, so
    // the title and capsule tab bar fade/rise in right after it
    // lands instead of popping. Same expo-out curve as the expand;
    // capsule trails the title slightly. On a cover-expand return
    // the activity flips chromeExiting and both fade out before
    // the cover shrinks. Push entries just get the same gentle
    // entrance riding the slide-in.
    var chromeEntered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { chromeEntered = true }
    val chromeExiting = controller.chromeExiting.value
    val chromeEasing = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
    val titleChrome by animateFloatAsState(
        targetValue = if (chromeEntered && !chromeExiting) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (chromeExiting) 160 else 280,
            delayMillis = if (chromeExiting) 0 else 40,
            easing = chromeEasing,
        ),
        label = "titleChrome",
    )
    val capsuleChrome by animateFloatAsState(
        targetValue = if (chromeEntered && !chromeExiting) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (chromeExiting) 160 else 280,
            delayMillis = if (chromeExiting) 0 else 90,
            easing = chromeEasing,
        ),
        label = "capsuleChrome",
    )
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
                chromeProgressProvider = { titleChrome },
                onBack = remember(callbacks) { { callbacks.onBack() } },
            )

            if (controller.loading.value) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                )
            }

            // Key by the tab set: when the video tab appears/disappears,
            // reset the capsule's drag/pending state (old indices would
            // point at different tabs) and recompute indicator geometry
            // for the new tab count from a clean state.
            key(tabTitles) {
                CapsuleTabBar(
                    tabTitles = tabTitles,
                    pagerState = pagerState,
                    chromeProgressProvider = { capsuleChrome },
                    onTabClick = remember(scope, pagerState) {
                        { idx -> scope.launch { pagerState.animateScrollToPage(idx) } }
                    },
                )
            }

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
                        val spriteSlices by remember {
                            derivedStateOf {
                                if (!controller.repeatedThumbnail.value) {
                                    emptyList()
                                } else {
                                    val pics = controller.pictures
                                    val counts = HashMap<String, Int>(pics.size)
                                    for (p in pics) {
                                        val t = p.thumbnail
                                        if (!t.isNullOrEmpty()) {
                                            counts[t] = (counts[t] ?: 0) + 1
                                        }
                                    }
                                    val seen = HashMap<String, Int>(counts.size)
                                    List(pics.size) { i ->
                                        val t = pics[i].thumbnail
                                        if (t.isNullOrEmpty()) {
                                            0 to 1
                                        } else {
                                            val total = counts[t] ?: 1
                                            val sIdx = seen[t] ?: 0
                                            seen[t] = sIdx + 1
                                            sIdx to total
                                        }
                                    }
                                }
                            }
                        }
                        val fallbackReferer = controller.collectionReferer.value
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
                                    val slice = spriteSlices.getOrNull(idx)
                                    val thumbReferer = pic.referer?.takeIf { it.isNotBlank() } ?: fallbackReferer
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
                                            referer = thumbReferer,
                                            spriteIndex = slice?.first ?: 0,
                                            spriteCount = slice?.second ?: 1,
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
                                            badge = vid.title?.takeIf { it.isNotBlank() } ?: "视频 ${idx + 1}",
                                            isVideo = true,
                                            referer = fallbackReferer,
                                            onClick = remember(idx, callbacks) { { callbacks.onVideoClick(idx) } },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    "视频" -> {
                        val fallbackReferer = controller.collectionReferer.value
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
                                        badge = vid.title?.takeIf { it.isNotBlank() } ?: "视频 ${idx + 1}",
                                        isVideo = true,
                                        aspectRatio = 16f / 10f,
                                        minCellWidth = 148.dp,
                                        referer = fallbackReferer,
                                        onClick = remember(idx, callbacks) { { callbacks.onVideoClick(idx) } },
                                    )
                                }
                            }
                        }
                    }

                    "详情" -> {
                        val uriHandler = LocalUriHandler.current
                        val linkColor = MaterialTheme.colorScheme.primary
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
                                        UploaderRow(
                                            uploader = controller.uploader.value,
                                            onUploaderClick = callbacks::onUploaderClick,
                                        )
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
                                val parsedDesc = remember(
                                    controller.description.value,
                                    controller.collectionReferer.value,
                                    linkColor,
                                    uriHandler,
                                ) {
                                    parseHtmlContent(
                                        rawHtml = controller.description.value,
                                        baseUrl = controller.collectionReferer.value,
                                        linkColor = linkColor,
                                        uriHandler = uriHandler,
                                        extractImages = false,
                                    )
                                }
                                HViewerCard {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(22.dp))
                                            .combinedClickable(
                                                onClick = {},
                                                onLongClick = { callbacks.onCopyText(parsedDesc.text.text) },
                                            )
                                            .padding(16.dp),
                                    ) {
                                        Text(
                                            text = parsedDesc.text,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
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
                            val uriHandler = LocalUriHandler.current
                            val linkColor = MaterialTheme.colorScheme.primary
                            val fallbackReferer = controller.collectionReferer.value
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
                                    val commentBaseUrl = comment.referer?.takeIf { it.isNotBlank() }
                                        ?: fallbackReferer
                                    val parsedComment = remember(
                                        comment.content,
                                        commentBaseUrl,
                                        linkColor,
                                        uriHandler,
                                    ) {
                                        parseHtmlContent(
                                            rawHtml = comment.content ?: "",
                                            baseUrl = commentBaseUrl,
                                            linkColor = linkColor,
                                            uriHandler = uriHandler,
                                            extractImages = true,
                                        )
                                    }
                                    HViewerCard {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(14.dp),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            verticalAlignment = Alignment.Top,
                                        ) {
                                            CommentAvatar(
                                                avatarUrl = comment.avatar,
                                                author = comment.author,
                                                referer = commentBaseUrl,
                                            )
                                            Column(
                                                modifier = Modifier.weight(1f),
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
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                    if (!comment.datetime.isNullOrEmpty()) {
                                                        Spacer(Modifier.width(8.dp))
                                                        Text(
                                                            text = comment.datetime,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                    }
                                                }
                                                if (parsedComment.text.isNotEmpty()) {
                                                    Text(
                                                        text = parsedComment.text,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                    )
                                                }
                                                if (parsedComment.imageUrls.isNotEmpty()) {
                                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        parsedComment.imageUrls.forEach { imgUrl ->
                                                            val imgModel = rememberBoundedImageRequest(
                                                                url = imgUrl,
                                                                width = 240.dp,
                                                                height = 180.dp,
                                                                referer = commentBaseUrl,
                                                            )
                                                            AsyncImage(
                                                                model = imgModel,
                                                                contentDescription = null,
                                                                contentScale = ContentScale.Fit,
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .heightIn(max = 200.dp)
                                                                    .clip(RoundedCornerShape(10.dp))
                                                                    .background(MaterialTheme.colorScheme.surfaceContainer),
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
                    onLongClick = {
                        fabExpanded = false
                        callbacks.onRequestFavorGroups()
                    },
                ) {
                    fabExpanded = false
                    // favor() handles both states: auto-classify (or picker
                    // when the switch is off) to add, plain toggle to remove.
                    callbacks.onFavor()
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
    referer: String? = null,
    spriteIndex: Int = 0,
    spriteCount: Int = 1,
    onClick: () -> Unit,
) {
    val thumbModel = if (spriteCount > 1 && !imageUrl.isNullOrEmpty()) {
        val context = LocalContext.current
        remember(imageUrl, referer, spriteIndex, spriteCount, context) {
            val builder = ImageRequest.Builder(context)
                .data(imageUrl)
                .size(CoilSize.ORIGINAL)
                .allowHardware(false)
                .transformations(RepeatedThumbnailTransformation(spriteIndex, spriteCount))
            if (!referer.isNullOrEmpty()) {
                builder.httpHeaders(NetworkHeaders.Builder().set("Referer", referer).build())
            }
            builder.build()
        }
    } else {
        rememberAdaptiveGridImageRequest(
            url = imageUrl,
            minCellWidth = minCellWidth,
            aspectRatio = aspectRatio,
            horizontalPadding = 20.dp,
            columnSpacing = 8.dp,
            referer = referer,
        )
    }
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CommentAvatar(
    avatarUrl: String?,
    author: String?,
    referer: String?,
) {
    val initial = remember(author) {
        author?.trim()?.firstOrNull()?.uppercaseChar()?.toString() ?: "匿"
    }
    val avatarModel = rememberBoundedImageRequest(
        url = avatarUrl?.takeIf { it.isNotBlank() },
        width = 36.dp,
        height = 36.dp,
        referer = referer,
    )
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        if (avatarModel != null) {
            AsyncImage(
                model = avatarModel,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private class RepeatedThumbnailTransformation(
    private val sliceIndex: Int,
    private val sliceCount: Int,
) : Transformation() {
    override val cacheKey: String = "RepeatedThumbnailTransformation($sliceIndex/$sliceCount)"

    override suspend fun transform(input: Bitmap, size: CoilSize): Bitmap {
        if (sliceCount <= 1 || sliceIndex < 0 || sliceIndex >= sliceCount) return input
        val srcW = input.width
        val srcH = input.height
        if (srcW <= 0 || srcH <= 0) return input

        val cropX: Int
        val cropY: Int
        val cropW: Int
        val cropH: Int
        if (srcW >= srcH) {
            val tileW = srcW / sliceCount
            if (tileW <= 0 || tileW * 2 <= srcH) return input
            val startX = tileW * sliceIndex
            if (startX >= srcW) return input
            cropX = startX
            cropY = 0
            cropW = minOf(tileW, srcW - startX)
            cropH = srcH
        } else {
            val tileH = srcH / sliceCount
            if (tileH <= 0 || tileH * 2 <= srcW) return input
            val startY = tileH * sliceIndex
            if (startY >= srcH) return input
            cropX = 0
            cropY = startY
            cropW = srcW
            cropH = minOf(tileH, srcH - startY)
        }
        if (cropW <= 0 || cropH <= 0) return input
        return Bitmap.createBitmap(input, cropX, cropY, cropW, cropH)
    }
}

private val BARE_URL_REGEX = Regex("https?://[^\\s<>\"'()\\[\\]]+")

private data class ParsedHtmlContent(
    val text: AnnotatedString,
    val imageUrls: List<String>,
)

private fun parseHtmlContent(
    rawHtml: String,
    baseUrl: String?,
    linkColor: Color,
    uriHandler: UriHandler,
    extractImages: Boolean = false,
): ParsedHtmlContent {
    if (rawHtml.isEmpty()) return ParsedHtmlContent(AnnotatedString(""), emptyList())
    val extractedImages = mutableListOf<String>()
    val cleanedHtml = if (rawHtml.contains("<img", ignoreCase = true)) {
        try {
            val doc = Jsoup.parseBodyFragment(rawHtml)
            for (img in doc.select("img")) {
                if (extractImages) {
                    val src = img.attr("data-src").ifBlank { img.attr("src") }.trim()
                    if (src.isNotEmpty()) {
                        val abs = RegexValidateUtil.getAbsoluteUrlFromRelative(src, baseUrl)
                        if (!abs.isNullOrBlank()) extractedImages.add(abs)
                    }
                }
                img.remove()
            }
            doc.body().html()
        } catch (_: Throwable) {
            rawHtml
        }
    } else {
        rawHtml
    }

    val spanned = HtmlCompat.fromHtml(cleanedHtml, HtmlCompat.FROM_HTML_MODE_COMPACT)
    val full = spanned.toString()
    var startTrim = 0
    var endTrim = full.length
    while (startTrim < endTrim && (full[startTrim] == '\n' || full[startTrim] == '\r' || full[startTrim] == '\uFFFC')) {
        startTrim++
    }
    while (endTrim > startTrim && (full[endTrim - 1] == '\n' || full[endTrim - 1] == '\r' || full[endTrim - 1] == ' ' || full[endTrim - 1] == '\uFFFC')) {
        endTrim--
    }
    val trimmed = full.substring(startTrim, endTrim).replace('\uFFFC', ' ')
    val linkRanges = mutableListOf<IntRange>()

    val annotated = buildAnnotatedString {
        append(trimmed)
        for (span in spanned.getSpans(0, spanned.length, Any::class.java)) {
            val s = (spanned.getSpanStart(span) - startTrim).coerceIn(0, trimmed.length)
            val e = (spanned.getSpanEnd(span) - startTrim).coerceIn(0, trimmed.length)
            if (s >= e) continue
            when (span) {
                is URLSpan -> {
                    val resolved = RegexValidateUtil.getAbsoluteUrlFromRelative(span.url, baseUrl)
                        ?.trim().orEmpty()
                    if (resolved.isNotEmpty()) {
                        linkRanges.add(s until e)
                        addLink(
                            url = LinkAnnotation.Url(
                                url = resolved,
                                styles = TextLinkStyles(
                                    style = SpanStyle(
                                        color = linkColor,
                                        textDecoration = TextDecoration.Underline,
                                    ),
                                ),
                                linkInteractionListener = {
                                    try {
                                        uriHandler.openUri(resolved)
                                    } catch (_: Throwable) {
                                    }
                                },
                            ),
                            start = s,
                            end = e,
                        )
                    }
                }
                is StyleSpan -> {
                    when (span.style) {
                        Typeface.BOLD -> addStyle(SpanStyle(fontWeight = FontWeight.Bold), s, e)
                        Typeface.ITALIC -> addStyle(SpanStyle(fontStyle = FontStyle.Italic), s, e)
                        Typeface.BOLD_ITALIC -> addStyle(
                            SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic),
                            s,
                            e,
                        )
                    }
                }
                is UnderlineSpan -> addStyle(SpanStyle(textDecoration = TextDecoration.Underline), s, e)
                is StrikethroughSpan -> addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough), s, e)
                is ForegroundColorSpan -> {
                    val rawColor = span.foregroundColor
                    val argb = if ((rawColor ushr 24) == 0) (rawColor or 0xFF000000.toInt()) else rawColor
                    addStyle(SpanStyle(color = Color(argb)), s, e)
                }
                is TypefaceSpan -> {
                    if (span.family == "monospace") {
                        addStyle(SpanStyle(fontFamily = FontFamily.Monospace), s, e)
                    }
                }
            }
        }
        for (match in BARE_URL_REGEX.findAll(trimmed)) {
            val s = match.range.first
            val e = match.range.last + 1
            val overlaps = linkRanges.any { s < it.last + 1 && e > it.first }
            if (!overlaps) {
                val url = match.value
                addLink(
                    url = LinkAnnotation.Url(
                        url = url,
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = linkColor,
                                textDecoration = TextDecoration.Underline,
                            ),
                        ),
                        linkInteractionListener = {
                            try {
                                uriHandler.openUri(url)
                            } catch (_: Throwable) {
                            }
                        },
                    ),
                    start = s,
                    end = e,
                )
            }
        }
    }
    return ParsedHtmlContent(annotated, extractedImages)
}

@Composable
private fun UploaderRow(uploader: String, onUploaderClick: (String) -> Unit) {
    // Some sources join multiple authors with " / "; make each name
    // independently searchable instead of searching the joined string.
    val names = uploader.split(" / ").map { it.trim() }.filter { it.isNotEmpty() }
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "作者 / 上传",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(80.dp),
        )
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            names.forEachIndexed { index, name ->
                Text(
                    text = if (index < names.lastIndex) "$name /" else name,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = FontWeight.Medium,
                        textDecoration = TextDecoration.Underline,
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { onUploaderClick(name) }
                        .padding(horizontal = 2.dp, vertical = 1.dp),
                )
            }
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
