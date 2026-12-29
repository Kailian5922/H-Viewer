package ml.puredark.hviewer.ui.compose

import android.app.Activity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import ml.puredark.hviewer.beans.Collection
import ml.puredark.hviewer.ui.compose.components.ConfirmSheetDialog
import ml.puredark.hviewer.ui.compose.screens.CollectionListScreen

/**
 * Stateful Compose host for HistoryActivity (replaces activity_collection_list.xml + CollectionAdapter).
 */
object HistoryComposeHost {

    class Controller {
        val items = mutableStateListOf<Collection>()

        fun updateItems(list: List<Collection>) {
            items.clear()
            items.addAll(list)
        }
    }

    @JvmStatic
    fun attach(
        activity: Activity,
        initialItems: List<Collection>,
        onBack: Runnable,
        onItemClick: CollectionCallback,
        onDeleteItem: CollectionCallback,
        onClearAll: Runnable,
        onReload: ReloadSupplier,
    ) {
        val controller = Controller().apply { updateItems(initialItems) }
        attachController(
            activity = activity,
            controller = controller,
            onBack = onBack,
            onItemClick = onItemClick,
            onDeleteItem = { target ->
                onDeleteItem.onCollection(target)
                controller.updateItems(onReload.reload())
            },
            onClearAll = {
                onClearAll.run()
                controller.updateItems(onReload.reload())
            },
        )
    }

    @JvmStatic
    fun attachController(
        activity: Activity,
        controller: Controller,
        onBack: Runnable,
        onItemClick: CollectionCallback,
        onDeleteItem: CollectionCallback,
        onClearAll: Runnable,
    ) {
        ComposeHost.setComposeContent(activity) {
            var pendingDelete by remember { mutableStateOf<Collection?>(null) }
            var showClearDialog by remember { mutableStateOf(false) }

            CollectionListScreen(
                title = "历史记录",
                items = controller.items,
                emptyText = "暂无浏览历史",
                onBack = { onBack.run() },
                onClearAll = { showClearDialog = true },
                onItemClick = { onItemClick.onCollection(it) },
                onItemLongClick = { pendingDelete = it },
            )

            pendingDelete?.let { target ->
                ConfirmSheetDialog(
                    title = "删除记录",
                    message = "删除后将无法恢复，确定删除这条历史记录吗？",
                    confirmText = "删除",
                    destructive = true,
                    onConfirm = { onDeleteItem.onCollection(target) },
                    onDismiss = { pendingDelete = null },
                )
            }

            if (showClearDialog) {
                ConfirmSheetDialog(
                    title = "清空历史记录",
                    message = "清空后所有浏览历史将无法恢复，确定继续吗？",
                    confirmText = "清空",
                    destructive = true,
                    onConfirm = { onClearAll.run() },
                    onDismiss = { showClearDialog = false },
                )
            }
        }
    }

    fun interface CollectionCallback {
        fun onCollection(collection: Collection)
    }

    fun interface ReloadSupplier {
        fun reload(): List<Collection>
    }
}
