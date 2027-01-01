package ml.puredark.hviewer.ui.compose

import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.ripple
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.util.Pair
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import ml.puredark.hviewer.beans.Category
import ml.puredark.hviewer.beans.Collection
import ml.puredark.hviewer.beans.Site
import ml.puredark.hviewer.beans.SiteGroup
import ml.puredark.hviewer.ui.activities.BaseActivity
import ml.puredark.hviewer.ui.compose.components.HViewerIcons
import ml.puredark.hviewer.ui.compose.components.SheetFooterButtons
import ml.puredark.hviewer.ui.compose.components.sheetEnter
import ml.puredark.hviewer.ui.compose.components.popEnter
import ml.puredark.hviewer.ui.compose.components.pressScale
import ml.puredark.hviewer.ui.compose.components.rememberBoundedImageRequest
import ml.puredark.hviewer.ui.compose.components.rememberGridImageRequest
import ml.puredark.hviewer.ui.compose.components.EnterAnim
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme
import ml.puredark.hviewer.utils.SharedPreferencesUtil

/**
 * Pure native Jetpack Compose shell + feed + drawer + category sheet for MainActivity.
 */
object MainComposeHost {

    data class ExpandGroupEvent(val gid: Int, val seq: Long)

    interface Callbacks {
        fun onSelectSite(site: Site)
        fun onSiteLogin(site: Site)
        fun onSiteEdit(site: Site)
        fun onSiteDelete(site: Site)
        fun onSiteMoveToGroup(site: Site, targetGroup: SiteGroup)
        fun onSiteCreateGroupAndMove(site: Site, groupTitle: String)
        fun onSiteMoveOrder(site: Site, delta: Int)
        fun onSiteGroupRename(group: SiteGroup, newTitle: String)
        fun onSiteGroupMoveOrder(group: SiteGroup, delta: Int)
        fun onSiteGroupDelete(group: SiteGroup)
        fun onSelectCategory(category: Category)
        fun onCollectionClick(collection: Collection, fromCoverExpand: Boolean)
        fun onRequestCover(collection: Collection)
        fun onRefresh()
        fun onLoadMore()
        fun onJumpToPage(page: Int)
        fun onSearch(keyword: String)
        fun onOpenSiteSearch()
        fun onOpenMultiSearch()
        fun onToggleGrid()
        fun onOpenFavourite()
        fun onOpenHistory()
        fun onOpenDownload()
        fun onOpenSetting()
        fun onOpenAddSite()
        fun onOpenMarket()
        fun onExit()
    }

    class Controller(private val activity: BaseActivity) {
        val currentTitle = mutableStateOf("H-Viewer")
        val currentSiteId = mutableStateOf(-1)
        val currentPage = mutableStateOf(1)
        val isGrid = mutableStateOf(false)
        val gridColumns = mutableStateOf(1)
        val initialLoading = mutableStateOf(false)
        val loading = mutableStateOf(false)
        // Next-page state, driven by MainActivity: loadingMore shows
        // skeleton placeholders at the grid tail, loadMoreFailed shows
        // a tap-to-retry row, hasMore gates prefetching.
        val loadingMore = mutableStateOf(false)
        val loadMoreFailed = mutableStateOf(false)
        val hasMore = mutableStateOf(false)
        val hasCategories = mutableStateOf(false)
        // "title\nurl" of the category currently being browsed, so the
        // category drawer can highlight it (including a restored one).
        val selectedCategoryKey = mutableStateOf<String?>(null)
        val siteGroups = mutableStateListOf<Pair<SiteGroup, List<Site>>>()
        val categories = mutableStateListOf<Category>()
        val collections = mutableStateListOf<Collection>()
        val coverOverrides = mutableStateMapOf<Int, String>()
        val headlessWebView = mutableStateOf<WebView?>(null)
        val expandGroupEvent = mutableStateOf<ExpandGroupEvent?>(null)
        val coverExpandResetSeq = mutableStateOf(0L)
        private var expandGroupSeq = 0L

        fun clearCoverExpand() {
            coverExpandResetSeq.value++
        }

        fun requestExpandGroup(gid: Int) {
            if (gid <= 0) return
            expandGroupSeq++
            expandGroupEvent.value = ExpandGroupEvent(gid, expandGroupSeq)
        }

        fun setSites(groups: List<Pair<SiteGroup, List<Site>>>) {
            siteGroups.clear()
            siteGroups.addAll(groups)
        }

        fun setCategories(list: List<Category>?) {
            categories.clear()
            if (list != null) categories.addAll(list)
            hasCategories.value = categories.isNotEmpty()
        }

        fun setCollections(list: List<Collection>) {
            if (list.isEmpty()) {
                collections.clear()
                coverOverrides.clear()
                return
            }
            val curSize = collections.size
            if (curSize > 0 && list.size >= curSize) {
                var prefixMatches = true
                for (i in 0 until curSize) {
                    if (collections[i] !== list[i]) {
                        prefixMatches = false
                        break
                    }
                }
                if (prefixMatches) {
                    if (list.size > curSize) {
                        collections.addAll(list.subList(curSize, list.size))
                    }
                    return
                }
            }
            collections.clear()
            collections.addAll(list)
            coverOverrides.clear()
        }

        fun updateCollectionCover(collection: Collection) {
            val cover = collection.cover
            if (!cover.isNullOrEmpty()) {
                coverOverrides[System.identityHashCode(collection)] = cover
            }
        }

        fun attach(callbacks: Callbacks) {
            activity.setContent {
                HViewerTheme {
                    MainScreen(controller = this, callbacks = callbacks)
                }
            }
        }
    }
}

private const val KEY_DRAWER_COLLAPSED_GROUPS = "drawer_collapsed_groups"

// Rows from the end at which the next page is prefetched.
private const val PREFETCH_ROWS = 6

/**
 * Left site drawer state, driven directly by finger drags.
 *
 * The site drawer used to be the outer of two nested
 * ModalNavigationDrawers; the inner (RTL) category drawer's
 * full-screen horizontal drag detector swallowed most rightward
 * drags, so the left drawer only followed the finger in a small
 * effective area, while the right drawer (inner, detector on top)
 * follows across the whole screen. A 56dp edge strip added later
 * fixed the area but lost follow-finger and, being a hit-testable
 * sibling above the content, swallowed taps on the top-left menu
 * button. So the left drawer is rendered by hand here: [offset]
 * is how much of the sheet is revealed, the drag handler below
 * claims horizontal drags in the Initial pass (before the category
 * drawer sees them) and drives the offset 1:1 with the finger,
 * exactly like the right side. Taps and vertical scrolls are never
 * consumed, so buttons and the grid keep working.
 */
private class SiteDrawerState {
    val offset = Animatable(0f)
    var widthPx = 1f
    val isOpen: Boolean get() = offset.value > widthPx / 2f
    val progress: Float get() = (offset.value / widthPx).coerceIn(0f, 1f)

    suspend fun open() {
        offset.animateTo(widthPx, tween(300, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)))
    }

    suspend fun close() {
        offset.animateTo(0f, tween(260, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)))
    }

    suspend fun settle(velocityPxPerSec: Float) {
        val flingPx = widthPx // ~300dp/s at drawer width scale
        if (velocityPxPerSec > flingPx || (velocityPxPerSec > -flingPx && isOpen)) open()
        else close()
    }
}

/**
 * Follow-finger horizontal drag for the left site drawer, observed
 * in the Initial pass on an ancestor so it wins over the nested
 * category drawer's detector for rightward drags, while leftward
 * drags (category drawer) and vertical scrolls pass through
 * untouched. Only claims the gesture once horizontal intent is
 * clear (past touch slop, dominant axis); from then on the sheet
 * tracks the finger 1:1 and release settles by position/velocity.
 */
private fun Modifier.siteDrawerDrag(
    state: SiteDrawerState,
    enabled: () -> Boolean,
    scope: kotlinx.coroutines.CoroutineScope,
): Modifier = pointerInput(state) {
    val slop = viewConfiguration.touchSlop
    awaitPointerEventScope {
        while (true) {
            val down = awaitPointerEvent(PointerEventPass.Initial)
                .changes.firstOrNull { it.changedToDown() } ?: continue
            if (!enabled()) continue
            val start = down.position
            val startOffset = state.offset.value
            var claimed = false
            var claimDx = 0f
            var lastX = start.x
            var lastTime = down.uptimeMillis
            var velocity = 0f
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null) {
                    if (claimed) {
                        scope.launch { state.settle(0f) }
                    }
                    break
                }
                if (!change.pressed) {
                    if (claimed) {
                        change.consume()
                        val v = if (change.uptimeMillis - lastTime > 100L) 0f else velocity
                        scope.launch { state.settle(v) }
                    }
                    break
                }
                val dx = change.position.x - start.x
                val dy = change.position.y - start.y
                if (!claimed) {
                    // Opening drags go right; closing drags go left but
                    // only while the sheet is (partly) out. Leftward
                    // drags with the sheet closed belong to the
                    // category drawer.
                    val wantsOpen = dx > slop && dx > abs(dy)
                    val wantsClose = startOffset > 0f && dx < -slop && -dx > abs(dy)
                    if (wantsOpen || wantsClose) {
                        claimed = true
                        claimDx = dx
                        lastX = change.position.x
                        lastTime = change.uptimeMillis
                        velocity = 0f
                        change.consume()
                    } else if (abs(dy) > slop && abs(dy) >= abs(dx)) {
                        break // vertical intent: grid scroll / pull-refresh
                    } else if (dx < -slop && startOffset == 0f) {
                        break // leftward: category drawer's gesture
                    }
                } else {
                    change.consume()
                    val dt = (change.uptimeMillis - lastTime).coerceAtLeast(1L)
                    velocity = velocity * 0.6f +
                        (change.position.x - lastX) * 1000f / dt * 0.4f
                    lastX = change.position.x
                    lastTime = change.uptimeMillis
                    val target = (startOffset + dx - claimDx)
                        .coerceIn(0f, state.widthPx)
                    scope.launch(start = CoroutineStart.UNDISPATCHED) { state.offset.snapTo(target) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun MainScreen(
    controller: MainComposeHost.Controller,
    callbacks: MainComposeHost.Callbacks,
) {
    val drawerState = remember { SiteDrawerState() }
    val categoryDrawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val mainDensity = LocalDensity.current
    drawerState.widthPx = with(mainDensity) { 300.dp.toPx() }
    // Cards animate only the first time they load for this site; scrolling
    // back to already-loaded cards must not replay the entrance.
    val seenCardKeys = remember(controller.currentSiteId.value) { mutableSetOf<String>() }
    // Shared-element style cover expand: remember each visible card's window
    // bounds & decoded painter scoped to the active site (and evicted on item
    // dispose) so scrolled-off bitmaps are never retained across pages/sites.
    val cardBounds = remember(controller.currentSiteId.value) { mutableMapOf<String, Rect>() }
    val cardPainters = remember(controller.currentSiteId.value) { mutableMapOf<String, Painter>() }
    var expandingItem by remember { mutableStateOf<Collection?>(null) }
    var expandingRect by remember { mutableStateOf<Rect?>(null) }
    var expandingPainter by remember { mutableStateOf<Painter?>(null) }
    var expandingCoverUrl by remember { mutableStateOf<String?>(null) }
    var expandingReferer by remember { mutableStateOf<String?>(null) }
    val coverProgress = remember { Animatable(0f) }
    // True once the expand has handed over to the detail activity;
    // the overlay stays at full hero geometry underneath it, so the
    // next ON_RESUME (detail closed, no window transition) can play
    // the reverse shrink back into the card.
    var coverDetailOpen by remember { mutableStateOf(false) }
    val clearExpandOverlay: () -> Unit = {
        coverDetailOpen = false
        expandingItem = null
        expandingRect = null
        expandingPainter = null
        expandingCoverUrl = null
        expandingReferer = null
    }
    LaunchedEffect(controller.coverExpandResetSeq.value) {
        if (controller.coverExpandResetSeq.value > 0L) {
            coverProgress.snapTo(0f)
            clearExpandOverlay()
        }
    }
    BackHandler(enabled = expandingItem != null) {
        scope.launch {
            coverProgress.snapTo(0f)
            clearExpandOverlay()
        }
    }
    val openCollection: (Collection, String?, String) -> Unit = { item, coverUrl, key ->
        if (expandingItem == null) {
            val rect = cardBounds[key]
            if (rect == null || coverUrl.isNullOrEmpty()) {
                callbacks.onCollectionClick(item, false)
            } else {
                expandingItem = item
                expandingRect = rect
                expandingPainter = cardPainters[key]
                expandingCoverUrl = coverUrl
                expandingReferer = item.referer
                scope.launch {
                    coverProgress.snapTo(0f)
                    // 420ms expo-out (cubic-bezier(0.16, 1, 0.3, 1)):
                    // fast departure, long gentle settle. The old
                    // stiff spring/linear scale felt rigid; this
                    // curve is what replaced it before the expand
                    // was mistakenly dropped with the page push.
                    coverProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = 420,
                            easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f),
                        ),
                    )
                    coverDetailOpen = true
                    callbacks.onCollectionClick(item, true)
                }
            }
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && coverDetailOpen) {
                coverDetailOpen = false
                scope.launch {
                    coverProgress.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(
                            durationMillis = 360,
                            easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f),
                        ),
                    )
                    clearExpandOverlay()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showJumpToPageSheet by remember { mutableStateOf(false) }
    // Long-press site actions, rendered as an in-window sheet (not a
    // Dialog): a separate dialog window steals window focus, which
    // trips PrivacyGuard's blur cover and blacks out the page behind.
    var siteActionsTarget by remember { mutableStateOf<Site?>(null) }
    var siteDeleteTarget by remember { mutableStateOf<Site?>(null) }
    // Long-press a drawer group header for rename / reorder / delete
    // inside the same in-window sheet.
    var groupActionsTarget by remember { mutableStateOf<SiteGroup?>(null) }
    var lastGroupLongClickAt by remember { mutableStateOf(0L) }
    // A long press must never also select the site (that reloads its home
    // page and kicks the user out of the current category/scroll).
    var lastSiteLongClickAt by remember { mutableStateOf(0L) }
    // Drawer group expand/collapse persists across exits: restore the
    // collapsed gids saved last time instead of starting fully expanded.
    val context = LocalContext.current
    val collapsedGroups = remember {
        val saved = SharedPreferencesUtil.getData(
            context, KEY_DRAWER_COLLAPSED_GROUPS, "",
        ) as String
        mutableStateMapOf<Int, Boolean>().apply {
            saved.split(",").forEach { part ->
                part.trim().toIntOrNull()?.let { put(it, true) }
            }
        }
    }
    val toggleGroupCollapsed: (Int) -> Unit = remember(context) {
        { gid ->
            if (collapsedGroups[gid] == true) collapsedGroups.remove(gid)
            else collapsedGroups[gid] = true
            SharedPreferencesUtil.saveData(
                context,
                KEY_DRAWER_COLLAPSED_GROUPS,
                collapsedGroups.keys.joinToString(","),
            )
        }
    }
    val ensureGroupExpanded: (Int) -> Unit = remember(context) {
        { gid ->
            if (collapsedGroups.remove(gid) != null) {
                SharedPreferencesUtil.saveData(
                    context,
                    KEY_DRAWER_COLLAPSED_GROUPS,
                    collapsedGroups.keys.joinToString(","),
                )
            }
        }
    }
    LaunchedEffect(controller.expandGroupEvent.value) {
        controller.expandGroupEvent.value?.let { ev ->
            ensureGroupExpanded(ev.gid)
        }
    }

    val isSiteDrawerVisible by remember { derivedStateOf { drawerState.offset.value > 0f } }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .siteDrawerDrag(
                state = drawerState,
                enabled = {
                    !categoryDrawerState.isOpen && expandingItem == null &&
                        !showJumpToPageSheet &&
                        siteActionsTarget == null && siteDeleteTarget == null &&
                        groupActionsTarget == null
                },
                scope = scope,
            ),
    ) {
        // Right-edge category drawer: Material3 drawers anchor to Start, so
        // flip layout direction for this drawer only and restore Ltr inside.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        ModalNavigationDrawer(
            drawerState = categoryDrawerState,
            gesturesEnabled = controller.hasCategories.value,
            drawerContent = {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                ModalDrawerSheet(
                    drawerContainerColor = MaterialTheme.colorScheme.surface,
                    // This sheet sits in the Ltr-restored scope, so the
                    // default shape rounds its right (end) corners --
                    // flush with the screen edge -- leaving the leading
                    // left edge square, unlike the site drawer. Mirror
                    // the same 16dp radius to the start corners.
                    modifier = Modifier
                        .width(280.dp)
                        .clip(RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp)),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .statusBarsPadding()
                            .navigationBarsPadding(),
                    ) {
                        Text(
                            text = "分类",
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            itemsIndexed(
                                controller.categories,
                                key = { idx, cat -> "cat_${idx}_${cat.title}" },
                                contentType = { _, _ -> "category" },
                            ) { _, cat ->
                                val selected = controller.selectedCategoryKey.value ==
                                    "${cat.title}\n${cat.url}"
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surface,
                                    modifier = Modifier
                                        .animateItem()
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = ripple(color = MaterialTheme.colorScheme.primary),
                                        ) {
                                            scope.launch { categoryDrawerState.close() }
                                            callbacks.onSelectCategory(cat)
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (selected) {
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.primary),
                                            )
                                            Spacer(Modifier.width(10.dp))
                                        }
                                        Text(
                                            text = cat.title ?: "分类",
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontWeight = if (selected) FontWeight.SemiBold
                                                else FontWeight.Normal,
                                            ),
                                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                            else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                }
            },
        ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            topBar = {
                Column(modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
                    Row(
                        modifier = Modifier
                            .statusBarsPadding()
                            .fillMaxWidth()
                            .height(60.dp)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircleTopBtn(HViewerIcons.Menu, "站点列表") {
                            scope.launch { drawerState.open() }
                        }
                        Spacer(Modifier.width(12.dp))
                        AnimatedContent(
                            targetState = controller.currentTitle.value,
                            transitionSpec = {
                                (slideInVertically(spring(dampingRatio = 0.7f, stiffness = 320f)) { it } + fadeIn(tween(240))) togetherWith
                                    (slideOutVertically(tween(180)) { -it } + fadeOut(tween(140)))
                            },
                            label = "titleSwitch",
                            modifier = Modifier.weight(1f),
                        ) { title ->
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (controller.hasCategories.value) {
                            CircleTopBtn(HViewerIcons.Tag, "分类") {
                                scope.launch { categoryDrawerState.open() }
                            }
                            Spacer(Modifier.width(6.dp))
                        }
                        CircleTopBtn(HViewerIcons.Refresh, "刷新") {
                            callbacks.onRefresh()
                        }
                        Spacer(Modifier.width(6.dp))
                        Box {
                            CircleTopBtn(HViewerIcons.MoreVert, "更多") {
                                showOverflowMenu = true
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false },
                                modifier = Modifier.width(212.dp),
                                shape = RoundedCornerShape(20.dp),
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                tonalElevation = 3.dp,
                                shadowElevation = 8.dp,
                            ) {
                                OverflowItem(
                                    HViewerIcons.GridView, "布局", index = 0,
                                    trailing = { ColumnIndicator(controller.gridColumns.value) },
                                ) {
                                    showOverflowMenu = false
                                    callbacks.onToggleGrid()
                                }
                                if (controller.currentSiteId.value >= 0) {
                                    OverflowItem(HViewerIcons.ChevronRight, "跳转到页数", index = 1) {
                                        showOverflowMenu = false
                                        showJumpToPageSheet = true
                                    }
                                }
                                OverflowItem(HViewerIcons.Search, "多源搜索", index = 2) {
                                    showOverflowMenu = false
                                    scope.launch { delay(140); callbacks.onOpenMultiSearch() }
                                }
                                OverflowItem(HViewerIcons.Favorite, "我的收藏", index = 3) {
                                    showOverflowMenu = false
                                    scope.launch { delay(140); callbacks.onOpenFavourite() }
                                }
                                OverflowItem(HViewerIcons.History, "浏览历史", index = 4) {
                                    showOverflowMenu = false
                                    scope.launch { delay(140); callbacks.onOpenHistory() }
                                }
                                OverflowItem(HViewerIcons.Download, "下载管理", index = 5) {
                                    showOverflowMenu = false
                                    scope.launch { delay(140); callbacks.onOpenDownload() }
                                }
                                OverflowItem(HViewerIcons.Settings, "设置", index = 6) {
                                    showOverflowMenu = false
                                    scope.launch { delay(140); callbacks.onOpenSetting() }
                                }
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                )
                                OverflowItem(
                                    HViewerIcons.Logout, "退出", index = 7,
                                    tint = MaterialTheme.colorScheme.error,
                                ) {
                                    showOverflowMenu = false
                                    callbacks.onExit()
                                }
                            }
                        }
                    }
                    AnimatedVisibility(
                        visible = controller.loading.value,
                        enter = fadeIn(tween(200)) + slideInVertically(spring(dampingRatio = 0.7f, stiffness = 320f)) { -it },
                        exit = fadeOut(tween(160)),
                    ) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp),
                        )
                    }
                }
            },
            floatingActionButton = {
                FloatingActionButton(
                    modifier = Modifier.popEnter(),
                    onClick = { callbacks.onOpenSiteSearch() },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Icon(
                        imageVector = HViewerIcons.Search,
                        contentDescription = "本站搜索",
                    )
                }
            },
        ) { innerPadding ->
            PullToRefreshBox(
                isRefreshing = controller.loading.value,
                onRefresh = remember(callbacks) { { callbacks.onRefresh() } },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                controller.headlessWebView.value?.let { wv ->
                    AndroidView(
                        factory = { wv },
                        modifier = Modifier
                            .size(1.dp)
                            .alpha(0f),
                    )
                }

                if (controller.collections.isEmpty() && !controller.loading.value && !controller.initialLoading.value) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = "暂无内容",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "点击左上角切换站点，或点击刷新重试",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        )
                    }
                } else {
                    // One grid for 1/2/3 columns (single column uses the
                    // wide list card) and no column count in the key, so
                    // switching layout keeps the same items/scroll state
                    // and animateItem springs each card to its new slot.
                    key(controller.currentSiteId.value) {
                    val gridState = rememberLazyGridState()
                    val columns = controller.gridColumns.value.coerceAtLeast(1)
                    // Read here (composition) so toggling them recomposes
                    // the grid content lambda below.
                    val loadingMore = controller.loadingMore.value
                    val loadMoreFailed = controller.loadMoreFailed.value
                    // Prefetch the next page ~6 rows before the end
                    // (roughly 1-2 screens depending on column count)
                    // instead of the old last-4-items trigger, which
                    // left a blank gap while the page loaded. Guards
                    // in MainActivity (isLoadingMore/onePage/end) plus
                    // the loadingMore/loadMoreFailed checks here keep
                    // flings from re-requesting the same page; after a
                    // failure only the tap-to-retry row re-triggers.
                    LaunchedEffect(gridState, columns) {
                        snapshotFlow {
                            val size = controller.collections.size
                            val lastVisible = gridState.layoutInfo.visibleItemsInfo
                                .lastOrNull { it.index < size }?.index ?: -1
                            Triple(
                                lastVisible,
                                size,
                                controller.loading.value || controller.loadingMore.value ||
                                    controller.loadMoreFailed.value || !controller.hasMore.value,
                            )
                        }.distinctUntilChanged().collect { (lastVisible, size, blocked) ->
                            if (!blocked && size > 0 &&
                                lastVisible >= size - 1 - columns * PREFETCH_ROWS
                            ) {
                                callbacks.onLoadMore()
                            }
                        }
                    }
                    val showSkeletons = loadingMore && controller.collections.isNotEmpty()
                    val skeletonAlpha = if (showSkeletons) {
                        val transition = rememberInfiniteTransition(label = "skeleton")
                        transition.animateFloat(
                            initialValue = 0.35f,
                            targetValue = 0.8f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(900),
                                repeatMode = RepeatMode.Reverse,
                            ),
                            label = "skeletonAlpha",
                        )
                    } else {
                        null
                    }
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(columns),
                        contentPadding = PaddingValues(
                            start = 10.dp,
                            end = 10.dp,
                            top = 8.dp,
                            bottom = 88.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        itemsIndexed(
                            controller.collections,
                            key = { idx, item -> "${idx}_${item.idCode}_${item.title}" },
                            contentType = { _, _ -> if (columns <= 1) "list_card" else "grid_card" },
                        ) { idx, item ->
                            val coverUrl = controller.coverOverrides[System.identityHashCode(item)] ?: item.cover
                            if (coverUrl.isNullOrEmpty()) {
                                LaunchedEffect(item.idCode, coverUrl) {
                                    callbacks.onRequestCover(item)
                                }
                            }
                            val cardKey = "${idx}_${item.idCode}_${item.title}"
                            DisposableEffect(cardKey) {
                                onDispose {
                                    cardBounds.remove(cardKey)
                                    cardPainters.remove(cardKey)
                                }
                            }
                            val onItemClick = remember(System.identityHashCode(item), coverUrl, cardKey) {
                                { openCollection(item, coverUrl, cardKey) }
                            }
                            EnterAnim(
                                index = idx,
                                replayKey = cardKey,
                                seenKeys = seenCardKeys,
                                modifier = Modifier.animateItem(
                                    fadeInSpec = tween(300),
                                    placementSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow,
                                    ),
                                    fadeOutSpec = tween(200),
                                ),
                            ) {
                                if (columns <= 1) {
                                    ListCollectionCard(
                                        collection = item,
                                        coverUrl = coverUrl,
                                        onClick = onItemClick,
                                        onImageBounds = { cardBounds[cardKey] = it },
                                        onCoverPainter = { cardPainters[cardKey] = it },
                                    )
                                } else {
                                    GridCollectionCard(
                                        collection = item,
                                        coverUrl = coverUrl,
                                        columns = columns,
                                        onClick = onItemClick,
                                        onImageBounds = { cardBounds[cardKey] = it },
                                        onCoverPainter = { cardPainters[cardKey] = it },
                                    )
                                }
                            }
                        }
                        // Skeleton placeholders while the next page is
                        // in flight: same size/corner as real cards so
                        // the tail does not jump when data lands and
                        // the real cards play their entrance. This is
                        // the only bottom loading indicator (the top
                        // progress bar is first-page/refresh only).
                        if (showSkeletons && skeletonAlpha != null) {
                            items(
                                count = columns * 2,
                                key = { "skeleton_$it" },
                                contentType = { "skeleton" },
                            ) {
                                SkeletonCard(columns = columns, alphaState = skeletonAlpha)
                            }
                        }
                        if (loadMoreFailed && controller.collections.isNotEmpty()) {
                            item(
                                key = "load_more_retry",
                                span = { GridItemSpan(maxLineSpan) },
                                contentType = "retry",
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            MaterialTheme.colorScheme.surfaceContainer
                                        )
                                        .clickable { callbacks.onLoadMore() }
                                        .padding(vertical = 14.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "加载失败，点击重试",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    // Left site drawer scrim + sheet, driven by the drag offset:
    // scrim fades with progress without recomposing MainScreen, sheet tracks the finger 1:1.
    BackHandler(enabled = isSiteDrawerVisible) {
        scope.launch { drawerState.close() }
    }
    if (isSiteDrawerVisible) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind { drawRect(Color.Black, alpha = 0.32f * drawerState.progress) }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { scope.launch { drawerState.close() } },
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .width(300.dp)
                .offset {
                    IntOffset(
                        (drawerState.offset.value - drawerState.widthPx).toInt(),
                        0,
                    )
                },
        ) {
            SiteDrawerContent(
                siteGroups = controller.siteGroups,
                currentSiteId = controller.currentSiteId.value,
                collapsedGroups = collapsedGroups,
                onToggleGroup = toggleGroupCollapsed,
                onGroupLongClick = remember {
                    { group ->
                        lastGroupLongClickAt = System.currentTimeMillis()
                        groupActionsTarget = group
                    }
                },
                canGroupClick = remember { { System.currentTimeMillis() - lastGroupLongClickAt > 800 } },
                onSelectSite = remember(scope, drawerState, callbacks) {
                    { site ->
                        if (System.currentTimeMillis() - lastSiteLongClickAt > 800) {
                            scope.launch { drawerState.close() }
                            callbacks.onSelectSite(site)
                        }
                    }
                },
                onSiteLongClick = remember {
                    { site ->
                        lastSiteLongClickAt = System.currentTimeMillis()
                        siteActionsTarget = site
                    }
                },
                onOpenAddSite = remember(scope, drawerState, callbacks) {
                    { scope.launch { drawerState.close(); callbacks.onOpenAddSite() } }
                },
                onOpenMarket = remember(scope, drawerState, callbacks) {
                    { scope.launch { drawerState.close(); callbacks.onOpenMarket() } }
                },
                onOpenSetting = remember(scope, drawerState, callbacks) {
                    { scope.launch { drawerState.close(); callbacks.onOpenSetting() } }
                },
            )
        }
    }
    // Site action sheets render above both drawers (outside the RTL
    // scope used for the right-edge category drawer, which mirrored
    // the sheet layout) and keep the sidebar open behind them.
    siteActionsTarget?.let { site ->
        var currentGroupGid = site.gid
        var canMoveUp = false
        var canMoveDown = false
        for (pair in controller.siteGroups) {
            val sites = pair.second ?: continue
            val idx = sites.indexOfFirst { it.sid == site.sid }
            if (idx >= 0) {
                currentGroupGid = pair.first.gid
                canMoveUp = idx > 0
                canMoveDown = idx < sites.size - 1
                break
            }
        }
        SiteActionsSheet(
            site = site,
            siteGroups = controller.siteGroups,
            currentGroupGid = currentGroupGid,
            canMoveUp = canMoveUp,
            canMoveDown = canMoveDown,
            onDismiss = { siteActionsTarget = null },
            onLogin = {
                siteActionsTarget = null
                scope.launch { drawerState.close(); callbacks.onSiteLogin(site) }
            },
            onEdit = {
                siteActionsTarget = null
                scope.launch { drawerState.close(); callbacks.onSiteEdit(site) }
            },
            onMoveToGroup = { targetGroup ->
                siteActionsTarget = null
                ensureGroupExpanded(targetGroup.gid)
                callbacks.onSiteMoveToGroup(site, targetGroup)
            },
            onCreateGroupAndMove = { title ->
                siteActionsTarget = null
                callbacks.onSiteCreateGroupAndMove(site, title)
            },
            onMoveUp = {
                siteActionsTarget = null
                callbacks.onSiteMoveOrder(site, -1)
            },
            onMoveDown = {
                siteActionsTarget = null
                callbacks.onSiteMoveOrder(site, 1)
            },
            onDelete = {
                siteActionsTarget = null
                siteDeleteTarget = site
            },
        )
    }
    siteDeleteTarget?.let { site ->
        SiteDeleteConfirmSheet(
            site = site,
            onDismiss = { siteDeleteTarget = null },
            onConfirm = {
                siteDeleteTarget = null
                scope.launch { drawerState.close() }
                callbacks.onSiteDelete(site)
            },
        )
    }
    groupActionsTarget?.let { group ->
        val groupIdx = controller.siteGroups.indexOfFirst { it.first.gid == group.gid }
        val resolvedGroup = if (groupIdx >= 0) controller.siteGroups[groupIdx].first else group
        val siteCount = if (groupIdx >= 0) controller.siteGroups[groupIdx].second?.size ?: 0 else 0
        val canMoveUp = groupIdx > 0
        val canMoveDown = groupIdx >= 0 && groupIdx < controller.siteGroups.size - 1
        GroupActionsSheet(
            group = resolvedGroup,
            siteCount = siteCount,
            canMoveUp = canMoveUp,
            canMoveDown = canMoveDown,
            onDismiss = { groupActionsTarget = null },
            onRename = { newTitle ->
                groupActionsTarget = null
                callbacks.onSiteGroupRename(resolvedGroup, newTitle)
            },
            onMoveUp = {
                groupActionsTarget = null
                callbacks.onSiteGroupMoveOrder(resolvedGroup, -1)
            },
            onMoveDown = {
                groupActionsTarget = null
                callbacks.onSiteGroupMoveOrder(resolvedGroup, 1)
            },
            onDelete = {
                groupActionsTarget = null
                callbacks.onSiteGroupDelete(resolvedGroup)
            },
        )
    }
    if (showJumpToPageSheet) {
        JumpToPageSheet(
            currentPage = controller.currentPage.value,
            onDismiss = { showJumpToPageSheet = false },
            onConfirm = { page ->
                showJumpToPageSheet = false
                callbacks.onJumpToPage(page)
            },
        )
    }
    expandingItem?.let { item ->
        expandingRect?.let { rect ->
            ExpandingCoverOverlay(
                coverUrl = expandingCoverUrl,
                referer = expandingReferer,
                startRect = rect,
                placeholderPainter = expandingPainter,
                progressState = coverProgress,
            )
        }
    }
    }

}

/**
 * Shared-element cover transition: the tapped card's cover grows from
 * its exact window bounds to the detail hero geometry (full width x
 * 210dp, corner radius melting to 0, backdrop fading in), then the
 * detail activity swaps in with no window transition. On return the
 * same overlay shrinks back into the card. Page-to-page navigation
 * elsewhere keeps the WeChat-style push; this only covers tapping a
 * cover open and coming back from it.
 */
@Composable
private fun ExpandingCoverOverlay(
    coverUrl: String?,
    referer: String?,
    startRect: Rect,
    placeholderPainter: Painter?,
    // Read inside the overlay so animation frames recompose only
    // this overlay, not the whole main screen.
    progressState: Animatable<Float, *>,
) {
    val p = progressState.value.coerceIn(0f, 1f)
    // Force Ltr: this overlay sits above the right-edge category
    // drawer's RTL scope, and in RTL TopStart anchors to the right
    // edge while offset() moves left for positive x, which mirrored
    // the start position (left/right columns swapped, middle column
    // looked correct). startRect is in window coordinates.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val fullW = with(density) { maxWidth.toPx() }
        val fullH = with(density) { 210.dp.toPx() }
        fun lerp(a: Float, b: Float) = a + (b - a) * p
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface.copy(alpha = p))
                // Eat touches while expanding/shrinking so a second
                // tap cannot open another detail underneath.
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {},
        )
        // Same request (size + memory-cache key) as the detail hero:
        // with a plain URL model Coil keys the memory cache by the
        // laid-out size, so the hero re-decoded at its own size on
        // arrival and showed its container colour for a frame -- the
        // photo flashing once it landed. Decoding once at hero size
        // here means the hero hits the identical cache entry.
        val context = LocalContext.current
        val heroRequest = remember(coverUrl, referer, fullW, fullH) {
            val builder = ImageRequest.Builder(context)
                .data(coverUrl)
                .size(fullW.toInt(), fullH.toInt())
                .memoryCacheKey("$coverUrl#hero")
                .placeholderMemoryCacheKey(coverUrl)
            if (!referer.isNullOrBlank()) {
                builder.httpHeaders(NetworkHeaders.Builder().set("Referer", referer).build())
            }
            builder.build()
        }
        Box(
            modifier = Modifier
                .offset { IntOffset(lerp(startRect.left, 0f).toInt(), lerp(startRect.top, 0f).toInt()) }
                .size(
                    width = with(density) { lerp(startRect.width, fullW).toDp() },
                    height = with(density) { lerp(startRect.height, fullH).toDp() },
                )
                .clip(RoundedCornerShape((16f * (1f - p)).dp)),
        ) {
            // The card's already-decoded cover underneath, so the
            // first open (hero-size decode not cached yet) never
            // shows an empty expanding box; the hero request draws
            // over it the moment it lands. Same Crop alignment in
            // card, overlay and hero, so content does not drift.
            if (placeholderPainter != null) {
                Image(
                    painter = placeholderPainter,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            AsyncImage(
                model = heroRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SiteDrawerContent(
    siteGroups: List<Pair<SiteGroup, List<Site>>>,
    currentSiteId: Int,
    collapsedGroups: Map<Int, Boolean>,
    onToggleGroup: (Int) -> Unit,
    onGroupLongClick: (SiteGroup) -> Unit,
    canGroupClick: () -> Boolean,
    onSelectSite: (Site) -> Unit,
    onSiteLongClick: (Site) -> Unit,
    onOpenAddSite: () -> Unit,
    onOpenMarket: () -> Unit,
    onOpenSetting: () -> Unit,
) {
    ModalDrawerSheet(
        drawerContainerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.width(300.dp).fillMaxHeight(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Text(
                text = "H-Viewer",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                siteGroups.forEach { pair ->
                    val group = pair.first
                    val sites = pair.second ?: emptyList()
                    val collapsed = collapsedGroups[group.gid] == true
                    item(key = "sg_${group.gid}", contentType = "site_group") {
                        Column {
                            val chevronState = animateFloatAsState(
                                targetValue = if (collapsed) -90f else 0f,
                                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                label = "groupChevron",
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .combinedClickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = ripple(color = MaterialTheme.colorScheme.primary),
                                        onClick = {
                                            if (canGroupClick()) onToggleGroup(group.gid)
                                        },
                                        onLongClick = {
                                            onGroupLongClick(group)
                                        },
                                    )
                                    .padding(horizontal = 20.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = group.title ?: "未分组",
                                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 14.5.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "${sites.size}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 13.5.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = HViewerIcons.ExpandMore,
                                    contentDescription = if (collapsed) "展开" else "收起",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .graphicsLayer { rotationZ = chevronState.value },
                                )
                            }
                            AnimatedVisibility(
                                visible = !collapsed,
                                enter = expandVertically(
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow,
                                    ),
                                ) + fadeIn(tween(180)),
                                exit = shrinkVertically(
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow,
                                    ),
                                ) + fadeOut(tween(150)),
                            ) {
                                Column {
                                    sites.forEach { site ->
                                        val selected = site.sid == currentSiteId
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = if (selected) MaterialTheme.colorScheme.primaryContainer
                                            else MaterialTheme.colorScheme.surface,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 2.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .combinedClickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = ripple(color = MaterialTheme.colorScheme.primary),
                                                    onClick = { onSelectSite(site) },
                                                    onLongClick = { onSiteLongClick(site) },
                                                ),
                                        ) {
                                            Text(
                                                text = site.title ?: "站点",
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontSize = 15.5.sp,
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                ),
                                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                                else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            DrawerFooterRow("添加站点", HViewerIcons.Add, onOpenAddSite)
            DrawerFooterRow("站点市场", HViewerIcons.Public, onOpenMarket)
            DrawerFooterRow("设置", HViewerIcons.Settings, onOpenSetting)
            Spacer(Modifier.height(6.dp))
        }
    }
}



/**
 * Modern in-window bottom sheet for long-press site actions, replacing
 * the old square white AlertDialog. Rendered inside the activity window
 * over a translucent scrim, so the page stays visible behind it and
 * window focus never leaves (no PrivacyGuard blur cover).
 */
@Composable
private fun SiteSheetScrim(
    onDismiss: () -> Unit,
    onBack: () -> Unit = onDismiss,
    content: @Composable () -> Unit,
) {
    BackHandler(onBack = onBack)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 16.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        // Swallow taps on the sheet itself so they don't dismiss.
        Box(
            modifier = Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
        ) { content() }
    }
    }
}

private enum class SiteSheetMode {
    Actions,
    MoveGroupPicker,
    CreateGroupAndMove,
}

private enum class GroupSheetMode {
    Actions,
    Rename,
    ConfirmDelete,
}

@Composable
private fun SheetHeaderRow(
    title: String,
    onDismiss: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    val ext = HViewerTheme.extendedColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(ext.oiFill)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = HViewerIcons.ArrowBack,
                    contentDescription = "返回",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(ext.oiFill)
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = HViewerIcons.Close,
                contentDescription = "关闭",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SiteActionsSheet(
    site: Site,
    siteGroups: List<Pair<SiteGroup, List<Site>>>,
    currentGroupGid: Int,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onDismiss: () -> Unit,
    onLogin: () -> Unit,
    onEdit: () -> Unit,
    onMoveToGroup: (SiteGroup) -> Unit,
    onCreateGroupAndMove: (String) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
) {
    val ext = HViewerTheme.extendedColors
    var mode by remember(site.sid) { mutableStateOf(SiteSheetMode.Actions) }
    var newGroupTitle by remember(site.sid) { mutableStateOf("") }
    var inputError by remember(site.sid) { mutableStateOf<String?>(null) }

    val handleBack: () -> Unit = {
        when (mode) {
            SiteSheetMode.Actions -> onDismiss()
            SiteSheetMode.MoveGroupPicker -> mode = SiteSheetMode.Actions
            SiteSheetMode.CreateGroupAndMove -> mode = SiteSheetMode.MoveGroupPicker
        }
    }

    val submitNewGroup: () -> Unit = {
        val trimmed = newGroupTitle.trim()
        if (trimmed.isEmpty()) {
            inputError = "请输入分组名称"
        } else {
            onCreateGroupAndMove(trimmed)
        }
    }

    SiteSheetScrim(onDismiss = onDismiss, onBack = handleBack) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = ext.oiSurface,
            tonalElevation = 2.dp,
            modifier = Modifier.sheetEnter().fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
            ) {
                when (mode) {
                    SiteSheetMode.Actions -> {
                        SheetHeaderRow(
                            title = site.title ?: "站点",
                            onDismiss = onDismiss,
                        )
                        Column(
                            modifier = Modifier.verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SiteActionRow(HViewerIcons.Fingerprint, "登录", onLogin)
                            SiteActionRow(HViewerIcons.Code, "编辑站点", onEdit)
                            SiteActionRow(
                                HViewerIcons.Folder, "移动到分组",
                                onClick = { mode = SiteSheetMode.MoveGroupPicker },
                            )
                            if (canMoveUp) {
                                SiteActionRow(HViewerIcons.ExpandLess, "上移", onMoveUp)
                            }
                            if (canMoveDown) {
                                SiteActionRow(HViewerIcons.ExpandMore, "下移", onMoveDown)
                            }
                            SiteActionRow(
                                HViewerIcons.DeleteOutline, "删除站点", onDelete,
                                danger = true,
                            )
                        }
                    }
                    SiteSheetMode.MoveGroupPicker -> {
                        SheetHeaderRow(
                            title = "移动到分组",
                            onDismiss = onDismiss,
                            onBack = { mode = SiteSheetMode.Actions },
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 300.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            siteGroups.forEach { pair ->
                                val g = pair.first
                                val count = pair.second?.size ?: 0
                                val isCurrent = g.gid == currentGroupGid
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else ext.oiFill,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable {
                                            if (isCurrent) onDismiss()
                                            else onMoveToGroup(g)
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 18.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = HViewerIcons.Folder,
                                            contentDescription = null,
                                            tint = if (isCurrent) ext.oiSelectedText else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Text(
                                            text = g.title ?: "未分组",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = if (isCurrent) ext.oiSelectedText else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(
                                            text = "$count",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (isCurrent) ext.oiSelectedText.copy(alpha = 0.8f)
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        if (isCurrent) {
                                            Spacer(Modifier.width(8.dp))
                                            Icon(
                                                imageVector = HViewerIcons.Check,
                                                contentDescription = "当前分组",
                                                tint = ext.oiSelectedText,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        SiteActionRow(
                            icon = HViewerIcons.Add,
                            label = "+ 新建分组并移入",
                            onClick = {
                                newGroupTitle = ""
                                inputError = null
                                mode = SiteSheetMode.CreateGroupAndMove
                            },
                        )
                    }
                    SiteSheetMode.CreateGroupAndMove -> {
                        SheetHeaderRow(
                            title = "新建分组并移入",
                            onDismiss = onDismiss,
                            onBack = { mode = SiteSheetMode.MoveGroupPicker },
                        )
                        Text(
                            text = "将「${site.title ?: "站点"}」移入新建分组",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 12.dp),
                        )
                        OutlinedTextField(
                            value = newGroupTitle,
                            onValueChange = {
                                newGroupTitle = it
                                if (inputError != null) inputError = null
                            },
                            placeholder = { Text("输入分组名称") },
                            singleLine = true,
                            isError = inputError != null,
                            supportingText = inputError?.let { err -> { Text(err) } },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submitNewGroup() }),
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = ext.oiFill,
                                unfocusedContainerColor = ext.oiFill,
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = Color.Transparent,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        SheetFooterButtons(
                            cancelText = "返回",
                            confirmText = "创建并移入",
                            onCancel = { mode = SiteSheetMode.MoveGroupPicker },
                            onConfirm = submitNewGroup,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SiteActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    danger: Boolean = false,
) {
    val ext = HViewerTheme.extendedColors
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (danger) ext.oiDangerBg else ext.oiFill,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (danger) ext.oiDangerText else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = if (danger) ext.oiDangerText else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun SiteDeleteConfirmSheet(
    site: Site,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    SiteSheetScrim(onDismiss = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = HViewerTheme.extendedColors.oiSurface,
            tonalElevation = 2.dp,
            modifier = Modifier.sheetEnter().fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
            ) {
                Text(
                    text = "删除站点",
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 16.dp),
                )
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = HViewerTheme.extendedColors.oiFill,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "确定要删除「${site.title ?: "站点"}」吗？",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.sp, lineHeight = 20.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                }
                SheetFooterButtons(
                    cancelText = "取消",
                    confirmText = "删除",
                    destructive = true,
                    onCancel = onDismiss,
                    onConfirm = onConfirm,
                )
            }
        }
    }
}

@Composable
private fun GroupActionsSheet(
    group: SiteGroup,
    siteCount: Int,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
) {
    val ext = HViewerTheme.extendedColors
    var mode by remember(group.gid) { mutableStateOf(GroupSheetMode.Actions) }
    var renameText by remember(group.gid) { mutableStateOf(group.title ?: "") }
    var renameError by remember(group.gid) { mutableStateOf<String?>(null) }

    val handleBack: () -> Unit = {
        if (mode == GroupSheetMode.Actions) onDismiss()
        else mode = GroupSheetMode.Actions
    }

    val submitRename: () -> Unit = {
        val trimmed = renameText.trim()
        if (trimmed.isEmpty()) {
            renameError = "请输入分组名称"
        } else if (trimmed == (group.title ?: "")) {
            onDismiss()
        } else {
            onRename(trimmed)
        }
    }

    SiteSheetScrim(onDismiss = onDismiss, onBack = handleBack) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = ext.oiSurface,
            tonalElevation = 2.dp,
            modifier = Modifier.sheetEnter().fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
            ) {
                when (mode) {
                    GroupSheetMode.Actions -> {
                        SheetHeaderRow(
                            title = group.title ?: "未分组",
                            onDismiss = onDismiss,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SiteActionRow(
                                HViewerIcons.Code, "重命名分组",
                                onClick = {
                                    renameText = group.title ?: ""
                                    renameError = null
                                    mode = GroupSheetMode.Rename
                                },
                            )
                            if (canMoveUp) {
                                SiteActionRow(HViewerIcons.ExpandLess, "上移分组", onMoveUp)
                            }
                            if (canMoveDown) {
                                SiteActionRow(HViewerIcons.ExpandMore, "下移分组", onMoveDown)
                            }
                            SiteActionRow(
                                HViewerIcons.DeleteOutline, "删除分组",
                                onClick = { mode = GroupSheetMode.ConfirmDelete },
                                danger = true,
                            )
                        }
                    }
                    GroupSheetMode.Rename -> {
                        SheetHeaderRow(
                            title = "重命名分组",
                            onDismiss = onDismiss,
                            onBack = { mode = GroupSheetMode.Actions },
                        )
                        OutlinedTextField(
                            value = renameText,
                            onValueChange = {
                                renameText = it
                                if (renameError != null) renameError = null
                            },
                            placeholder = { Text("输入分组名称") },
                            singleLine = true,
                            isError = renameError != null,
                            supportingText = renameError?.let { err -> { Text(err) } },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submitRename() }),
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = ext.oiFill,
                                unfocusedContainerColor = ext.oiFill,
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = Color.Transparent,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        SheetFooterButtons(
                            cancelText = "取消",
                            confirmText = "保存",
                            onCancel = { mode = GroupSheetMode.Actions },
                            onConfirm = submitRename,
                        )
                    }
                    GroupSheetMode.ConfirmDelete -> {
                        SheetHeaderRow(
                            title = "删除分组",
                            onDismiss = onDismiss,
                            onBack = { mode = GroupSheetMode.Actions },
                        )
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = ext.oiFill,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = if (siteCount > 0) {
                                    "确定要删除分组「${group.title ?: "未分组"}」吗？" +
                                        "里面的 $siteCount 个站点也会一起删除，删除后无法恢复。"
                                } else {
                                    "确定要删除空分组「${group.title ?: "未分组"}」吗？删除后无法恢复。"
                                },
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 14.sp, lineHeight = 20.sp,
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            )
                        }
                        SheetFooterButtons(
                            cancelText = "取消",
                            confirmText = "删除",
                            destructive = true,
                            onCancel = { mode = GroupSheetMode.Actions },
                            onConfirm = onDelete,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun JumpToPageSheet(
    currentPage: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    val ext = HViewerTheme.extendedColors
    var pageText by remember { mutableStateOf("") }
    var inputError by remember { mutableStateOf<String?>(null) }

    val submit: () -> Unit = {
        val parsed = pageText.trim().toIntOrNull()
        if (parsed == null || parsed < 1) {
            inputError = "请输入大于等于 1 的页码"
        } else {
            onConfirm(parsed)
        }
    }

    SiteSheetScrim(onDismiss = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = ext.oiSurface,
            tonalElevation = 2.dp,
            modifier = Modifier.sheetEnter().fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
            ) {
                SheetHeaderRow(
                    title = "跳转到页数",
                    onDismiss = onDismiss,
                )
                Text(
                    text = "当前第 $currentPage 页，输入目标页码后立即跳转",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
                OutlinedTextField(
                    value = pageText,
                    onValueChange = { raw ->
                        pageText = raw.filter { it.isDigit() }.take(7)
                        if (inputError != null) inputError = null
                    },
                    placeholder = { Text("例如 ${(currentPage + 1).coerceAtLeast(1)}（>= 1）") },
                    singleLine = true,
                    isError = inputError != null,
                    supportingText = inputError?.let { err -> { Text(err) } },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = ext.oiFill,
                        unfocusedContainerColor = ext.oiFill,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                SheetFooterButtons(
                    cancelText = "取消",
                    confirmText = "跳转",
                    onCancel = onDismiss,
                    onConfirm = submit,
                )
            }
        }
    }
}

@Composable
private fun CircleTopBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .pressScale(interaction, pressedScale = 0.86f)
            .size(40.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(interactionSource = interaction, indication = ripple(), onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun DrawerFooterRow(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .pressScale(interaction, pressedScale = 0.96f)
            .fillMaxWidth()
            .clickable(interactionSource = interaction, indication = ripple(), onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.5.sp),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun ListCollectionCard(
    collection: Collection,
    coverUrl: String? = collection.cover,
    onClick: () -> Unit,
    onImageBounds: (Rect) -> Unit = {},
    onCoverPainter: (Painter) -> Unit = {},
) {
    val shape = RoundedCornerShape(18.dp)
    val interaction = remember { MutableInteractionSource() }
    val coverModel = rememberBoundedImageRequest(
        url = coverUrl,
        width = 74.dp,
        height = 98.dp,
        referer = collection.referer,
    )
    Surface(
        shape = shape,
        color = HViewerTheme.extendedColors.oiSurface,
        modifier = Modifier
            .pressScale(interaction, pressedScale = 0.93f)
            .fillMaxWidth()
            .clip(shape)
            .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
            .clickable(interactionSource = interaction, indication = ripple(), onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(74.dp)
                    .height(98.dp)
                    .onGloballyPositioned { onImageBounds(it.boundsInWindow()) }
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer),
            ) {
                AsyncImage(
                    model = coverModel,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    onSuccess = { onCoverPainter(it.painter) },
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = collection.title ?: "未命名",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!collection.category.isNullOrEmpty()) {
                    Text(
                        text = collection.category,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!collection.uploader.isNullOrEmpty()) {
                    Text(
                        text = collection.uploader,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!collection.datetime.isNullOrEmpty()) {
                    Text(
                        text = collection.datetime,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun GridCollectionCard(
    collection: Collection,
    coverUrl: String? = collection.cover,
    columns: Int = 2,
    onClick: () -> Unit,
    onImageBounds: (Rect) -> Unit = {},
    onCoverPainter: (Painter) -> Unit = {},
) {
    val compact = columns >= 3
    val shape = RoundedCornerShape(16.dp)
    val interaction = remember { MutableInteractionSource() }
    val coverModel = rememberGridImageRequest(
        url = coverUrl,
        columns = columns,
        aspectRatio = 0.74f,
        horizontalPadding = 20.dp,
        columnSpacing = 8.dp,
        referer = collection.referer,
    )
    Surface(
        shape = shape,
        color = HViewerTheme.extendedColors.oiSurface,
        modifier = Modifier
            .pressScale(interaction, pressedScale = 0.93f)
            .fillMaxWidth()
            .clip(shape)
            .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
            .clickable(interactionSource = interaction, indication = ripple(), onClick = onClick),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.74f)
                    .onGloballyPositioned { onImageBounds(it.boundsInWindow()) }
                    .background(MaterialTheme.colorScheme.surfaceContainer),
            ) {
                AsyncImage(
                    model = coverModel,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    onSuccess = { onCoverPainter(it.painter) },
                )
            }
            Text(
                text = collection.title ?: "未命名",
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = if (compact) 1 else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = if (compact) 5.dp else 7.dp),
            )
        }
    }
}

/**
 * Placeholder card shown at the grid tail while the next page loads.
 * Mirrors GridCollectionCard/ListCollectionCard geometry (same corner
 * radius, cover aspect, title block) so replacing it with real cards
 * does not shift the grid. Breathing alpha in theme surface colors,
 * read inside drawBehind so dark mode follows and animation ticks do
 * not recompose the card.
 */
@Composable
private fun SkeletonCard(
    columns: Int,
    alphaState: androidx.compose.runtime.State<Float>,
) {
    val baseColor = MaterialTheme.colorScheme.surfaceContainer
    if (columns <= 1) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = HViewerTheme.extendedColors.oiSurface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .width(74.dp)
                        .height(98.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .drawBehind { drawRect(baseColor, alpha = alphaState.value) },
                )
                Spacer(Modifier.width(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.75f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .drawBehind { drawRect(baseColor, alpha = alphaState.value) },
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.45f)
                            .height(11.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .drawBehind { drawRect(baseColor, alpha = alphaState.value) },
                    )
                }
            }
        }
    } else {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = HViewerTheme.extendedColors.oiSurface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.74f)
                        .drawBehind { drawRect(baseColor, alpha = alphaState.value) },
                )
                Box(
                    modifier = Modifier
                        .padding(horizontal = 8.dp, vertical = 9.dp)
                        .fillMaxWidth(0.7f)
                        .height(12.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .drawBehind { drawRect(baseColor, alpha = alphaState.value) },
                )
            }
        }
    }
}

@Composable
private fun OverflowItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    index: Int = 0,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    // Staggered fade + rise as the menu pops from the overflow button.
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index * 25L)
        enter.animateTo(1f, tween(220))
    }
    DropdownMenuItem(
        text = {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (tint == MaterialTheme.colorScheme.error) tint
                        else MaterialTheme.colorScheme.onSurface,
            )
        },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
        },
        trailingIcon = trailing,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
        modifier = Modifier
            .height(44.dp)
            .graphicsLayer {
                alpha = enter.value
                translationY = (1f - enter.value) * 10f
            },
        onClick = onClick,
    )
}

@Composable
private fun ColumnIndicator(columns: Int) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 1..3) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(if (i == columns) 14.dp else 10.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        if (i == columns) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant
                    ),
            )
        }
        Spacer(Modifier.width(2.dp))
        Text(
            text = "$columns 列",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}
