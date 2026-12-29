package ml.puredark.hviewer.ui.compose

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.util.Pair
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import ml.puredark.hviewer.beans.CollectionGroup
import ml.puredark.hviewer.beans.DownloadTask
import ml.puredark.hviewer.ui.activities.BaseActivity
import ml.puredark.hviewer.ui.compose.components.ConfirmSheetDialog
import ml.puredark.hviewer.ui.compose.components.FloatingSheetDialog
import ml.puredark.hviewer.ui.compose.components.HViewerIcons
import ml.puredark.hviewer.ui.compose.components.HViewerTopBar
import ml.puredark.hviewer.ui.compose.components.InputSheetDialog
import ml.puredark.hviewer.ui.compose.components.OptionSheetDialog
import ml.puredark.hviewer.ui.compose.components.SheetFooterButtons
import ml.puredark.hviewer.ui.compose.components.rememberBoundedImageRequest
import ml.puredark.hviewer.ui.compose.components.segmentedCardShape
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme

/**
 * Pure native Jetpack Compose UI for DownloadActivity.
 */
object DownloadComposeHost {

    private const val PROGRESS_THROTTLE_MS = 200L

    interface Callbacks {
        fun onDownloadingClick(task: DownloadTask)
        fun onDownloadingRestart(task: DownloadTask)
        fun onDeleteTask(task: DownloadTask, deleteLocalFiles: Boolean)
        fun onOpenTask(task: DownloadTask)
        fun onAddGroup(title: String)
        fun onRenameGroup(group: CollectionGroup, newTitle: String)
        fun onDeleteGroup(group: CollectionGroup)
        fun onMoveTaskToGroup(task: DownloadTask, targetGroup: CollectionGroup)
        fun onCreateGroupAndMoveTask(task: DownloadTask, newGroupTitle: String)
        fun onReorderTask(group: CollectionGroup, task: DownloadTask, moveUp: Boolean)
        fun onReorderGroup(group: CollectionGroup, moveUp: Boolean)
    }

    class Controller(private val activity: BaseActivity) {
        val downloadingTasks = mutableStateListOf<DownloadTask>()
        val downloadedGroups = mutableStateListOf<Pair<CollectionGroup, List<DownloadTask>>>()
        val expandedGroups = mutableStateMapOf<Int, Boolean>()
        val refreshTick = mutableIntStateOf(0)

        private val mainHandler = Handler(Looper.getMainLooper())
        private var lastBumpAt = 0L
        private var pendingBump = false
        private val bumpRunnable = Runnable {
            pendingBump = false
            lastBumpAt = SystemClock.uptimeMillis()
            refreshTick.intValue++
        }

        fun updateDownloading(list: List<DownloadTask>) {
            downloadingTasks.clear()
            downloadingTasks.addAll(list)
            bumpImmediate()
        }

        fun updateDownloaded(groups: List<Pair<CollectionGroup, List<DownloadTask>>>) {
            downloadedGroups.clear()
            downloadedGroups.addAll(groups)
            bumpImmediate()
        }

        fun expandGroup(gid: Int) {
            expandedGroups[gid] = true
        }

        fun bumpImmediate() {
            mainHandler.removeCallbacks(bumpRunnable)
            pendingBump = false
            lastBumpAt = SystemClock.uptimeMillis()
            refreshTick.intValue++
        }

        fun bumpProgress() {
            val now = SystemClock.uptimeMillis()
            val elapsed = now - lastBumpAt
            if (elapsed >= PROGRESS_THROTTLE_MS) {
                bumpImmediate()
            } else if (!pendingBump) {
                pendingBump = true
                mainHandler.postDelayed(bumpRunnable, PROGRESS_THROTTLE_MS - elapsed)
            }
        }

        fun destroy() {
            mainHandler.removeCallbacksAndMessages(null)
            pendingBump = false
        }

        fun attach(callbacks: Callbacks) {
            activity.setContent {
                HViewerTheme {
                    DownloadScreen(
                        downloading = downloadingTasks,
                        downloadedGroups = downloadedGroups,
                        expandedGroups = expandedGroups,
                        tickProvider = { refreshTick.intValue },
                        onBack = { activity.onBackPressedDispatcher.onBackPressed() },
                        callbacks = callbacks,
                    )
                }
            }
        }
    }
}

private data class DownloadSheetAction(
    val label: String,
    val onClick: () -> Unit,
)

@Composable
private fun DownloadScreen(
    downloading: List<DownloadTask>,
    downloadedGroups: List<Pair<CollectionGroup, List<DownloadTask>>>,
    expandedGroups: MutableMap<Int, Boolean>,
    tickProvider: () -> Int,
    onBack: () -> Unit,
    callbacks: DownloadComposeHost.Callbacks,
) {
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val scope = rememberCoroutineScope()

    var actionTask by remember { mutableStateOf<DownloadTask?>(null) }
    var completedActionTask by remember { mutableStateOf<DownloadTask?>(null) }
    var moveTaskTarget by remember { mutableStateOf<DownloadTask?>(null) }
    var createGroupForTaskTarget by remember { mutableStateOf<DownloadTask?>(null) }
    var deleteTaskTarget by remember { mutableStateOf<DownloadTask?>(null) }
    var showAddGroupDialog by remember { mutableStateOf(false) }
    var groupActionTarget by remember { mutableStateOf<CollectionGroup?>(null) }
    var renameGroupTarget by remember { mutableStateOf<CollectionGroup?>(null) }
    var deleteGroupTarget by remember { mutableStateOf<CollectionGroup?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            Column(modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
                HViewerTopBar(
                    title = "下载管理",
                    onBack = onBack,
                    actions = {
                        Box(
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .clickable { showAddGroupDialog = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = HViewerIcons.Add,
                                contentDescription = "新建分组",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    },
                )
                SegmentedDownloadTabs(
                    selectedIndex = pagerState.currentPage,
                    onSelect = { idx ->
                        scope.launch { pagerState.animateScrollToPage(idx) }
                    },
                )
            }
        },
    ) { innerPadding ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) { page ->
            if (page == 0) {
                if (downloading.isEmpty()) {
                    EmptyDownloadState(
                        title = "暂无下载任务",
                        subtitle = "在画册详情页点击下载后，任务会出现在这里",
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .navigationBarsPadding(),
                    ) {
                        items(
                            items = downloading,
                            key = { it.did },
                            contentType = { "downloading_task" },
                        ) { task ->
                            DownloadingTaskCard(
                                task = task,
                                tickProvider = tickProvider,
                                onClick = { callbacks.onDownloadingClick(task) },
                                onLongClick = { actionTask = task },
                            )
                        }
                    }
                }
            } else {
                if (downloadedGroups.isEmpty()) {
                    EmptyDownloadState(
                        title = "暂无已完成下载",
                        subtitle = "下载完成的画册会按分组显示在这里",
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .navigationBarsPadding(),
                    ) {
                        downloadedGroups.forEach { pair ->
                            val group = pair.first ?: return@forEach
                            val items = pair.second ?: emptyList()
                            val isExpanded = expandedGroups[group.gid] ?: true
                            item(key = "group_${group.gid}", contentType = "downloaded_group") {
                                DownloadGroupHeader(
                                    title = group.title ?: "未分组",
                                    count = items.size,
                                    expanded = isExpanded,
                                    onClick = { expandedGroups[group.gid] = !isExpanded },
                                    onLongClick = { groupActionTarget = group },
                                )
                            }
                            if (isExpanded) {
                                items(
                                    count = items.size,
                                    key = { i -> "dl_${group.gid}_${items[i].did}" },
                                    contentType = { "downloaded_task" },
                                ) { i ->
                                    val task = items[i]
                                    DownloadedTaskCard(
                                        task = task,
                                        shape = segmentedCardShape(i, items.size),
                                        onClick = { callbacks.onOpenTask(task) },
                                        onLongClick = { completedActionTask = task },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    actionTask?.let { task ->
        val isVideo = task.collection?.videos != null && task.collection.videos.isNotEmpty()
        OptionSheetDialog(
            title = "任务操作",
            entries = if (isVideo) listOf("重新下载", "删除任务") else listOf("浏览内容", "删除任务"),
            selectedIndex = -1,
            onSelected = { idx ->
                if (idx == 0) {
                    if (isVideo) callbacks.onDownloadingRestart(task)
                    else callbacks.onOpenTask(task)
                } else if (idx == 1) {
                    deleteTaskTarget = task
                }
            },
            onDismiss = { actionTask = null },
        )
    }

    completedActionTask?.let { task ->
        val currentGid = task.collection?.gid ?: -1
        val groupPair = downloadedGroups.firstOrNull { it.first?.gid == currentGid }
            ?: downloadedGroups.firstOrNull { p -> p.second?.any { it.did == task.did } == true }
        val group = groupPair?.first
        val siblings = groupPair?.second ?: emptyList()
        val taskIndex = siblings.indexOfFirst { it.did == task.did }
        val actions = buildList {
            add(DownloadSheetAction("移动到分组") { moveTaskTarget = task })
            if (group != null && taskIndex > 0) {
                add(DownloadSheetAction("上移") { callbacks.onReorderTask(group, task, true) })
            }
            if (group != null && taskIndex in 0 until (siblings.size - 1)) {
                add(DownloadSheetAction("下移") { callbacks.onReorderTask(group, task, false) })
            }
            add(DownloadSheetAction("删除任务") { deleteTaskTarget = task })
        }
        OptionSheetDialog(
            title = "任务操作",
            entries = actions.map { it.label },
            selectedIndex = -1,
            onSelected = { idx -> actions.getOrNull(idx)?.onClick?.invoke() },
            onDismiss = { completedActionTask = null },
        )
    }

    moveTaskTarget?.let { task ->
        val existingGroups = downloadedGroups.mapNotNull { it.first }
        val currentGid = downloadedGroups.firstOrNull { p -> p.second?.any { it.did == task.did } == true }
            ?.first?.gid ?: task.collection?.gid ?: -1
        val entries = existingGroups.map { it.title ?: "未分组" } + "+ 新建分组并移入"
        val selectedIndex = existingGroups.indexOfFirst { it.gid == currentGid }
        OptionSheetDialog(
            title = "移动到分组",
            entries = entries,
            selectedIndex = selectedIndex,
            onSelected = { idx ->
                if (idx in existingGroups.indices) {
                    val dest = existingGroups[idx]
                    expandedGroups[dest.gid] = true
                    if (dest.gid != currentGid) {
                        callbacks.onMoveTaskToGroup(task, dest)
                    }
                } else if (idx == existingGroups.size) {
                    createGroupForTaskTarget = task
                }
            },
            onDismiss = { moveTaskTarget = null },
        )
    }

    createGroupForTaskTarget?.let { task ->
        InputSheetDialog(
            title = "新建分组并移入",
            hint = "输入分组名称",
            initialText = "",
            confirmText = "创建并移入",
            onConfirm = { title ->
                val trimmed = title.trim()
                if (trimmed.isNotEmpty()) {
                    callbacks.onCreateGroupAndMoveTask(task, trimmed)
                }
            },
            onDismiss = { createGroupForTaskTarget = null },
        )
    }

    deleteTaskTarget?.let { task ->
        var deleteLocalFiles by remember(task.did) { mutableStateOf(false) }
        FloatingSheetDialog(
            title = "删除下载任务",
            onDismiss = { deleteTaskTarget = null },
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = HViewerTheme.extendedColors.oiFill,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { deleteLocalFiles = !deleteLocalFiles },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = deleteLocalFiles,
                        onCheckedChange = { deleteLocalFiles = it },
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "同时删除本地文件",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            SheetFooterButtons(
                cancelText = "取消",
                confirmText = "删除",
                destructive = true,
                onCancel = { deleteTaskTarget = null },
                onConfirm = {
                    val t = task
                    val delFiles = deleteLocalFiles
                    deleteTaskTarget = null
                    callbacks.onDeleteTask(t, delFiles)
                },
            )
        }
    }

    if (showAddGroupDialog) {
        InputSheetDialog(
            title = "新建分组",
            hint = "输入分组名称",
            initialText = "",
            confirmText = "创建",
            onConfirm = { title ->
                if (title.isNotBlank()) callbacks.onAddGroup(title.trim())
            },
            onDismiss = { showAddGroupDialog = false },
        )
    }

    groupActionTarget?.let { group ->
        val groupList = downloadedGroups.mapNotNull { it.first }
        val groupIndex = groupList.indexOfFirst { it.gid == group.gid }
        val actions = buildList {
            add(DownloadSheetAction("重命名分组") { renameGroupTarget = group })
            if (groupIndex > 0) {
                add(DownloadSheetAction("上移分组") { callbacks.onReorderGroup(group, true) })
            }
            if (groupIndex in 0 until (groupList.size - 1)) {
                add(DownloadSheetAction("下移分组") { callbacks.onReorderGroup(group, false) })
            }
            add(DownloadSheetAction("删除分组") { deleteGroupTarget = group })
        }
        OptionSheetDialog(
            title = "分组操作",
            entries = actions.map { it.label },
            selectedIndex = -1,
            onSelected = { idx -> actions.getOrNull(idx)?.onClick?.invoke() },
            onDismiss = { groupActionTarget = null },
        )
    }

    renameGroupTarget?.let { group ->
        InputSheetDialog(
            title = "重命名分组",
            hint = "输入新的分组名称",
            initialText = group.title ?: "",
            confirmText = "保存",
            onConfirm = { title ->
                if (title.isNotBlank()) callbacks.onRenameGroup(group, title.trim())
            },
            onDismiss = { renameGroupTarget = null },
        )
    }

    deleteGroupTarget?.let { group ->
        ConfirmSheetDialog(
            title = "删除分组",
            message = "删除后将无法恢复，确定要继续吗？",
            confirmText = "删除",
            destructive = true,
            onConfirm = { callbacks.onDeleteGroup(group) },
            onDismiss = { deleteGroupTarget = null },
        )
    }
}

@Composable
private fun SegmentedDownloadTabs(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    val activeText = MaterialTheme.colorScheme.onPrimaryContainer
    val inactiveText = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .height(44.dp),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(4.dp)) {
            val halfWidth = maxWidth / 2
            val offset by animateDpAsState(
                targetValue = if (selectedIndex == 0) 0.dp else halfWidth,
                label = "tabIndicator",
            )
            Box(
                modifier = Modifier
                    .offset(x = offset)
                    .width(halfWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.primaryContainer),
            )
            Row(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .clickable { onSelect(0) },
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = HViewerIcons.Download,
                            contentDescription = null,
                            tint = if (selectedIndex == 0) activeText else inactiveText,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "当前任务",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selectedIndex == 0) activeText else inactiveText,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .clickable { onSelect(1) },
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = HViewerIcons.Check,
                            contentDescription = null,
                            tint = if (selectedIndex == 1) activeText else inactiveText,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "已完成",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selectedIndex == 1) activeText else inactiveText,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DownloadingTaskCard(
    task: DownloadTask,
    tickProvider: () -> Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    @Suppress("UNUSED_VARIABLE")
    val tick = tickProvider()
    val picDone = task.getDownloadedPictureCount()
    val picTotal = task.collection?.pictures?.size ?: 0
    val vidDone = task.getDownloadedVideoCount()
    val vidTotal = task.collection?.videos?.size ?: 0
    val total = picTotal + vidTotal
    val done = picDone + vidDone
    val progress = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f

    val statusText = when (task.status) {
        DownloadTask.STATUS_GETTING -> task.progressLabel ?: "下载中…"
        DownloadTask.STATUS_IN_QUEUE -> "排队中"
        DownloadTask.STATUS_PAUSED -> "已暂停"
        DownloadTask.STATUS_COMPLETED -> "已完成"
        else -> "等待中"
    }

    val shape = RoundedCornerShape(20.dp)
    Surface(
        shape = shape,
        color = HViewerTheme.extendedColors.oiSurface,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(64.dp)
                    .height(82.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer),
            ) {
                val coverModel = rememberBoundedImageRequest(
                    url = task.collection?.cover,
                    width = 64.dp,
                    height = 82.dp,
                    referer = task.collection?.referer,
                )
                AsyncImage(
                    model = coverModel,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.collection?.title ?: "未命名",
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (task.status == DownloadTask.STATUS_GETTING) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (total > 0) {
                        Text(
                            text = "$done/$total",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(50)),
                )
            }
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (task.status == DownloadTask.STATUS_GETTING) {
                        HViewerIcons.Pause
                    } else {
                        HViewerIcons.PlayArrow
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DownloadGroupHeader(
    title: String,
    count: Int,
    expanded: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = HViewerIcons.Folder,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "$count",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(4.dp))
        Icon(
            imageVector = if (expanded) HViewerIcons.ExpandLess else HViewerIcons.ExpandMore,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DownloadedTaskCard(
    task: DownloadTask,
    shape: androidx.compose.ui.graphics.Shape,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Surface(
        shape = shape,
        color = HViewerTheme.extendedColors.oiSurface,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .height(72.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer),
            ) {
                val coverModel = rememberBoundedImageRequest(
                    url = task.collection?.cover,
                    width = 56.dp,
                    height = 72.dp,
                    referer = task.collection?.referer,
                )
                AsyncImage(
                    model = coverModel,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.collection?.title ?: "未命名",
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                val siteName = task.collection?.site?.title ?: ""
                val picCount = task.collection?.pictures?.size ?: 0
                val vidCount = task.collection?.videos?.size ?: 0
                val meta = buildList {
                    if (siteName.isNotEmpty()) add(siteName)
                    if (picCount > 0) add("${picCount}P")
                    if (vidCount > 0) add("${vidCount}V")
                }.joinToString(" · ")
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                imageVector = HViewerIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun EmptyDownloadState(
    title: String,
    subtitle: String,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = HViewerIcons.Download,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(32.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
