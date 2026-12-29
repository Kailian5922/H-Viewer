package ml.puredark.hviewer.ui.compose

import android.app.Activity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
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
 * create/rename/delete group, delete favourite, and clear all.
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
            )
        }
    }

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
    ) {
        var showCreateGroup by remember { mutableStateOf(false) }
        var showClearDialog by remember { mutableStateOf(false) }
        var groupActionTarget by remember { mutableStateOf<CollectionGroup?>(null) }
        var renameTarget by remember { mutableStateOf<CollectionGroup?>(null) }
        var deleteGroupTarget by remember { mutableStateOf<CollectionGroup?>(null) }
        var deleteItemTarget by remember { mutableStateOf<LocalCollection?>(null) }

        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            topBar = {
                HViewerTopBar(
                    title = "收藏夹",
                    onBack = onBack,
                    actions = {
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
                    },
                )
            },
            floatingActionButton = {
                FloatingActionButton(
                    modifier = Modifier.popEnter(),
                    onClick = { showCreateGroup = true },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Icon(HViewerIcons.Add, contentDescription = "新建分组")
                }
            },
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                groups.forEach { pair ->
                    val group = pair.first ?: return@forEach
                    val children = pair.second ?: emptyList()
                    val isOpen = expanded[group.gid] == true
                    item(key = "group_${group.gid}", contentType = "fav_group") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = HViewerTheme.extendedColors.oiSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .combinedClickable(
                                    onClick = { expanded[group.gid] = !isOpen },
                                    onLongClick = { groupActionTarget = group },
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
                                ValuePill(text = "${children.size}")
                                Spacer(Modifier.width(8.dp))
                                Icon(
                                    imageVector = if (isOpen) HViewerIcons.ExpandLess else HViewerIcons.ExpandMore,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (isOpen && children.isNotEmpty()) {
                        items(
                            items = children,
                            key = { item -> "fav_${group.gid}_${item.cid}_${item.idCode ?: ""}" },
                            contentType = { "fav_item" },
                        ) { item ->
                            CollectionItemCard(
                                collection = item,
                                onClick = { onItemClick(item) },
                                onLongClick = { deleteItemTarget = item },
                            )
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
            OptionSheetDialog(
                title = "分组操作",
                entries = listOf("重命名分组", "删除分组"),
                selectedIndex = -1,
                onSelected = { idx ->
                    if (idx == 0) renameTarget = target else deleteGroupTarget = target
                },
                onDismiss = { groupActionTarget = null },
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

    fun interface StringCallback {
        fun onValue(value: String)
    }

    fun interface ReloadSupplier {
        fun reload(): List<Pair<CollectionGroup, List<LocalCollection>>>
    }
}
