package ml.puredark.hviewer.ui.compose

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import ml.puredark.hviewer.beans.MarketSiteCategory
import ml.puredark.hviewer.beans.MarketSource
import ml.puredark.hviewer.ui.compose.components.HViewerIcons
import ml.puredark.hviewer.ui.compose.components.ConfirmSheetDialog
import ml.puredark.hviewer.ui.compose.components.FloatingSheetDialog
import ml.puredark.hviewer.ui.compose.components.HViewerTopBar
import ml.puredark.hviewer.ui.compose.components.SheetFooterButtons
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme

/**
 * Pure Jetpack Compose host for MarketActivity (replaces activity_market.xml,
 * view_market_site_list.xml, item_market_site.xml, item_source_spinner.xml).
 */
object MarketComposeHost {

    class ConfirmRequest(
        val title: String,
        val message: String,
        val confirmText: String,
        val cancelText: String,
        val onConfirm: Runnable,
        val onCancel: Runnable?,
    )

    class MarketState {
        val confirmRequest = mutableStateOf<ConfirmRequest?>(null)
        val sources = mutableStateOf<List<MarketSource>>(emptyList())
        val selectedSourceIndex = mutableIntStateOf(0)
        val categories = mutableStateOf<List<MarketSiteCategory>>(emptyList())
        val loading = mutableStateOf(false)
        val versionNonce = mutableIntStateOf(0)
        val updatableCount = mutableIntStateOf(0)
        val batchProgressText = mutableStateOf<String?>(null)

        fun updateSources(list: List<MarketSource>, selected: Int) {
            sources.value = list
            selectedSourceIndex.intValue = selected.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        }

        fun updateCategories(list: List<MarketSiteCategory>) {
            categories.value = list
        }

        fun setLoading(isLoading: Boolean) {
            loading.value = isLoading
        }

        fun setUpdatableCount(count: Int) {
            updatableCount.intValue = count.coerceAtLeast(0)
        }

        fun setBatchProgress(text: String?) {
            batchProgressText.value = text
        }

        fun notifySitesChanged() {
            versionNonce.intValue++
        }
    }

    @JvmStatic
    fun attach(
        activity: Activity,
        state: MarketState,
        onBack: Runnable,
        onUpdateAll: Runnable,
        onSourceSelected: IntCallback,
        onAddSource: AddSourceCallback,
        onDeleteSource: SourceCallback,
        onSiteAction: SiteActionCallback,
        getSiteStatus: SiteStatusSupplier,
    ) {
        ComposeHost.setComposeContent(activity) {
            val sources = state.sources.value
            val selectedSourceIdx = state.selectedSourceIndex.intValue
            val categories = state.categories.value
            val loading = state.loading.value

            var sourceMenuExpanded by remember { mutableStateOf(false) }
            var showAddSource by remember { mutableStateOf(false) }
            var deleteSourceTarget by remember { mutableStateOf<MarketSource?>(null) }

            val currentSourceName = sources.getOrNull(selectedSourceIdx)?.name ?: "站点市场"
            val scope = rememberCoroutineScope()

            Scaffold(
                containerColor = MaterialTheme.colorScheme.surface,
                topBar = {
                    HViewerTopBar(
                        title = currentSourceName,
                        onBack = { onBack.run() },
                        actions = {
                            Box {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { sourceMenuExpanded = true },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "切换源",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Icon(
                                            imageVector = HViewerIcons.ArrowDropDown,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                DropdownMenu(
                                    expanded = sourceMenuExpanded,
                                    onDismissRequest = { sourceMenuExpanded = false },
                                    shape = RoundedCornerShape(20.dp),
                                    containerColor = HViewerTheme.extendedColors.oiSurface,
                                    modifier = Modifier.width(232.dp),
                                ) {
                                    sources.forEachIndexed { idx, src ->
                                        val selected = idx == selectedSourceIdx && src.msid >= 0
                                        DropdownMenuItem(
                                            text = {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    if (src.msid < 0) {
                                                        Icon(
                                                            imageVector = HViewerIcons.Add,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                        Spacer(Modifier.width(8.dp))
                                                    }
                                                    Text(
                                                        src.name ?: "未命名",
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = if (selected) {
                                                            HViewerTheme.extendedColors.oiSelectedText
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurface
                                                        },
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                    if (selected) {
                                                        Icon(
                                                            imageVector = HViewerIcons.Check,
                                                            contentDescription = null,
                                                            tint = HViewerTheme.extendedColors.oiSelectedText,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                    }
                                                    if (src.msid > 0) {
                                                        Spacer(Modifier.width(8.dp))
                                                        Icon(
                                                            imageVector = HViewerIcons.DeleteOutline,
                                                            contentDescription = "删除",
                                                            tint = HViewerTheme.extendedColors.oiDangerText,
                                                            modifier = Modifier
                                                                .size(18.dp)
                                                                .clickable {
                                                                    sourceMenuExpanded = false
                                                                    deleteSourceTarget = src
                                                                },
                                                        )
                                                    }
                                                }
                                            },
                                            onClick = {
                                                sourceMenuExpanded = false
                                                if (src.msid < 0) {
                                                    showAddSource = true
                                                } else {
                                                    state.selectedSourceIndex.intValue = idx
                                                    onSourceSelected.onValue(idx)
                                                }
                                            },
                                            modifier = Modifier
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(
                                                    if (selected) {
                                                        MaterialTheme.colorScheme.primaryContainer
                                                    } else {
                                                        androidx.compose.ui.graphics.Color.Transparent
                                                    },
                                                ),
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            val updatableCount = state.updatableCount.intValue
                            if (updatableCount > 0) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { onUpdateAll.run() },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = HViewerIcons.Refresh,
                                            contentDescription = "全部更新",
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = "更新($updatableCount)",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                        )
                                    }
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer)
                                        .clickable { onUpdateAll.run() },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = HViewerIcons.Refresh,
                                        contentDescription = "全部更新",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        },
                    )
                },
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .navigationBarsPadding(),
                ) {
                    val progressText = state.batchProgressText.value
                    if (!progressText.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                Text(
                                    text = progressText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (loading) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    } else if (categories.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "暂无站点规则",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        val pagerState = rememberPagerState(initialPage = 0) { categories.size }
                        ScrollableTabRow(
                            selectedTabIndex = pagerState.currentPage.coerceIn(0, categories.lastIndex),
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.primary,
                            edgePadding = 16.dp,
                        ) {
                            categories.forEachIndexed { idx, cat ->
                                Tab(
                                    selected = pagerState.currentPage == idx,
                                    onClick = { scope.launch { pagerState.animateScrollToPage(idx) } },
                                    text = { Text(cat.title ?: "分类") },
                                )
                            }
                        }
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize(),
                        ) { page ->
                            val category = categories[page]
                            val sites = category.sites ?: emptyList()
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                itemsIndexed(
                                    items = sites,
                                    key = { idx, site -> "${category.title}_${idx}_${site.title}_${site.versionCode}" },
                                    contentType = { _, _ -> "market_site" },
                                ) { _, site ->
                                    @Suppress("UNUSED_VARIABLE")
                                    val nonceTick = state.versionNonce.intValue
                                    val status = getSiteStatus.getStatus(site)
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = HViewerTheme.extendedColors.oiSurface,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(MaterialTheme.colorScheme.surfaceContainer),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                if (!site.icon.isNullOrEmpty()) {
                                                    AsyncImage(
                                                        model = site.icon,
                                                        contentDescription = site.title,
                                                        modifier = Modifier.size(32.dp),
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = site.title ?: "未命名",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                if (!site.description.isNullOrEmpty()) {
                                                    Spacer(Modifier.height(2.dp))
                                                    Text(
                                                        text = site.description,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.width(10.dp))
                                            Button(
                                                onClick = { onSiteAction.onAction(site, category.title) },
                                                enabled = status != "已有",
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = if (status == "更新") {
                                                        MaterialTheme.colorScheme.tertiary
                                                    } else {
                                                        MaterialTheme.colorScheme.primary
                                                    },
                                                ),
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                            ) {
                                                Text(status, style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (showAddSource) {
                var name by remember { mutableStateOf("") }
                var url by remember { mutableStateOf("") }
                FloatingSheetDialog(
                    title = "添加站点市场来源",
                    onDismiss = { showAddSource = false },
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("来源名称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("JSON 地址") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    SheetFooterButtons(
                        confirmText = "添加",
                        onCancel = { showAddSource = false },
                        onConfirm = {
                            if (name.isNotBlank() && url.isNotBlank()) {
                                showAddSource = false
                                onAddSource.onAdd(name.trim(), url.trim())
                            }
                        },
                    )
                }
            }

            state.confirmRequest.value?.let { req ->
                ConfirmSheetDialog(
                    title = req.title,
                    message = req.message,
                    confirmText = req.confirmText,
                    cancelText = req.cancelText,
                    onConfirm = { req.onConfirm.run() },
                    onCancel = req.onCancel?.let { { it.run() } },
                    onDismiss = { state.confirmRequest.value = null },
                )
            }

            deleteSourceTarget?.let { target ->
                ConfirmSheetDialog(
                    title = "删除站点来源？",
                    message = "删除「${target.name}」后将无法恢复。",
                    confirmText = "删除",
                    destructive = true,
                    onConfirm = { onDeleteSource.onSource(target) },
                    onDismiss = { deleteSourceTarget = null },
                )
            }
        }
    }

    fun interface IntCallback {
        fun onValue(index: Int)
    }

    fun interface AddSourceCallback {
        fun onAdd(name: String, url: String)
    }

    fun interface SourceCallback {
        fun onSource(source: MarketSource)
    }

    fun interface SiteActionCallback {
        fun onAction(site: MarketSiteCategory.MarketSite, categoryTitle: String?)
    }

    fun interface SiteStatusSupplier {
        fun getStatus(site: MarketSiteCategory.MarketSite): String
    }
}
