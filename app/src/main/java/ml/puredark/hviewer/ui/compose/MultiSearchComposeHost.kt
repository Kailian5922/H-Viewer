package ml.puredark.hviewer.ui.compose

import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import ml.puredark.hviewer.beans.Collection
import ml.puredark.hviewer.beans.LocalCollection
import ml.puredark.hviewer.beans.Site
import ml.puredark.hviewer.beans.SiteGroup
import ml.puredark.hviewer.ui.activities.BaseActivity
import ml.puredark.hviewer.ui.compose.components.HViewerIcons
import ml.puredark.hviewer.ui.compose.components.rememberBoundedImageRequest
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme

/**
 * Pure native Jetpack Compose UI for MultiSearchActivity.
 */
object MultiSearchComposeHost {

    interface Callbacks {
        fun onBack()
        fun onSearch(keyword: String)
        fun onToggleSite(sid: Int)
        fun onToggleGroup(gid: Int)
        fun onSelectOnlyGroup(gid: Int)
        fun onSetAllSelected(selected: Boolean)
        fun onSelectSort(index: Int)
        fun onClearHistory()
        fun onResultClick(collection: Collection)
    }

    class Controller(private val activity: BaseActivity) {
        val keyword = mutableStateOf("")
        val showingResult = mutableStateOf(false)
        val searching = mutableStateOf(false)
        val statusText = mutableStateOf("")
        val emptyText = mutableStateOf("")
        val allSites = mutableStateListOf<Site>()
        val siteGroups = mutableStateListOf<SiteGroup>()
        val selectedSids = mutableStateListOf<Int>()
        val sortLabels = mutableStateListOf<String>()
        val selectedSort = mutableIntStateOf(0)
        val showSort = mutableStateOf(false)
        val histories = mutableStateListOf<String>()
        val results = mutableStateListOf<Collection>()

        fun setSites(sites: List<Site>, selected: Set<Int>, groups: List<SiteGroup>) {
            allSites.clear()
            allSites.addAll(sites)
            siteGroups.clear()
            siteGroups.addAll(groups)
            selectedSids.clear()
            selectedSids.addAll(selected)
        }

        fun setSelectedSids(selected: Set<Int>) {
            selectedSids.clear()
            selectedSids.addAll(selected)
        }

        fun setSortOptions(labels: List<String>, selectedIndex: Int, visible: Boolean) {
            sortLabels.clear()
            sortLabels.addAll(labels)
            selectedSort.intValue = selectedIndex
            showSort.value = visible
        }

        fun setHistories(list: List<String>) {
            histories.clear()
            histories.addAll(list)
        }

        fun setResults(list: List<Collection>) {
            results.clear()
            results.addAll(list)
        }

        fun attach(callbacks: Callbacks) {
            activity.setContent {
                HViewerTheme {
                    MultiSearchScreen(
                        keyword = keyword.value,
                        onKeywordChange = { keyword.value = it },
                        showingResult = showingResult.value,
                        searching = searching.value,
                        statusText = statusText.value,
                        emptyText = emptyText.value,
                        sites = allSites,
                        groups = siteGroups,
                        selectedSids = selectedSids,
                        sortLabels = sortLabels,
                        selectedSort = selectedSort.intValue,
                        showSort = showSort.value,
                        histories = histories,
                        results = results,
                        callbacks = callbacks,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MultiSearchScreen(
    keyword: String,
    onKeywordChange: (String) -> Unit,
    showingResult: Boolean,
    searching: Boolean,
    statusText: String,
    emptyText: String,
    sites: List<Site>,
    groups: List<SiteGroup>,
    selectedSids: List<Int>,
    sortLabels: List<String>,
    selectedSort: Int,
    showSort: Boolean,
    histories: List<String>,
    results: List<Collection>,
    callbacks: MultiSearchComposeHost.Callbacks,
) {
    val keyboard = LocalSoftwareKeyboardController.current

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            Row(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surface)
                    .statusBarsPadding()
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .clickable { callbacks.onBack() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = HViewerIcons.ArrowBack,
                        contentDescription = "返回",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = HViewerIcons.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (keyword.isEmpty()) {
                                Text(
                                    text = "多源搜索关键词",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            BasicTextField(
                                value = keyword,
                                onValueChange = onKeywordChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = {
                                    keyboard?.hide()
                                    callbacks.onSearch(keyword)
                                }),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (keyword.isNotEmpty()) {
                            Icon(
                                imageVector = HViewerIcons.Close,
                                contentDescription = "清空",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable { onKeywordChange("") },
                            )
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .height(40.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            keyboard?.hide()
                            callbacks.onSearch(keyword)
                        },
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "搜索",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        if (!showingResult) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 10.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "搜索目标",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "已选 ${selectedSids.size}/${sites.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        GroupActionChip(label = "全部全选") { callbacks.onSetAllSelected(true) }
                        GroupActionChip(label = "全部清空") { callbacks.onSetAllSelected(false) }
                    }
                    Spacer(Modifier.height(6.dp))
                    val selectedSet = selectedSids.toHashSet()
                    // Real categories: the site groups sites were installed
                    // into (market categories). Sites whose group is unknown
                    // fall into 未分类 at the end.
                    val sitesByGid = sites.groupBy { it.gid }
                    val orderedGroups = groups.filter { sitesByGid.containsKey(it.gid) }.toMutableList()
                    val knownGids = orderedGroups.map { it.gid }.toHashSet()
                    sitesByGid.keys.filter { it !in knownGids }.forEach { gid ->
                        orderedGroups.add(SiteGroup(gid, "未分类"))
                    }
                    // Groups start collapsed so ~100 sites don't flood the
                    // page; a single group starts expanded.
                    val expandedGids = remember(orderedGroups.map { it.gid }) {
                        mutableStateListOf<Int>().apply {
                            if (orderedGroups.size <= 1) addAll(orderedGroups.map { it.gid })
                        }
                    }
                    orderedGroups.forEachIndexed { groupIndex, group ->
                        val groupSites = sitesByGid[group.gid].orEmpty()
                        val groupSelected = groupSites.count { selectedSet.contains(it.sid) }
                        val expanded = expandedGids.contains(group.gid)
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        if (expanded) expandedGids.remove(group.gid)
                                        else expandedGids.add(group.gid)
                                    }
                                    .padding(vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(16.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(
                                            if (groupSelected > 0) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.outlineVariant
                                            },
                                        ),
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = group.title ?: "未分类",
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "$groupSelected/${groupSites.size}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (groupSelected > 0) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                GroupActionChip(label = "只选本组") {
                                    callbacks.onSelectOnlyGroup(group.gid)
                                }
                                GroupActionChip(
                                    label = if (groupSelected == groupSites.size) "取消全选" else "全选",
                                ) { callbacks.onToggleGroup(group.gid) }
                                Icon(
                                    imageVector = HViewerIcons.ExpandMore,
                                    contentDescription = if (expanded) "收起" else "展开",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    modifier = Modifier
                                        .size(18.dp)
                                        .graphicsLayer { rotationZ = if (expanded) 180f else 0f },
                                )
                            }
                            if (expanded) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(start = 13.dp, top = 2.dp, bottom = 12.dp),
                                ) {
                                    groupSites.forEach { site ->
                                        SelectableChip(
                                            label = site.title ?: "站点",
                                            selected = selectedSet.contains(site.sid),
                                            onClick = { callbacks.onToggleSite(site.sid) },
                                        )
                                    }
                                }
                            }
                            if (groupIndex < orderedGroups.lastIndex) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 13.dp)
                                        .height(1.dp)
                                        .background(
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                        ),
                                )
                            }
                        }
                    }
                }

                if (showSort && sortLabels.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "排序方式",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            sortLabels.forEachIndexed { idx, label ->
                                SelectableChip(
                                    label = label,
                                    selected = idx == selectedSort,
                                    onClick = { callbacks.onSelectSort(idx) },
                                )
                            }
                        }
                    }
                }

                if (histories.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "搜索历史",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "清空",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { callbacks.onClearHistory() }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            histories.forEach { word ->
                                SelectableChip(
                                    label = word,
                                    selected = false,
                                    onClick = {
                                        onKeywordChange(word)
                                        keyboard?.hide()
                                        callbacks.onSearch(word)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (searching) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp),
                    )
                }
                if (statusText.isNotEmpty()) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                if (!searching && results.isEmpty() && emptyText.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = emptyText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .navigationBarsPadding(),
                    ) {
                        items(
                            items = results,
                            key = { item ->
                                val sid = (item as? LocalCollection)?.site?.sid ?: 0
                                "r_${sid}_${item.cid}_${item.idCode ?: ""}"
                            },
                            contentType = { "search_result" },
                        ) { item ->
                            SearchResultCard(
                                collection = item,
                                onClick = { callbacks.onResultClick(item) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupActionChip(
    label: String,
    onClick: () -> Unit,
) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 6.dp),
    )
}

@Composable
private fun SelectableChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
    val fg = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selected) {
                Icon(
                    imageVector = HViewerIcons.Check,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SearchResultCard(
    collection: Collection,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Surface(
        shape = shape,
        color = HViewerTheme.extendedColors.oiSurface,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(72.dp)
                    .height(96.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer),
            ) {
                val coverModel = rememberBoundedImageRequest(
                    url = collection.cover,
                    width = 72.dp,
                    height = 96.dp,
                    referer = collection.referer,
                )
                AsyncImage(
                    model = coverModel,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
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
                val siteLabel = if (collection is LocalCollection && collection.site != null) {
                    collection.category ?: collection.site.title ?: ""
                } else {
                    collection.category ?: ""
                }
                if (siteLabel.isNotEmpty()) {
                    Text(
                        text = siteLabel,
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
