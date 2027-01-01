package ml.puredark.hviewer.ui.compose

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.util.Pair
import ml.puredark.hviewer.beans.CollectionGroup
import ml.puredark.hviewer.beans.LocalCollection
import ml.puredark.hviewer.ui.compose.components.ConfirmSheetDialog
import ml.puredark.hviewer.ui.compose.components.HViewerIcons
import ml.puredark.hviewer.ui.compose.components.HViewerTopBar
import ml.puredark.hviewer.ui.compose.components.InputSheetDialog
import ml.puredark.hviewer.ui.compose.components.OptionSheetDialog
import ml.puredark.hviewer.ui.compose.components.ValuePill
import ml.puredark.hviewer.ui.compose.components.popEnter
import ml.puredark.hviewer.ui.compose.screens.CollectionItemCard
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme

/**
 * Stateful Compose host for FavouriteActivity supporting expandable groups,
 * create/rename/delete/reorder group, move/reorder/delete favourite,
 * batch multi-select move & delete, and clear all.
 */
object FavouriteComposeHost {

    class Controller {
        val groups = mutableStateListOf<Pair<CollectionGroup, List<LocalCollection>>>()
        val expanded = mutableStateMapOf<Int, Boolean>()
        private var initializedExpand = false

        fun updateGroups(list: List<Pair<CollectionGroup, List<LocalCollection>>>) {
            groups.clear()
            groups.addAll(list)
            if (!initializedExpand && list.isNotEmpty()) {
                initializedExpand = true
                list.firstOrNull()?.first?.let { expanded[it.gid] = true }
            }
        }

        fun expandGroup(gid: Int) {
            expanded[gid] = true
        }
    }

    @JvmStatic
    fun attach(
        activity: Activity,
        initialGroups: List<Pair<CollectionGroup, List<LocalCollection>>>,
        onBack: Runnable,
        onItemClick: ItemCallback,
        onAddGroup: StringCallback,
        onRenameGroup: RenameGroupCallback,
        onDeleteGroup: GroupCallback,
        onDeleteItem: ItemCallback,
        onClearAll: Runnable,
        onReload: ReloadSupplier,
    ) {
        val controller = Controller().apply { updateGroups(initialGroups) }
        attachController(
            activity = activity,
            controller = controller,
            onBack = onBack,
            onItemClick = onItemClick,
            onAddGroup = { title ->
                onAddGroup.onValue(title)
                controller.updateGroups(onReload.reload())
            },
            onRenameGroup = { group, newName ->
                onRenameGroup.onRename(group, newName)
                controller.updateGroups(onReload.reload())
            },
            onDeleteGroup = { group ->
                onDeleteGroup.onGroup(group)
                controller.updateGroups(onReload.reload())
            },
            onDeleteItem = { item ->
                onDeleteItem.onItem(item)
                controller.updateGroups(onReload.reload())
            },
            onClearAll = {
                onClearAll.run()
                controller.updateGroups(onReload.reload())
            },
        )
    }

    @JvmStatic
    fun attachController(
        activity: Activity,
        controller: Controller,
        onBack: Runnable,
        onItemClick: ItemCallback,
        onAddGroup: StringCallback,
        onRenameGroup: RenameGroupCallback,
        onDeleteGroup: GroupCallback,
        onDeleteItem: ItemCallback,
        onClearAll: Runnable,
    ) {
        attachController(
            activity = activity,
            controller = controller,
            onBack = onBack,
            onItemClick = onItemClick,
            onAddGroup = onAddGroup,
            onRenameGroup = onRenameGroup,
            onDeleteGroup = onDeleteGroup,
            onDeleteItem = onDeleteItem,
            onClearAll = onClearAll,
            onMoveItem = null,
            onCreateGroupAndMoveItem = null,
            onReorderItem = null,
            onReorderGroup = null,
            onMoveItems = null,
            onCreateGroupAndMoveItems = null,
            onDeleteItems = null,
        )
    }

    @JvmStatic
    fun attachController(
        activity: Activity,
        controller: Controller,
        onBack: Runnable,
        onItemClick: ItemCallback,
        onAddGroup: StringCallback,
        onRenameGroup: RenameGroupCallback,
        onDeleteGroup: GroupCallback,
        onDeleteItem: ItemCallback,
        onClearAll: Runnable,
        onMoveItem: MoveItemCallback?,
        onCreateGroupAndMoveItem: CreateGroupAndMoveItemCallback?,
        onReorderItem: ReorderItemCallback?,
        onReorderGroup: ReorderGroupCallback?,
        onMoveItems: MoveItemsCallback? = null,
        onCreateGroupAndMoveItems: CreateGroupAndMoveItemsCallback? = null,
        onDeleteItems: DeleteItemsCallback? = null,
    ) {
        ComposeHost.setComposeContent(activity) {
            FavouriteScreen(
                groups = controller.groups,
                expanded = controller.expanded,
                onBack = { onBack.run() },
                onItemClick = { onItemClick.onItem(it) },
                onAddGroup = { onAddGroup.onValue(it) },
                onRenameGroup = { g, name -> onRenameGroup.onRename(g, name) },
                onDeleteGroup = { onDeleteGroup.onGroup(it) },
                onDeleteItem = { onDeleteItem.onItem(it) },
                onClearAll = { onClearAll.run() },
                onMoveItem = onMoveItem?.let { cb -> { item, group -> cb.onMove(item, group) } },
                onCreateGroupAndMoveItem = onCreateGroupAndMoveItem?.let { cb ->
                    { item, title -> cb.onCreateAndMove(item, title) }
                },
                onReorderItem = onReorderItem?.let { cb ->
                    { group, item, moveUp -> cb.onReorder(group, item, moveUp) }
                },
                onReorderGroup = onReorderGroup?.let { cb ->
                    { group, moveUp -> cb.onReorder(group, moveUp) }
                },
                onMoveItems = onMoveItems?.let { cb ->
                    { items, group -> cb.onMoveItems(items, group) }
                },
                onCreateGroupAndMoveItems = onCreateGroupAndMoveItems?.let { cb ->
                    { items, title -> cb.onCreateAndMoveItems(items, title) }
                },
                onDeleteItems = onDeleteItems?.let { cb ->
                    { items -> cb.onDeleteItems(items) }
                },
            )
        }
    }

    private data class SheetAction(
        val label: String,
        val onClick: () -> Unit,
    )

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun FavouriteScreen(
        groups: List<Pair<CollectionGroup, List<LocalCollection>>>,
        expanded: MutableMap<Int, Boolean>,
        onBack: () -> Unit,
        onItemClick: (LocalCollection) -> Unit,
        onAddGroup: (String) -> Unit,
        onRenameGroup: (CollectionGroup, String) -> Unit,
        onDeleteGroup: (CollectionGroup) -> Unit,
        onDeleteItem: (LocalCollection) -> Unit,
        onClearAll: () -> Unit,
        onMoveItem: ((LocalCollection, CollectionGroup) -> Unit)? = null,
        onCreateGroupAndMoveItem: ((LocalCollection, String) -> Unit)? = null,
        onReorderItem: ((CollectionGroup, LocalCollection, Boolean) -> Unit)? = null,
        onReorderGroup: ((CollectionGroup, Boolean) -> Unit)? = null,
        onMoveItems: ((List<LocalCollection>, CollectionGroup) -> Unit)? = null,
        onCreateGroupAndMoveItems: ((List<LocalCollection>, String) -> Unit)? = null,
        onDeleteItems: ((List<LocalCollection>) -> Unit)? = null,
    ) {
        var showCreateGroup by remember { mutableStateOf(false) }
        var showClearDialog by remember { mutableStateOf(false) }
        var groupActionTarget by remember { mutableStateOf<CollectionGroup?>(null) }
        var renameTarget by remember { mutableStateOf<CollectionGroup?>(null) }
        var deleteGroupTarget by remember { mutableStateOf<CollectionGroup?>(null) }
        var itemActionTarget by remember { mutableStateOf<LocalCollection?>(null) }
        var moveItemsTarget by remember { mutableStateOf<List<LocalCollection>?>(null) }
        var createGroupForItemsTarget by remember { mutableStateOf<List<LocalCollection>?>(null) }
        var deleteItemTarget by remember { mutableStateOf<LocalCollection?>(null) }
        var batchDeleteTargets by remember { mutableStateOf<List<LocalCollection>?>(null) }

        var selectionMode by remember { mutableStateOf(false) }
        val expandedSites = remember { mutableStateMapOf<String, Boolean>() }
        var selectedIds by remember { mutableStateOf(emptySet<Int>()) }

        val supportsBatchOps = onMoveItems != null || onDeleteItems != null ||
            onMoveItem != null || onCreateGroupAndMoveItems != null
        val allItems = remember(groups) { groups.flatMap { it.second ?: emptyList() } }
        val selectedItems = remember(allItems, selectionMode, selectedIds) {
            if (selectionMode) {
                allItems.filter { it.cid in selectedIds }
            } else {
                emptyList()
            }
        }

        fun exitSelectionMode() {
            selectionMode = false
            selectedIds = emptySet()
        }

        fun toggleItemSelection(cid: Int) {
            selectedIds = if (cid in selectedIds) selectedIds - cid else selectedIds + cid
        }

        BackHandler(enabled = selectionMode) {
            exitSelectionMode()
        }

        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            topBar = {
                HViewerTopBar(
                    title = if (selectionMode) "已选 ${selectedItems.size} 项" else "收藏夹",
                    onBack = {
                        if (selectionMode) exitSelectionMode() else onBack()
                    },
                    actions = {
                        if (selectionMode) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = HViewerTheme.extendedColors.oiFill,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { exitSelectionMode() },
                            ) {
                                Text(
                                    text = "完成",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                )
                            }
                        } else {
                            if (supportsBatchOps && allItems.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable {
                                            selectedIds = emptySet()
                                            selectionMode = true
                                        },
                                ) {
                                    Text(
                                        text = "整理",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                            }
                            if (groups.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(HViewerTheme.extendedColors.oiDangerBg)
                                        .clickable { showClearDialog = true },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = HViewerIcons.DeleteOutline,
                                        contentDescription = "清空",
                                        tint = HViewerTheme.extendedColors.oiDangerText,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    },
                )
            },
            bottomBar = {
                if (selectionMode) {
                    val hasSelection = selectedItems.isNotEmpty()
                    Surface(
                        color = HViewerTheme.extendedColors.oiSurface,
                        tonalElevation = 4.dp,
                        shadowElevation = 6.dp,
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "已选 ${selectedItems.size} 项",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (hasSelection) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.weight(1f),
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier
                                    .alpha(if (hasSelection) 1f else 0.45f)
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(50))
                                    .clickable(enabled = hasSelection) {
                                        moveItemsTarget = selectedItems
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = HViewerIcons.Folder,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = "移动到分组",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = HViewerTheme.extendedColors.oiDangerBg,
                                modifier = Modifier
                                    .alpha(if (hasSelection) 1f else 0.45f)
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(50))
                                    .clickable(enabled = hasSelection) {
                                        batchDeleteTargets = selectedItems
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = HViewerIcons.DeleteOutline,
                                        contentDescription = null,
                                        tint = HViewerTheme.extendedColors.oiDangerText,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = "取消收藏",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = HViewerTheme.extendedColors.oiDangerText,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            floatingActionButton = {
                if (!selectionMode) {
                    FloatingActionButton(
                        modifier = Modifier.popEnter(),
                        onClick = { showCreateGroup = true },
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ) {
                        Icon(HViewerIcons.Add, contentDescription = "新建分组")
                    }
                }
            },
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .then(if (selectionMode) Modifier else Modifier.navigationBarsPadding()),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    top = 8.dp,
                    end = 16.dp,
                    bottom = if (selectionMode) 16.dp else 88.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                groups.forEach { pair ->
                    val group = pair.first ?: return@forEach
                    val children = pair.second ?: emptyList()
                    val isOpen = expanded[group.gid] == true
                    val groupCids = children.map { it.cid }
                    val allGroupSelected = selectionMode && groupCids.isNotEmpty() && groupCids.all { it in selectedIds }

                    item(key = "group_${group.gid}", contentType = "fav_group") {
                        val chevronRotation by animateFloatAsState(
                            targetValue = if (isOpen) 180f else 0f,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            label = "favGroupChevron",
                        )
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = HViewerTheme.extendedColors.oiSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .animateItem(
                                    fadeInSpec = tween(200),
                                    placementSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                    fadeOutSpec = tween(150),
                                )
                                .clip(RoundedCornerShape(18.dp))
                                .combinedClickable(
                                    onClick = { expanded[group.gid] = !isOpen },
                                    onLongClick = {
                                        if (!selectionMode) {
                                            groupActionTarget = group
                                        }
                                    },
                                ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = HViewerIcons.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = group.title ?: "未命名分组",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                if (selectionMode && children.isNotEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = if (allGroupSelected) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            HViewerTheme.extendedColors.oiFill
                                        },
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable {
                                                if (allGroupSelected) {
                                                    selectedIds = selectedIds - groupCids.toSet()
                                                } else {
                                                    selectedIds = selectedIds + groupCids
                                                    expanded[group.gid] = true
                                                }
                                            },
                                    ) {
                                        Text(
                                            text = if (allGroupSelected) "取消全选" else "全选当前组",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                                            color = if (allGroupSelected) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                } else {
                                    ValuePill(text = "${children.size}")
                                    Spacer(Modifier.width(8.dp))
                                }
                                Icon(
                                    imageVector = HViewerIcons.ExpandMore,
                                    contentDescription = if (isOpen) "收起" else "展开",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
                                )
                            }
                        }
                    }
                    if (isOpen && children.isNotEmpty()) {
                        // Third level: category -> site -> favourites.
                        val siteGroups = children.groupBy { item ->
                            val sid = item.site?.sid ?: 0
                            if (sid > 0) "sid_$sid" else "title_${item.site?.title ?: ""}"
                        }
                        siteGroups.entries.forEachIndexed { siteIndex, (siteKey, siteItems) ->
                            val siteTitle = siteItems.firstOrNull()?.site?.title
                                ?.takeIf { it.isNotBlank() } ?: "未知站点"
                            val siteExpandKey = "${group.gid}|$siteKey"
                            // Single-site categories open straight through so the
                            // extra level never costs an extra tap there.
                            val siteOpen = expandedSites[siteExpandKey] ?: (siteGroups.size == 1)
                            val siteCids = siteItems.map { it.cid }
                            val allSiteSelected = selectionMode && siteCids.isNotEmpty() &&
                                siteCids.all { it in selectedIds }
                            item(key = "favsite_${group.gid}_$siteKey", contentType = "fav_site") {
                                val siteChevronRotation by animateFloatAsState(
                                    targetValue = if (siteOpen) 180f else 0f,
                                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                    label = "favSiteChevron",
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .animateItem(
                                            fadeInSpec = tween(
                                                durationMillis = 220,
                                                delayMillis = (siteIndex * 40).coerceAtMost(200),
                                            ),
                                            placementSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                            fadeOutSpec = tween(150),
                                        )
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { expandedSites[siteExpandKey] = !siteOpen }
                                        .padding(end = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    // Guide line under the category folder icon.
                                    Box(
                                        modifier = Modifier
                                            .width(27.dp)
                                            .height(44.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(1.5.dp)
                                                .fillMaxHeight()
                                                .background(MaterialTheme.colorScheme.outlineVariant),
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(5.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                                                ),
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Icon(
                                        imageVector = HViewerIcons.Folder,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = siteTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (selectionMode) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = if (allSiteSelected) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                HViewerTheme.extendedColors.oiFill
                                            },
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .clickable {
                                                    if (allSiteSelected) {
                                                        selectedIds = selectedIds - siteCids.toSet()
                                                    } else {
                                                        selectedIds = selectedIds + siteCids
                                                        expandedSites[siteExpandKey] = true
                                                    }
                                                },
                                        ) {
                                            Text(
                                                text = if (allSiteSelected) "取消全选" else "全选本站",
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                                                color = if (allSiteSelected) {
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            )
                                        }
                                        Spacer(Modifier.width(6.dp))
                                    } else {
                                        Text(
                                            text = "${siteItems.size}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 13.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                    }
                                    Icon(
                                        imageVector = HViewerIcons.ExpandMore,
                                        contentDescription = if (siteOpen) "收起" else "展开",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .size(18.dp)
                                            .graphicsLayer { rotationZ = siteChevronRotation },
                                    )
                                }
                            }
                            if (siteOpen) {
                                items(
                                    items = siteItems.withIndex().toList(),
                                    key = { (_, item) -> "fav_${group.gid}_${siteKey}_${item.cid}_${item.idCode ?: ""}" },
                                    contentType = { "fav_item" },
                                ) { (itemIndex, item) ->
                                    val isSelected = selectionMode && item.cid in selectedIds
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(IntrinsicSize.Min)
                                            .animateItem(
                                                fadeInSpec = tween(
                                                    durationMillis = 220,
                                                    delayMillis = (itemIndex * 35).coerceAtMost(210),
                                                ),
                                                placementSpec = spring(
                                                    stiffness = Spring.StiffnessMediumLow,
                                                ),
                                                fadeOutSpec = tween(150),
                                            ),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(27.dp)
                                                .fillMaxHeight(),
                                            contentAlignment = Alignment.TopCenter,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .width(1.5.dp)
                                                    .fillMaxHeight()
                                                    .background(MaterialTheme.colorScheme.outlineVariant),
                                            )
                                        }
                                        Spacer(Modifier.width(6.dp))
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(bottom = 8.dp),
                                        ) {
                                        CollectionItemCard(
                                            collection = item,
                                            onClick = {
                                                if (selectionMode) {
                                                    toggleItemSelection(item.cid)
                                                } else {
                                                    onItemClick(item)
                                                }
                                            },
                                            onLongClick = {
                                                if (selectionMode) {
                                                    toggleItemSelection(item.cid)
                                                } else {
                                                    itemActionTarget = item
                                                }
                                            },
                                        )
                                        if (selectionMode) {
                                            if (isSelected) {
                                                Box(
                                                    modifier = Modifier
                                                        .matchParentSize()
                                                        .clip(RoundedCornerShape(20.dp))
                                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                                                        .border(
                                                            BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
                                                            RoundedCornerShape(20.dp),
                                                        ),
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(10.dp)
                                                    .size(26.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (isSelected) {
                                                            MaterialTheme.colorScheme.primary
                                                        } else {
                                                            HViewerTheme.extendedColors.oiSurface.copy(alpha = 0.92f)
                                                        },
                                                    )
                                                    .then(
                                                        if (!isSelected) {
                                                            Modifier.border(
                                                                1.5.dp,
                                                                MaterialTheme.colorScheme.outlineVariant,
                                                                CircleShape,
                                                            )
                                                        } else {
                                                            Modifier
                                                        },
                                                    ),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                if (isSelected) {
                                                    Icon(
                                                        imageVector = HViewerIcons.Check,
                                                        contentDescription = "已选中",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(16.dp),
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

        if (showCreateGroup) {
            InputSheetDialog(
                title = "新建分组",
                hint = "输入分组名称",
                confirmText = "创建",
                onConfirm = { name ->
                    if (name.isNotBlank()) {
                        onAddGroup(name.trim())
                    }
                },
                onDismiss = { showCreateGroup = false },
            )
        }

        groupActionTarget?.let { target ->
            val groupList = groups.mapNotNull { it.first }
            val groupIndex = groupList.indexOfFirst { it.gid == target.gid }
            val actions = buildList {
                add(SheetAction("重命名分组") { renameTarget = target })
                if (onReorderGroup != null && groupIndex > 0) {
                    add(SheetAction("上移分组") { onReorderGroup(target, true) })
                }
                if (onReorderGroup != null && groupIndex in 0 until (groupList.size - 1)) {
                    add(SheetAction("下移分组") { onReorderGroup(target, false) })
                }
                add(SheetAction("删除分组") { deleteGroupTarget = target })
            }
            OptionSheetDialog(
                title = "分组操作",
                entries = actions.map { it.label },
                selectedIndex = -1,
                onSelected = { idx -> actions.getOrNull(idx)?.onClick?.invoke() },
                onDismiss = { groupActionTarget = null },
            )
        }

        itemActionTarget?.let { target ->
            val groupPair = groups.firstOrNull { it.first?.gid == target.gid }
                ?: groups.firstOrNull { p -> p.second?.any { it.cid == target.cid } == true }
            val group = groupPair?.first
            fun siteKeyOf(item: LocalCollection): String {
                val sid = item.site?.sid ?: 0
                return if (sid > 0) "sid_$sid" else "title_${item.site?.title ?: ""}"
            }
            val targetSiteKey = siteKeyOf(target)
            val siblings = (groupPair?.second ?: emptyList()).filter { siteKeyOf(it) == targetSiteKey }
            val itemIndex = siblings.indexOfFirst { it.cid == target.cid }
            val actions = buildList {
                if (onMoveItem != null || onCreateGroupAndMoveItem != null) {
                    add(SheetAction("移动到分组") { moveItemsTarget = listOf(target) })
                }
                if (onReorderItem != null && group != null && itemIndex > 0) {
                    add(SheetAction("上移") { onReorderItem(group, target, true) })
                }
                if (onReorderItem != null && group != null && itemIndex in 0 until (siblings.size - 1)) {
                    add(SheetAction("下移") { onReorderItem(group, target, false) })
                }
                if (supportsBatchOps) {
                    add(
                        SheetAction("多选整理") {
                            selectionMode = true
                            selectedIds = setOf(target.cid)
                        },
                    )
                }
                add(SheetAction("取消收藏") { deleteItemTarget = target })
            }
            OptionSheetDialog(
                title = "收藏操作",
                entries = actions.map { it.label },
                selectedIndex = -1,
                onSelected = { idx -> actions.getOrNull(idx)?.onClick?.invoke() },
                onDismiss = { itemActionTarget = null },
            )
        }

        moveItemsTarget?.let { targets ->
            val existingGroups = groups.mapNotNull { it.first }
            val distinctGids = targets.map { item ->
                groups.firstOrNull { p -> p.second?.any { it.cid == item.cid } == true }
                    ?.first?.gid ?: item.gid
            }.distinct()
            val singleCommonGid = if (distinctGids.size == 1) distinctGids.first() else -1
            val canCreateNew = onCreateGroupAndMoveItem != null || onCreateGroupAndMoveItems != null
            val entries = buildList {
                existingGroups.forEach { add(it.title ?: "未命名分组") }
                if (canCreateNew) {
                    add("+ 新建分组并移入")
                }
            }
            val selectedIndex = if (singleCommonGid > 0) {
                existingGroups.indexOfFirst { it.gid == singleCommonGid }
            } else {
                -1
            }
            OptionSheetDialog(
                title = "移动到分组",
                entries = entries,
                selectedIndex = selectedIndex,
                onSelected = { idx ->
                    if (idx in existingGroups.indices) {
                        val dest = existingGroups[idx]
                        expanded[dest.gid] = true
                        if (dest.gid != singleCommonGid) {
                            if (targets.size == 1 && !selectionMode) {
                                onMoveItem?.invoke(targets.first(), dest)
                            } else if (onMoveItems != null) {
                                onMoveItems(targets, dest)
                            } else {
                                targets.forEach { item -> onMoveItem?.invoke(item, dest) }
                            }
                        }
                        if (selectionMode) exitSelectionMode()
                    } else if (idx == existingGroups.size && canCreateNew) {
                        createGroupForItemsTarget = targets
                    }
                },
                onDismiss = { moveItemsTarget = null },
            )
        }

        createGroupForItemsTarget?.let { targets ->
            InputSheetDialog(
                title = "新建分组并移入",
                hint = "输入分组名称",
                confirmText = "创建并移入",
                onConfirm = { name ->
                    val trimmed = name.trim()
                    if (trimmed.isNotEmpty()) {
                        if (targets.size == 1 && !selectionMode && onCreateGroupAndMoveItem != null) {
                            onCreateGroupAndMoveItem(targets.first(), trimmed)
                        } else if (onCreateGroupAndMoveItems != null) {
                            onCreateGroupAndMoveItems(targets, trimmed)
                            if (selectionMode) exitSelectionMode()
                        } else if (targets.size == 1 && onCreateGroupAndMoveItem != null) {
                            onCreateGroupAndMoveItem(targets.first(), trimmed)
                            if (selectionMode) exitSelectionMode()
                        }
                    }
                },
                onDismiss = { createGroupForItemsTarget = null },
            )
        }

        renameTarget?.let { target ->
            InputSheetDialog(
                title = "重命名分组",
                hint = "输入新的分组名称",
                initialText = target.title ?: "",
                confirmText = "保存",
                onConfirm = { name ->
                    if (name.isNotBlank()) {
                        onRenameGroup(target, name.trim())
                    }
                },
                onDismiss = { renameTarget = null },
            )
        }

        deleteGroupTarget?.let { target ->
            ConfirmSheetDialog(
                title = "删除分组",
                message = "删除后将无法恢复，确定要继续吗？",
                confirmText = "删除",
                destructive = true,
                onConfirm = {
                    onDeleteGroup(target)
                },
                onDismiss = { deleteGroupTarget = null },
            )
        }

        deleteItemTarget?.let { target ->
            ConfirmSheetDialog(
                title = "移除收藏",
                message = "确定要从收藏夹中移除该作品吗？",
                confirmText = "移除",
                destructive = true,
                onConfirm = {
                    onDeleteItem(target)
                },
                onDismiss = { deleteItemTarget = null },
            )
        }

        batchDeleteTargets?.let { targets ->
            ConfirmSheetDialog(
                title = "取消收藏",
                message = "确定要从收藏夹中移除选中的 ${targets.size} 个作品吗？",
                confirmText = "移除",
                destructive = true,
                onConfirm = {
                    if (onDeleteItems != null) {
                        onDeleteItems(targets)
                    } else {
                        targets.forEach { onDeleteItem(it) }
                    }
                    exitSelectionMode()
                },
                onDismiss = { batchDeleteTargets = null },
            )
        }

        if (showClearDialog) {
            ConfirmSheetDialog(
                title = "清空收藏夹",
                message = "清空后所有收藏记录将无法恢复，确定继续吗？",
                confirmText = "清空",
                destructive = true,
                onConfirm = {
                    onClearAll()
                },
                onDismiss = { showClearDialog = false },
            )
        }
    }

    fun interface ItemCallback {
        fun onItem(item: LocalCollection)
    }

    fun interface GroupCallback {
        fun onGroup(group: CollectionGroup)
    }

    fun interface RenameGroupCallback {
        fun onRename(group: CollectionGroup, newName: String)
    }

    fun interface MoveItemCallback {
        fun onMove(item: LocalCollection, targetGroup: CollectionGroup)
    }

    fun interface CreateGroupAndMoveItemCallback {
        fun onCreateAndMove(item: LocalCollection, newGroupTitle: String)
    }

    fun interface MoveItemsCallback {
        fun onMoveItems(items: List<@JvmSuppressWildcards LocalCollection>, targetGroup: CollectionGroup)
    }

    fun interface CreateGroupAndMoveItemsCallback {
        fun onCreateAndMoveItems(items: List<@JvmSuppressWildcards LocalCollection>, newGroupTitle: String)
    }

    fun interface DeleteItemsCallback {
        fun onDeleteItems(items: List<@JvmSuppressWildcards LocalCollection>)
    }

    fun interface ReorderItemCallback {
        fun onReorder(group: CollectionGroup, item: LocalCollection, moveUp: Boolean)
    }

    fun interface ReorderGroupCallback {
        fun onReorder(group: CollectionGroup, moveUp: Boolean)
    }

    fun interface StringCallback {
        fun onValue(value: String)
    }

    fun interface ReloadSupplier {
        fun reload(): List<Pair<CollectionGroup, List<LocalCollection>>>
    }
}
