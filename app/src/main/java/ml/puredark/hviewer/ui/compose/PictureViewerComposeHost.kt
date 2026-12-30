package ml.puredark.hviewer.ui.compose

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as ComposeSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import coil3.compose.SubcomposeAsyncImage
import coil3.compose.SubcomposeAsyncImageContent
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.size.Dimension
import coil3.size.Scale
import kotlin.math.abs
import kotlinx.coroutines.launch
import ml.puredark.hviewer.beans.Picture
import ml.puredark.hviewer.ui.activities.BaseActivity
import ml.puredark.hviewer.ui.compose.components.FloatingSheetDialog
import ml.puredark.hviewer.ui.compose.components.HViewerIcons
import ml.puredark.hviewer.ui.compose.components.OptionSheetDialog
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme

/**
 * Pure native Jetpack Compose image viewer replacing activity_picture_viewer.xml.
 */
object PictureViewerComposeHost {

    interface Callbacks {
        fun onBack()
        fun onPageChanged(index: Int)
        fun onToggleHighRes()
        fun onRotateScreen()
        fun onRequestResolvePic(index: Int)
        fun onRetryPicture(index: Int)
        fun onSavePicture(index: Int)
        fun onSharePicture(index: Int)
        fun onShowInfo(index: Int)
    }

    class Controller(private val activity: BaseActivity) {
        val pictures = mutableStateListOf<Picture>()
        val resolvedUrls = mutableStateListOf<String>()
        val previousUrls = mutableStateMapOf<Int, String>()
        val resolvedReferers = mutableStateMapOf<Int, String>()
        val resolutionFailed = mutableStateMapOf<Int, Boolean>()
        val retryNonces = mutableStateMapOf<Int, Int>()
        val currentIndex = mutableIntStateOf(0)
        val isVertical = mutableStateOf(false)
        val reverseLayout = mutableStateOf(false)
        val highResEnabled = mutableStateOf(false)
        val oneHandMode = mutableStateOf(false)
        val preloadPages = mutableIntStateOf(2)
        val defaultHeaders = mutableStateOf<Map<String, String>>(emptyMap())
        val infoLines = mutableStateOf<String?>(null)

        /** (target logical index, sequence) page jump request, e.g. volume keys. */
        val pageRequest = mutableStateOf<Pair<Int, Int>?>(null)
        var lastRequestedPage: Int? = null
        private var pageRequestSeq = 0

        /**
         * Relative page turn. Rapid presses accumulate from the last
         * requested page instead of the still-animating current page.
         */
        fun requestRelativePage(delta: Int) {
            val total = pictures.size
            if (total == 0) return
            val base = lastRequestedPage ?: currentIndex.intValue
            val target = (base + delta).coerceIn(0, total - 1)
            lastRequestedPage = target
            pageRequest.value = target to ++pageRequestSeq
        }

        fun setPictures(list: List<Picture>) {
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
                        val added = list.subList(curSize, list.size)
                        pictures.addAll(added)
                        added.forEach { pic ->
                            resolvedUrls.add(bestInitialUrl(pic))
                        }
                    }
                    return
                }
            }
            pictures.clear()
            pictures.addAll(list)
            resolvedUrls.clear()
            previousUrls.clear()
            resolvedReferers.clear()
            resolutionFailed.clear()
            retryNonces.clear()
            list.forEach { pic ->
                resolvedUrls.add(bestInitialUrl(pic))
            }
        }

        @JvmOverloads
        fun updateResolvedUrl(index: Int, url: String, referer: String? = null) {
            if (index in resolvedUrls.indices) {
                val cur = resolvedUrls[index]
                if (cur.isNotEmpty() && cur != url) {
                    previousUrls[index] = cur
                }
                resolvedUrls[index] = url
                if (!referer.isNullOrEmpty()) {
                    resolvedReferers[index] = referer
                }
                resolutionFailed.remove(index)
            }
        }

        fun clearResolvedUrlForRetry(index: Int) {
            if (index in resolvedUrls.indices) {
                resolvedUrls[index] = ""
                previousUrls.remove(index)
                resolutionFailed.remove(index)
            }
        }

        fun markResolutionFailed(index: Int, failed: Boolean) {
            if (failed) {
                resolutionFailed[index] = true
            } else {
                resolutionFailed.remove(index)
            }
        }

        fun bumpRetryNonce(index: Int) {
            retryNonces[index] = (retryNonces[index] ?: 0) + 1
        }

        fun bestInitialUrl(pic: Picture): String {
            if (!pic.pic.isNullOrEmpty()) {
                return if (highResEnabled.value && !pic.highRes.isNullOrEmpty()) {
                    pic.highRes
                } else {
                    pic.pic
                }
            }
            return ""
        }

        fun attach(initialPos: Int, callbacks: Callbacks) {
            currentIndex.intValue = initialPos.coerceAtLeast(0)
            activity.setContent {
                HViewerTheme(darkTheme = true) {
                    PictureViewerScreen(
                        controller = this,
                        callbacks = callbacks,
                    )
                }
            }
        }
    }
}

private fun buildPictureImageRequest(
    context: Context,
    imageUrl: String,
    referer: String?,
    defaultHeaders: Map<String, String>,
    placeholderUrl: String?,
    widthPx: Int,
    heightPx: Int,
    contentScale: ContentScale,
    retryNonce: Int = 0,
): ImageRequest {
    val builder = ImageRequest.Builder(context).data(imageUrl)
    if (widthPx > 0) {
        if (contentScale == ContentScale.Fit && heightPx > 0) {
            builder.size(widthPx, heightPx).scale(Scale.FIT)
        } else {
            builder.size(Dimension.Pixels(widthPx), Dimension.Undefined).scale(Scale.FIT)
        }
    }
    if (!placeholderUrl.isNullOrEmpty() && placeholderUrl != imageUrl) {
        builder.placeholderMemoryCacheKey(placeholderUrl)
    }
    if (retryNonce > 0) {
        builder.memoryCacheKeyExtra("retry", retryNonce.toString())
        builder.memoryCachePolicy(CachePolicy.WRITE_ONLY)
        builder.diskCachePolicy(CachePolicy.WRITE_ONLY)
    }
    if (!referer.isNullOrEmpty() || defaultHeaders.isNotEmpty()) {
        val headersBuilder = NetworkHeaders.Builder()
        for ((k, v) in defaultHeaders) {
            if (k.isNotEmpty() && v.isNotEmpty()) {
                headersBuilder.set(k, v)
            }
        }
        if (!referer.isNullOrEmpty()) {
            headersBuilder.set("Referer", referer)
        }
        builder.httpHeaders(headersBuilder.build())
    }
    return builder.build()
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PictureViewerScreen(
    controller: PictureViewerComposeHost.Controller,
    callbacks: PictureViewerComposeHost.Callbacks,
) {
    val total = controller.pictures.size
    val isVertical = controller.isVertical.value
    val reverse = controller.reverseLayout.value
    val preloadPages = controller.preloadPages.intValue
    val defaultHeaders = controller.defaultHeaders.value
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showBars by remember { mutableStateOf(false) }
    var longPressIndex by remember { mutableStateOf<Int?>(null) }
    var showJumpDialog by remember { mutableStateOf(false) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val enqueuedPreloads = remember(controller.pictures.firstOrNull()) { mutableMapOf<Int, String>() }

    val pagerState = rememberPagerState(
        initialPage = if (reverse && total > 0) {
            (total - 1 - controller.currentIndex.intValue.coerceIn(0, total - 1))
        } else {
            controller.currentIndex.intValue.coerceIn(0, (total - 1).coerceAtLeast(0))
        },
        pageCount = { total.coerceAtLeast(1) },
    )
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = controller.currentIndex.intValue.coerceIn(0, (total - 1).coerceAtLeast(0)),
    )

    // Preserve logical page when pages append in RTL mode (where page 0 is at the end).
    var knownTotal by remember { mutableIntStateOf(total) }
    LaunchedEffect(total, reverse) {
        if (!isVertical && reverse && total > knownTotal && total > 0) {
            val targetPage = (total - 1 - controller.currentIndex.intValue).coerceIn(0, total - 1)
            if (pagerState.currentPage != targetPage) {
                pagerState.scrollToPage(targetPage)
            }
        }
        knownTotal = total
    }

    if (!isVertical) {
        LaunchedEffect(pagerState.currentPage) {
            val logical = if (reverse && total > 0) (total - 1 - pagerState.currentPage) else pagerState.currentPage
            controller.currentIndex.intValue = logical
            callbacks.onPageChanged(logical)
            callbacks.onRequestResolvePic(logical)
        }
    } else {
        LaunchedEffect(listState.firstVisibleItemIndex) {
            val idx = listState.firstVisibleItemIndex
            controller.currentIndex.intValue = idx
            callbacks.onPageChanged(idx)
            callbacks.onRequestResolvePic(idx)
        }
    }

    // Prefetch adjacent images into Coil memory/disk cache honoring KEY_PREF_VIEW_PRELOAD_PAGES.
    val curIdx = controller.currentIndex.intValue
    val preloadEnd = (curIdx + preloadPages).coerceAtMost((total - 1).coerceAtLeast(0))
    val preloadStart = (curIdx - 1).coerceAtLeast(0)
    val preloadSnapshot = if (total > 0 && preloadPages > 0) {
        (preloadStart..preloadEnd).map { idx ->
            val url = if (controller.resolutionFailed[idx] == true) {
                ""
            } else {
                controller.resolvedUrls.getOrNull(idx).orEmpty()
            }
            val ref = controller.resolvedReferers[idx] ?: controller.pictures.getOrNull(idx)?.referer
            Triple(idx, url, ref)
        }
    } else emptyList()
    LaunchedEffect(curIdx, preloadSnapshot, viewportSize, isVertical, defaultHeaders) {
        if (viewportSize.width <= 0 || preloadSnapshot.isEmpty()) return@LaunchedEffect
        val loader = SingletonImageLoader.get(context)
        val scale = if (isVertical) ContentScale.FillWidth else ContentScale.Fit
        for ((idx, url, referer) in preloadSnapshot) {
            if (idx == curIdx || url.isEmpty()) continue
            if (enqueuedPreloads[idx] == url) continue
            // Wait until page's actual image URL (pic/highRes) is ready if indirected,
            // or preload directly when url is the picture itself.
            enqueuedPreloads[idx] = url
            loader.enqueue(
                buildPictureImageRequest(
                    context = context,
                    imageUrl = url,
                    referer = referer,
                    defaultHeaders = defaultHeaders,
                    placeholderUrl = null,
                    widthPx = viewportSize.width,
                    heightPx = viewportSize.height,
                    contentScale = scale,
                ),
            )
        }
    }

    val triggerRetry: (Int) -> Unit = { idx ->
        enqueuedPreloads.remove(idx)
        controller.markResolutionFailed(idx, false)
        controller.bumpRetryNonce(idx)
        callbacks.onRetryPicture(idx)
    }

    // Volume-key page turns (and any other programmatic jump).
    val pageRequest = controller.pageRequest.value
    LaunchedEffect(pageRequest) {
        if (pageRequest != null && total > 0) {
            val target = pageRequest.first.coerceIn(0, total - 1)
            if (isVertical) {
                listState.animateScrollToItem(target)
            } else {
                pagerState.animateScrollToPage(
                    if (reverse) (total - 1 - target) else target,
                )
            }
        }
    }
    // Once scrolling settles, volume keys count from the visible page again.
    LaunchedEffect(pagerState.isScrollInProgress, listState.isScrollInProgress) {
        if (!pagerState.isScrollInProgress && !listState.isScrollInProgress) {
            controller.lastRequestedPage = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { viewportSize = it },
    ) {
        if (total == 0) {
            CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier.align(Alignment.Center),
            )
        } else if (isVertical) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(
                    controller.pictures,
                    key = { idx, pic -> "pic_${idx}_${pic.url ?: pic.thumbnail}" },
                    contentType = { _, _ -> "picture" },
                ) { idx, pic ->
                    val url = controller.resolvedUrls.getOrNull(idx).orEmpty()
                    val referer = controller.resolvedReferers[idx] ?: pic.referer
                    val placeholderUrl = controller.previousUrls[idx] ?: pic.thumbnail
                    val isFailed = controller.resolutionFailed[idx] == true
                    val retryNonce = controller.retryNonces[idx] ?: 0
                    LaunchedEffect(idx, url) {
                        callbacks.onRequestResolvePic(idx)
                    }
                    ZoomablePicture(
                        pageKey = idx,
                        imageUrl = url,
                        referer = referer,
                        defaultHeaders = defaultHeaders,
                        placeholderUrl = placeholderUrl,
                        viewportSize = viewportSize,
                        contentScale = ContentScale.FillWidth,
                        isResolutionFailed = isFailed,
                        retryNonce = retryNonce,
                        onRetry = { triggerRetry(idx) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(idx) {
                                detectTapGestures(
                                    onTap = { pos ->
                                        val h = size.height
                                        when {
                                            pos.y < h / 3f -> controller.requestRelativePage(
                                                if (controller.oneHandMode.value) 1 else -1,
                                            )
                                            pos.y > h * 2 / 3f ->
                                                controller.requestRelativePage(1)
                                            else -> showBars = !showBars
                                        }
                                    },
                                    onLongPress = { longPressIndex = idx },
                                )
                            },
                    )
                }
            }
        } else {
            HorizontalPager(
                state = pagerState,
                key = { page ->
                    val logical = if (reverse) (total - 1 - page) else page
                    "p_$logical"
                },
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val logical = if (reverse) (total - 1 - page) else page
                val pic = controller.pictures.getOrNull(logical)
                val url = controller.resolvedUrls.getOrNull(logical).orEmpty()
                val referer = controller.resolvedReferers[logical] ?: pic?.referer
                val placeholderUrl = controller.previousUrls[logical] ?: pic?.thumbnail
                val isFailed = controller.resolutionFailed[logical] == true
                val retryNonce = controller.retryNonces[logical] ?: 0
                LaunchedEffect(logical, url) {
                    callbacks.onRequestResolvePic(logical)
                }
                ZoomablePicture(
                    pageKey = logical,
                    imageUrl = url,
                    referer = referer,
                    defaultHeaders = defaultHeaders,
                    placeholderUrl = placeholderUrl,
                    viewportSize = viewportSize,
                    contentScale = ContentScale.Fit,
                    isResolutionFailed = isFailed,
                    retryNonce = retryNonce,
                    onRetry = { triggerRetry(logical) },
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(logical, reverse) {
                            detectTapGestures(
                                onTap = { pos ->
                                    val w = size.width
                                    val oneHand = controller.oneHandMode.value
                                    when {
                                        pos.x < w / 3f -> controller.requestRelativePage(
                                            if (oneHand || reverse) 1 else -1,
                                        )
                                        pos.x > w * 2 / 3f -> controller.requestRelativePage(
                                            if (oneHand || !reverse) 1 else -1,
                                        )
                                        else -> showBars = !showBars
                                    }
                                },
                                onLongPress = { longPressIndex = logical },
                            )
                        },
                )
            }
        }

        // Page counter badge
        if (total > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 12.dp, bottom = if (showBars) 74.dp else 14.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable { showJumpDialog = true }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            ) {
                Text(
                    text = "${controller.currentIndex.intValue + 1} / $total",
                    color = Color.White,
                    fontSize = 12.sp,
                )
            }
        }

        // Top bar
        AnimatedVisibility(
            visible = showBars,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.65f))
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .clickable { callbacks.onBack() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = HViewerIcons.ArrowBack,
                        contentDescription = "返回",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "${controller.currentIndex.intValue + 1} / $total",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Bottom bar
        AnimatedVisibility(
            visible = showBars,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.72f))
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ViewerBarAction(
                    label = if (controller.highResEnabled.value) "高清" else "普清",
                    onClick = { callbacks.onToggleHighRes() },
                )
                ViewerBarAction(
                    label = "旋转",
                    onClick = { callbacks.onRotateScreen() },
                )
                ViewerBarAction(
                    label = "信息",
                    onClick = { callbacks.onShowInfo(controller.currentIndex.intValue) },
                )
                ViewerBarAction(
                    label = "保存",
                    onClick = { callbacks.onSavePicture(controller.currentIndex.intValue) },
                )
            }
        }
    }

    longPressIndex?.let { idx ->
        OptionSheetDialog(
            title = "图片操作 (${idx + 1}/$total)",
            entries = listOf("保存图片", "分享图片", "查看信息"),
            selectedIndex = -1,
            onSelected = { which ->
                when (which) {
                    0 -> callbacks.onSavePicture(idx)
                    1 -> callbacks.onSharePicture(idx)
                    2 -> callbacks.onShowInfo(idx)
                }
            },
            onDismiss = { longPressIndex = null },
        )
    }

    if (showJumpDialog && total > 1) {
        var sliderVal by remember { mutableFloatStateOf((controller.currentIndex.intValue + 1).toFloat()) }
        FloatingSheetDialog(
            title = "跳转到页码",
            onDismiss = { showJumpDialog = false },
        ) {
            Text(
                text = "第 ${sliderVal.toInt()} 页 / 共 $total 页",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(10.dp))
            Slider(
                value = sliderVal,
                onValueChange = { sliderVal = it },
                valueRange = 1f..total.toFloat(),
                steps = (total - 2).coerceAtLeast(0),
            )
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable {
                        val target = (sliderVal.toInt() - 1).coerceIn(0, total - 1)
                        showJumpDialog = false
                        scope.launch {
                            if (isVertical) {
                                listState.scrollToItem(target)
                            } else {
                                val page = if (reverse) (total - 1 - target) else target
                                pagerState.scrollToPage(page)
                            }
                        }
                    },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "跳转",
                        color = MaterialTheme.colorScheme.onPrimary,
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
            }
        }
    }

    controller.infoLines.value?.let { info ->
        FloatingSheetDialog(
            title = "图片信息",
            onDismiss = { controller.infoLines.value = null },
        ) {
            Text(
                text = info,
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ZoomablePicture(
    pageKey: Int,
    imageUrl: String,
    referer: String?,
    defaultHeaders: Map<String, String>,
    placeholderUrl: String?,
    viewportSize: IntSize,
    contentScale: ContentScale,
    isResolutionFailed: Boolean,
    retryNonce: Int,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var scale by remember(pageKey) { mutableFloatStateOf(1f) }
    var offsetX by remember(pageKey) { mutableFloatStateOf(0f) }
    var offsetY by remember(pageKey) { mutableFloatStateOf(0f) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var intrinsicSize by remember(pageKey) { mutableStateOf(ComposeSize.Unspecified) }

    LaunchedEffect(retryNonce) {
        if (retryNonce > 0) {
            scale = 1f
            offsetX = 0f
            offsetY = 0f
        }
    }

    val context = LocalContext.current
    val request = remember(
        imageUrl,
        referer,
        defaultHeaders,
        placeholderUrl,
        viewportSize,
        contentScale,
        retryNonce,
    ) {
        if (imageUrl.isEmpty()) {
            null
        } else {
            buildPictureImageRequest(
                context = context,
                imageUrl = imageUrl,
                referer = referer,
                defaultHeaders = defaultHeaders,
                placeholderUrl = placeholderUrl,
                widthPx = viewportSize.width,
                heightPx = viewportSize.height,
                contentScale = contentScale,
                retryNonce = retryNonce,
            )
        }
    }

    val stateBoxModifier = if (contentScale == ContentScale.Fit) {
        Modifier.fillMaxSize()
    } else {
        Modifier
            .fillMaxWidth()
            .height(260.dp)
    }

    Box(
        modifier = modifier
            .clipToBounds()
            .onSizeChanged { containerSize = it }
            .pointerInput(pageKey) {
                // Pinch zoom always; single-finger pan only while zoomed.
                // At 1x a single-finger drag is left unconsumed so the
                // pager / vertical list can turn the page (the old
                // detectTransformGestures swallowed every drag).
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var zoom = 1f
                    var pan = Offset.Zero
                    var pastTouchSlop = false
                    val touchSlop = viewConfiguration.touchSlop
                    do {
                        val event = awaitPointerEvent()
                        val canceled = event.changes.none { it.pressed }
                        if (!canceled) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            if (!pastTouchSlop) {
                                zoom *= zoomChange
                                pan += panChange
                                val centroidSize =
                                    event.calculateCentroidSize(useCurrent = false)
                                if (abs(1f - zoom) * centroidSize > touchSlop ||
                                    pan.getDistance() > touchSlop
                                ) {
                                    pastTouchSlop = true
                                }
                            }
                            if (pastTouchSlop) {
                                val multiTouch = event.changes.count { it.pressed } > 1
                                if (multiTouch || scale > 1f) {
                                    val newScale = (scale * zoomChange).coerceIn(1f, 4f)
                                    if (newScale > 1f) {
                                        val cw = containerSize.width.toFloat()
                                        val ch = containerSize.height.toFloat()
                                        val iw = intrinsicSize.width
                                        val ih = intrinsicSize.height
                                        val renderedW: Float
                                        val renderedH: Float
                                        if (cw > 0f && ch > 0f &&
                                            iw.isFinite() && ih.isFinite() && iw > 0f && ih > 0f
                                        ) {
                                            if (contentScale == ContentScale.Fit) {
                                                val fit = minOf(cw / iw, ch / ih)
                                                renderedW = iw * fit
                                                renderedH = ih * fit
                                            } else {
                                                renderedW = cw
                                                renderedH = ih * (cw / iw)
                                            }
                                        } else {
                                            renderedW = cw
                                            renderedH = ch
                                        }
                                        val maxX = ((renderedW * newScale - cw) / 2f).coerceAtLeast(0f)
                                        val maxY = ((renderedH * newScale - ch) / 2f).coerceAtLeast(0f)
                                        offsetX = (offsetX + panChange.x).coerceIn(-maxX, maxX)
                                        offsetY = (offsetY + panChange.y).coerceIn(-maxY, maxY)
                                    } else {
                                        offsetX = 0f
                                        offsetY = 0f
                                    }
                                    scale = newScale
                                    event.changes.forEach {
                                        if (it.positionChanged()) it.consume()
                                    }
                                }
                            }
                        }
                    } while (!canceled && event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (isResolutionFailed) {
            PictureErrorRetryBox(
                modifier = stateBoxModifier,
                onRetry = onRetry,
            )
        } else if (request == null) {
            Box(
                modifier = stateBoxModifier,
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    color = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(30.dp),
                )
            }
        } else {
            SubcomposeAsyncImage(
                model = request,
                contentDescription = null,
                contentScale = contentScale,
                onSuccess = { state ->
                    intrinsicSize = state.painter.intrinsicSize
                },
                loading = { state ->
                    if (state.painter != null) {
                        SubcomposeAsyncImageContent()
                    } else {
                        Box(
                            modifier = stateBoxModifier,
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                color = Color.White.copy(alpha = 0.7f),
                                modifier = Modifier.size(30.dp),
                            )
                        }
                    }
                },
                error = {
                    PictureErrorRetryBox(
                        modifier = stateBoxModifier,
                        onRetry = onRetry,
                    )
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offsetX
                        translationY = offsetY
                    },
            )
        }
    }
}

private val PictureErrorIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "ErrorOutline",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(11f, 15f)
            horizontalLineToRelative(2f)
            verticalLineToRelative(2f)
            horizontalLineToRelative(-2f)
            close()
            moveTo(11f, 7f)
            horizontalLineToRelative(2f)
            verticalLineToRelative(6f)
            horizontalLineToRelative(-2f)
            close()
            moveTo(11.99f, 2f)
            curveTo(6.47f, 2f, 2f, 6.48f, 2f, 12f)
            reflectiveCurveToRelative(4.47f, 10f, 9.99f, 10f)
            curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f)
            reflectiveCurveTo(17.52f, 2f, 11.99f, 2f)
            close()
            moveTo(12f, 20f)
            curveToRelative(-4.42f, 0f, -8f, -3.58f, -8f, -8f)
            reflectiveCurveToRelative(3.58f, -8f, 8f, -8f)
            reflectiveCurveToRelative(8f, 3.58f, 8f, 8f)
            reflectiveCurveToRelative(-3.58f, 8f, -8f, 8f)
            close()
        }
    }.build()
}

@Composable
private fun PictureErrorRetryBox(
    modifier: Modifier,
    onRetry: () -> Unit,
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.White.copy(alpha = 0.08f),
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onRetry),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = PictureErrorIcon,
                    contentDescription = "加载失败",
                    tint = Color(0xFFFF8A80),
                    modifier = Modifier.size(36.dp),
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "加载失败，点击重试",
                    color = Color.White.copy(alpha = 0.9f),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.14f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = HViewerIcons.Refresh,
                            contentDescription = "重试",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "重试",
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewerBarAction(
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = Color.White.copy(alpha = 0.14f),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}
