package ml.puredark.hviewer.ui.compose

import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.ripple
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.util.Pair
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlinx.coroutines.delay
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
import ml.puredark.hviewer.ui.compose.components.staggerEnter
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme
import ml.puredark.hviewer.utils.SharedPreferencesUtil

/**
 * Pure native Jetpack Compose shell + feed + drawer + category sheet for MainActivity.
 */
object MainComposeHost {

    interface Callbacks {
        fun onSelectSite(site: Site)
        fun onSiteLogin(site: Site)
        fun onSiteEdit(site: Site)
        fun onSiteDelete(site: Site)
        fun onSiteGroupDelete(group: SiteGroup)
        fun onSelectCategory(category: Category)
        fun onCollectionClick(collection: Collection, fromCoverExpand: Boolean)
        fun onRequestCover(collection: Collection)
        fun onRefresh()
        fun onLoadMore()
        fun onSearch(keyword: String)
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
        val isGrid = mutableStateOf(false)
        val gridColumns = mutableStateOf(1)
        val loading = mutableStateOf(false)
        val hasCategories = mutableStateOf(false)
        // "title\nurl" of the category currently being browsed, so the
        // category drawer can highlight it (including a restored one).
        val selectedCategoryKey = mutableStateOf<String?>(null)
        val siteGroups = mutableStateListOf<Pair<SiteGroup, List<Site>>>()
        val categories = mutableStateListOf<Category>()
        val collections = mutableStateListOf<Collection>()
        val headlessWebView = mutableStateOf<WebView?>(null)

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
            collections.clear()
            collections.addAll(list)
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
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    if (claimed) {
                        change.consume()
                        val v = velocity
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
                    scope.launch { state.offset.snapTo(target) }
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
    // Shared-element style expand: remember each card's window bounds so a
    // tap can grow its cover from that exact spot to full screen.
    val cardBounds = remember { mutableMapOf<String, Rect>() }
    // Already-decoded cover painters from the cards, reused as the
    // expand overlay's placeholder: the overlay/hero request decodes
    // at hero size under its own cache key, so on first open it has
    // nothing to draw until that decode lands (the one-frame flash;
    // second open hits the memory cache and does not flash).
    val cardPainters = remember { mutableMapOf<String, Painter>() }
    var expandingItem by remember { mutableStateOf<Collection?>(null) }
    var expandingRect by remember { mutableStateOf<Rect?>(null) }
    var expandingPainter by remember { mutableStateOf<Painter?>(null) }
    val openCollection: (Collection, String) -> Unit = { item, key ->
        val rect = cardBounds[key]
        if (rect == null || item.cover.isNullOrEmpty() || expandingItem != null) {
            if (expandingItem == null) callbacks.onCollectionClick(item, false)
        } else {
            expandingItem = item
            expandingRect = rect
            expandingPainter = cardPainters[key]
            scope.launch {
                delay(440)
                callbacks.onCollectionClick(item, true)
                delay(600)
                expandingItem = null
                expandingRect = null
                expandingPainter = null
            }
        }
    }
    var showOverflowMenu by remember { mutableStateOf(false) }
    // Long-press site actions, rendered as an in-window sheet (not a
    // Dialog): a separate dialog window steals window focus, which
    // trips PrivacyGuard's blur cover and blacks out the page behind.
    var siteActionsTarget by remember { mutableStateOf<Site?>(null) }
    var siteDeleteTarget by remember { mutableStateOf<Site?>(null) }
    // Long-press a drawer group header to delete the group together
    // with its sites; carries the site count for the confirm message.
    var groupDeleteTarget by remember { mutableStateOf<Pair<SiteGroup, Int>?>(null) }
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
    val toggleGroupCollapsed: (Int) -> Unit = { gid ->
        if (collapsedGroups[gid] == true) collapsedGroups.remove(gid)
        else collapsedGroups[gid] = true
        SharedPreferencesUtil.saveData(
            context,
            KEY_DRAWER_COLLAPSED_GROUPS,
            collapsedGroups.keys.joinToString(","),
        )
    }

    // Left site drawer sheet, rendered by hand below (see
    // SiteDrawerState) so it can follow the finger across the whole
    // screen like the right category drawer does.
    val siteDrawerContent: @Composable () -> Unit = {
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

                    // Sites list
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 8.dp),
                    ) {
                        controller.siteGroups.forEachIndexed { groupIdx, pair ->
                            val group = pair.first
                            val sites = pair.second ?: emptyList()
                            val collapsed = collapsedGroups[group.gid] == true
                            // One item per group: collapse animates the group's
                            // height (expand/shrinkVertically), so groups below
                            // follow the shrinking bottom edge in layout instead
                            // of snapping up over still-fading site rows.
                            item(key = "sg_${groupIdx}_${group.gid}") {
                                Column {
                                    val chevron by animateFloatAsState(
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
                                                    if (System.currentTimeMillis() - lastGroupLongClickAt > 800) {
                                                        toggleGroupCollapsed(group.gid)
                                                    }
                                                },
                                                onLongClick = {
                                                    // Keep the drawer open behind the
                                                    // confirm sheet, same as site
                                                    // long-press; cancelling returns
                                                    // to the sidebar unchanged.
                                                    lastGroupLongClickAt =
                                                        System.currentTimeMillis()
                                                    groupDeleteTarget = Pair(group, sites.size)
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
                                            modifier = Modifier.size(18.dp).rotate(chevron),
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
                                                val selected = site.sid == controller.currentSiteId.value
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
                                                            onClick = {
                                                                if (System.currentTimeMillis() - lastSiteLongClickAt > 800) {
                                                                    scope.launch { drawerState.close() }
                                                                    callbacks.onSelectSite(site)
                                                                }
                                                            },
                                                            onLongClick = {
                                                                // Keep the drawer open: the sheet
                                                                // renders above it, dismissing
                                                                // returns to the sidebar instead
                                                                // of kicking back to the home page.
                                                                lastSiteLongClickAt =
                                                                    System.currentTimeMillis()
                                                                siteActionsTarget = site
                                                            },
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
                    // Quick actions in drawer footer
                    // Close the drawer first, then navigate: starting the
                    // activity while the drawer is still sliding makes
                    // the drawer animation, the page transition and the
                    // exiting window stack up as a visible flash.
                    DrawerFooterRow("添加站点", HViewerIcons.Add) {
                        scope.launch { drawerState.close(); callbacks.onOpenAddSite() }
                    }
                    DrawerFooterRow("站点市场", HViewerIcons.Public) {
                        scope.launch { drawerState.close(); callbacks.onOpenMarket() }
                    }
                    DrawerFooterRow("设置", HViewerIcons.Settings) {
                        scope.launch { drawerState.close(); callbacks.onOpenSetting() }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .siteDrawerDrag(
                state = drawerState,
                enabled = {
                    !categoryDrawerState.isOpen && expandingItem == null &&
                        siteActionsTarget == null && siteDeleteTarget == null &&
                        groupDeleteTarget == null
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
                            itemsIndexed(controller.categories, key = { idx, cat -> "cat_${idx}_${cat.title}" }) { catIdx, cat ->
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
                                OverflowItem(HViewerIcons.Search, "多源搜索", index = 1) {
                                    showOverflowMenu = false
                                    scope.launch { delay(140); callbacks.onOpenMultiSearch() }
                                }
                                OverflowItem(HViewerIcons.Favorite, "我的收藏", index = 2) {
                                    showOverflowMenu = false
                                    scope.launch { delay(140); callbacks.onOpenFavourite() }
                                }
                                OverflowItem(HViewerIcons.History, "浏览历史", index = 3) {
                                    showOverflowMenu = false
                                    scope.launch { delay(140); callbacks.onOpenHistory() }
                                }
                                OverflowItem(HViewerIcons.Download, "下载管理", index = 4) {
                                    showOverflowMenu = false
                                    scope.launch { delay(140); callbacks.onOpenDownload() }
                                }
                                OverflowItem(HViewerIcons.Settings, "设置", index = 5) {
                                    showOverflowMenu = false
                                    scope.launch { delay(140); callbacks.onOpenSetting() }
                                }
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                )
                                OverflowItem(
                                    HViewerIcons.Logout, "退出", index = 6,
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
                    onClick = { callbacks.onOpenMultiSearch() },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Icon(
                        imageVector = HViewerIcons.Search,
                        contentDescription = "聚合搜索",
                    )
                }
            },
        ) { innerPadding ->
            PullToRefreshBox(
                isRefreshing = controller.loading.value,
                onRefresh = { callbacks.onRefresh() },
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

                if (controller.collections.isEmpty() && !controller.loading.value) {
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
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(controller.gridColumns.value.coerceAtLeast(1)),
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
                        itemsIndexed(controller.collections, key = { idx, item -> "${idx}_${item.idCode}_${item.title}" }) { idx, item ->
                            if (idx >= controller.collections.lastIndex - 3) {
                                LaunchedEffect(controller.collections.size) {
                                    callbacks.onLoadMore()
                                }
                            }
                            if (item.cover.isNullOrEmpty()) {
                                LaunchedEffect(item.idCode, item.cover) {
                                    callbacks.onRequestCover(item)
                                }
                            }
                            val cardKey = "${idx}_${item.idCode}_${item.title}"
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
                                if (controller.gridColumns.value <= 1) {
                                    ListCollectionCard(
                                        collection = item,
                                        onClick = { openCollection(item, cardKey) },
                                        onImageBounds = { cardBounds[cardKey] = it },
                                        onCoverPainter = { cardPainters[cardKey] = it },
                                    )
                                } else {
                                    GridCollectionCard(
                                        collection = item,
                                        compact = controller.gridColumns.value >= 3,
                                        onClick = { openCollection(item, cardKey) },
                                        onImageBounds = { cardBounds[cardKey] = it },
                                        onCoverPainter = { cardPainters[cardKey] = it },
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
        expandingItem?.let { item ->
            expandingRect?.let { rect -> ExpandingCoverOverlay(item, rect, expandingPainter) }
        }
        }
        }
    // Left site drawer scrim + sheet, driven by the drag offset:
    // scrim fades with progress, sheet tracks the finger 1:1.
    BackHandler(enabled = drawerState.offset.value > 0f) {
        scope.launch { drawerState.close() }
    }
    if (drawerState.progress > 0f) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.32f * drawerState.progress))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { scope.launch { drawerState.close() } },
        )
    }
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
        siteDrawerContent()
    }
    // Site action sheets render above both drawers (outside the RTL
    // scope used for the right-edge category drawer, which mirrored
    // the sheet layout) and keep the sidebar open behind them.
    siteActionsTarget?.let { site ->
        SiteActionsSheet(
            site = site,
            onDismiss = { siteActionsTarget = null },
            onLogin = {
                siteActionsTarget = null
                scope.launch { drawerState.close(); callbacks.onSiteLogin(site) }
            },
            onEdit = {
                siteActionsTarget = null
                scope.launch { drawerState.close(); callbacks.onSiteEdit(site) }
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
    groupDeleteTarget?.let { target ->
        GroupDeleteConfirmSheet(
            group = target.first,
            siteCount = target.second,
            onDismiss = { groupDeleteTarget = null },
            onConfirm = {
                groupDeleteTarget = null
                callbacks.onSiteGroupDelete(target.first)
            },
        )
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
private fun SiteSheetScrim(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    BackHandler(onBack = onDismiss)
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

@Composable
private fun SiteActionsSheet(
    site: Site,
    onDismiss: () -> Unit,
    onLogin: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val ext = HViewerTheme.extendedColors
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = site.title ?: "站点",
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
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SiteActionRow(HViewerIcons.Fingerprint, "登录", onLogin)
                    SiteActionRow(HViewerIcons.Code, "编辑站点", onEdit)
                    SiteActionRow(
                        HViewerIcons.DeleteOutline, "删除站点", onDelete,
                        danger = true,
                    )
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
private fun GroupDeleteConfirmSheet(
    group: SiteGroup,
    siteCount: Int,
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
                    text = "删除分类",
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
                        text = if (siteCount > 0) {
                            "确定要删除分类「${group.title ?: "未分组"}」吗？" +
                                "里面的 $siteCount 个站点也会一起删除，删除后无法恢复。"
                        } else {
                            "确定要删除空分类「${group.title ?: "未分组"}」吗？删除后无法恢复。"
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
                    onCancel = onDismiss,
                    onConfirm = onConfirm,
                )
            }
        }
    }
}

/**
 * Open-UI style shared-element transition: the tapped card's cover grows
 * from its exact window bounds to full screen (corner radius melting to 0,
 * backdrop fading in) before the detail activity opens.
 */
@Composable
private fun ExpandingCoverOverlay(
    item: Collection,
    startRect: Rect,
    placeholderPainter: Painter?,
) {
    val progress = remember(item) { Animatable(0f) }
    LaunchedEffect(item) {
        // Shared-element expand, following open-ui's Agora Podcast
        // Card Details Expand (guides/shots/0461): the tapped card
        // morphs from its exact spot, single visual anchor, radius
        // morphing with the same progress. open-ui guides carry no
        // numeric timing (its AI.md warns against inferring exact
        // easing/timings), so duration/curve are 420ms expo-out
        // (cubic-bezier(0.16, 1, 0.3, 1)): fast departure, long
        // gentle settle, instead of the old stiff spring.
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = 420,
                easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f),
            ),
        )
    }
    val p = progress.value.coerceIn(0f, 1f)
    // This overlay is composed inside the right-edge category drawer's
    // RTL scope (only the Scaffold content restores Ltr). In RTL, the
    // Box's TopStart alignment anchors to the right edge and offset()
    // moves left for positive x, so the cover started mirrored:
    // left/right columns swapped, the middle column looked correct.
    // startRect is in window coordinates, so force Ltr here.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val fullW = with(density) { maxWidth.toPx() }
        val fullH = with(density) { 210.dp.toPx() }
        fun lerp(a: Float, b: Float) = a + (b - a) * p
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface.copy(alpha = p)),
        )
        // Same request (size + memory-cache key) as the detail hero:
        // with a plain URL model Coil keys the memory cache by the
        // laid-out size, so the hero re-decoded at its own size on
        // arrival and showed its container colour for a frame -- the
        // photo flashing once it landed. Decoding once at hero size
        // here means the hero hits the identical cache entry.
        val context = LocalContext.current
        val heroRequest = remember(item.cover, fullW, fullH) {
            ImageRequest.Builder(context)
                .data(item.cover)
                .size(fullW.toInt(), fullH.toInt())
                .memoryCacheKey("${item.cover}#hero")
                .placeholderMemoryCacheKey(item.cover)
                .build()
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

@Composable
private fun EnterAnim(
    index: Int,
    replayKey: Any = Unit,
    seenKeys: MutableSet<String>,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    // remember{} keeps the first-composition verdict stable while this item
    // stays composed; after lazy disposal + scroll-back, seenKeys already
    // contains the key, so the entrance does not replay.
    val shouldAnimate = remember(replayKey) { seenKeys.add(replayKey.toString()) }
    Box(
        modifier = modifier
            .staggerEnter(index, replayKey = replayKey, animate = shouldAnimate),
    ) { content() }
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
    onClick: () -> Unit,
    onImageBounds: (Rect) -> Unit = {},
    onCoverPainter: (Painter) -> Unit = {},
) {
    val shape = RoundedCornerShape(18.dp)
    val interaction = remember { MutableInteractionSource() }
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
                    model = collection.cover,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onSuccess = { onCoverPainter(it.painter) },
                    modifier = Modifier.fillMaxSize(),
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
    compact: Boolean = false,
    onClick: () -> Unit,
    onImageBounds: (Rect) -> Unit = {},
    onCoverPainter: (Painter) -> Unit = {},
) {
    val shape = RoundedCornerShape(16.dp)
    val interaction = remember { MutableInteractionSource() }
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
                    model = collection.cover,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onSuccess = { onCoverPainter(it.painter) },
                    modifier = Modifier.fillMaxSize(),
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
