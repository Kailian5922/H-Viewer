package ml.puredark.hviewer.ui.compose

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import ml.puredark.hviewer.ui.compose.components.HViewerIcons
import ml.puredark.hviewer.ui.compose.components.ConfirmSheetDialog
import ml.puredark.hviewer.ui.compose.components.HViewerTopBar
import ml.puredark.hviewer.ui.compose.components.InputSheetDialog
import ml.puredark.hviewer.ui.compose.components.OptionSheetDialog
import ml.puredark.hviewer.ui.compose.components.ValuePill
import ml.puredark.hviewer.ui.compose.screens.CollectionItemCard
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme
import ml.puredark.hviewer.ui.compose.components.popEnter

/**
 * Stateful Compose host for FavouriteActivity supporting expandable groups,
 * create/rename/delete group, delete favourite, and clear all.
 */
object FavouriteComposeHost {

    @OptIn(ExperimentalFoundationApi::class)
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
        ComposeHost.setComposeContent(activity) {
            val groups = remember {
                mutableStateListOf<Pair<CollectionGroup, List<LocalCollection>>>().apply {
                    addAll(initialGroups)
                }
            }
            val expanded = remember {
                mutableStateMapOf<Int, Boolean>().apply {
                    initialGroups.firstOrNull()?.first?.let { put(it.gid, true) }
                }
            }
            var showCreateGroup by remember { mutableStateOf(false) }
            var showClearDialog by remember { mutableStateOf(false) }
            var groupActionTarget by remember { mutableStateOf<CollectionGroup?>(null) }
            var renameTarget by remember { mutableStateOf<CollectionGroup?>(null) }
            var deleteGroupTarget by remember { mutableStateOf<CollectionGroup?>(null) }
            var deleteItemTarget by remember { mutableStateOf<LocalCollection?>(null) }

            fun refresh() {
                groups.clear()
                groups.addAll(onReload.reload())
            }

            Scaffold(
                containerColor = MaterialTheme.colorScheme.surface,
                topBar = {
                    HViewerTopBar(
                        title = "收藏夹",
                        onBack = { onBack.run() },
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
                        item(key = "group_${group.gid}") {
                            Column {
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
                                AnimatedVisibility(visible = isOpen && children.isNotEmpty()) {
                                    Column(
                                        modifier = Modifier.padding(top = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        children.forEach { item ->
                                            CollectionItemCard(
                                                collection = item,
                                                onClick = { onItemClick.onItem(item) },
                                                onLongClick = { deleteItemTarget = item },
                                            )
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
                            onAddGroup.onValue(name.trim())
                            refresh()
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
                            onRenameGroup.onRename(target, name.trim())
                            refresh()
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
                        onDeleteGroup.onGroup(target)
                        refresh()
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
                        onDeleteItem.onItem(target)
                        refresh()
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
                        onClearAll.run()
                        refresh()
                    },
                    onDismiss = { showClearDialog = false },
                )
            }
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
