package ml.puredark.hviewer.ui.compose.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.text.input.PasswordVisualTransformation
import ml.puredark.hviewer.BuildConfig
import ml.puredark.hviewer.ui.compose.components.FloatingSheetDialog
import ml.puredark.hviewer.ui.compose.components.SheetFooterButtons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ml.puredark.hviewer.ui.compose.components.ConfirmSheetDialog
import ml.puredark.hviewer.ui.compose.components.NumberStepperSheetDialog
import ml.puredark.hviewer.ui.compose.components.OptionSheetDialog
import ml.puredark.hviewer.ui.compose.components.SectionLabel
import ml.puredark.hviewer.ui.compose.components.SettingsRow
import ml.puredark.hviewer.ui.compose.components.SettingsSwitchRow
import ml.puredark.hviewer.ui.compose.components.segmentedCardShape

data class SettingsMainUiState(
    val heroPage: Int = 0,
    val warpEnabled: Boolean = false,
    val warpStatus: String = "未开启 · 点按管理节点与账号",
    val vlessEnabled: Boolean = false,
    val vlessStatus: String = "未开启 · 点按管理节点与订阅",
    val rememberLastSite: Boolean = false,
    val viewHighRes: Boolean = false,
    val preloadPages: Int = 2,
    val viewDirectionIndex: Int = 0,
    val viewDirectionEntries: List<String> = emptyList(),
    val volumeFlick: Boolean = true,
    val onePicGallery: Boolean = false,
    val oneHandMode: Boolean = false,
    val videoPlayerIndex: Int = 0,
    val videoPlayerEntries: List<String> = emptyList(),
    val downloadHighRes: Boolean = true,
    val downloadNoMedia: Boolean = true,
    val downloadPathDisplay: String = "",
    val cacheSizeMb: Int = 300,
    val cacheUsedLabel: String = "0.00 MB",
    val lockSummary: String = "未设置",
    val webDavSummary: String = "请绑定 WebDAV",
    val webDavUrl: String = "",
    val webDavUser: String = "",
    val restoreStrategyIndex: Int = 0,
    val errorPrompt: Boolean = true,
    val favouriteAutoClassify: Boolean = true,
)

interface SettingsMainCallbacks {
    fun onHeroPageChanged(page: Int)
    fun onWarpCardClick()
    fun onWarpToggle(enable: Boolean)
    fun onVlessCardClick()
    fun onVlessToggle(enable: Boolean)
    fun onToggleBool(key: String, value: Boolean)
    fun onPreloadPagesChange(pages: Int)
    fun onViewDirectionChange(index: Int)
    fun onVideoPlayerChange(index: Int)
    fun onDownloadPathClick()
    fun onDownloadImport()
    fun onFavouriteExport()
    fun onFavouriteImport()
    fun onCacheSizeChange(mb: Int)
    fun onCleanCache()
    fun onBackup()
    fun onRestore()
    fun onWebDavConfig(url: String, user: String, pass: String)
    fun onWebDavBackup()
    fun onWebDavRestore()
    fun onRestoreStrategyChange(index: Int)
    fun onOpenLockMethods()
    fun onCheckUpdate()
    fun onOpenLicense()
    fun onOpenPrivacy()
    fun onOpenAbout()
    fun onSendLog()
    fun onToggleErrorPrompt(enabled: Boolean)
}

/**
 * Pure Jetpack Compose replacement for res/xml/preferences.xml & view_settings_hero.xml.
 */
@Composable
fun SettingsMainScreen(
    state: SettingsMainUiState,
    callbacks: SettingsMainCallbacks,
    modifier: Modifier = Modifier,
) {
    var showPreloadDialog by remember { mutableStateOf(false) }
    var showDirectionDialog by remember { mutableStateOf(false) }
    var showVideoPlayerDialog by remember { mutableStateOf(false) }
    var showCacheSizeDialog by remember { mutableStateOf(false) }
    var showCleanCacheDialog by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var showRestoreDialog by remember { mutableStateOf(false) }
    var showImportDownloadDialog by remember { mutableStateOf(false) }
    var showExportFavDialog by remember { mutableStateOf(false) }
    var showImportFavDialog by remember { mutableStateOf(false) }
    var showWebDavDialog by remember { mutableStateOf(false) }
    var showStrategyDialog by remember { mutableStateOf(false) }
    var showWebDavRestoreDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 36.dp)
            .navigationBarsPadding(),
    ) {
        if (!BuildConfig.HAS_PROXY) {
            SectionLabel("代理")
            SettingsRow(
                title = "Lite 版无内置代理",
                summary = "此版本不含 WARP / VLESS，需要代理时请配合外部代理工具使用",
                showChevron = false,
            )
        } else SettingsHeroSection(
            activePage = state.heroPage,
            warpTitle = "WARP 加速",
            warpStatus = state.warpStatus,
            warpEnabled = state.warpEnabled,
            vlessTitle = "VLESS 加速",
            vlessStatus = state.vlessStatus,
            vlessEnabled = state.vlessEnabled,
            onPageChanged = callbacks::onHeroPageChanged,
            onWarpCardClick = callbacks::onWarpCardClick,
            onWarpToggle = callbacks::onWarpToggle,
            onVlessCardClick = callbacks::onVlessCardClick,
            onVlessToggle = callbacks::onVlessToggle,
        )

        SectionLabel("浏览")
        SettingsSwitchRow(
            title = "记住上次站点",
            summary = "启动时自动打开上次浏览的站点",
            checked = state.rememberLastSite,
            onCheckedChange = { callbacks.onToggleBool("pref_view_rememberLastSite", it) },
            shape = segmentedCardShape(0, 8),
        )
        SettingsSwitchRow(
            title = "浏览高清图",
            summary = "优先加载原图或高分辨率图片",
            checked = state.viewHighRes,
            onCheckedChange = { callbacks.onToggleBool("pref_view_high_res", it) },
            shape = segmentedCardShape(1, 8),
        )
        SettingsRow(
            title = "预加载页数",
            pillText = "${state.preloadPages} 页",
            onClick = { showPreloadDialog = true },
            shape = segmentedCardShape(2, 8),
        )
        SettingsRow(
            title = "阅读方向",
            pillText = state.viewDirectionEntries.getOrNull(state.viewDirectionIndex) ?: "默认",
            onClick = { showDirectionDialog = true },
            shape = segmentedCardShape(3, 8),
        )
        SettingsSwitchRow(
            title = "音量键翻页",
            summary = "看图时使用音量键切换上一张 / 下一张",
            checked = state.volumeFlick,
            onCheckedChange = { callbacks.onToggleBool("pref_view_volume_flick", it) },
            shape = segmentedCardShape(4, 8),
        )
        SettingsSwitchRow(
            title = "单图图册直接打开",
            summary = "只有一张图片时跳过详情页",
            checked = state.onePicGallery,
            onCheckedChange = { callbacks.onToggleBool("pref_view_one_pic_gallery", it) },
            shape = segmentedCardShape(5, 8),
        )
        SettingsSwitchRow(
            title = "单手模式",
            summary = "点击屏幕左侧/右侧均为下一页",
            checked = state.oneHandMode,
            onCheckedChange = { callbacks.onToggleBool("pref_view_one_hand", it) },
            shape = segmentedCardShape(6, 8),
        )
        SettingsRow(
            title = "视频播放器",
            pillText = state.videoPlayerEntries.getOrNull(state.videoPlayerIndex) ?: "默认",
            onClick = { showVideoPlayerDialog = true },
            shape = segmentedCardShape(7, 8),
        )

        SectionLabel("下载")
        SettingsSwitchRow(
            title = "下载高清图",
            summary = "保存图片时优先下载高分辨率版本",
            checked = state.downloadHighRes,
            onCheckedChange = { callbacks.onToggleBool("pref_download_high_res", it) },
            shape = segmentedCardShape(0, 4),
        )
        SettingsSwitchRow(
            title = "隐藏图库媒体",
            summary = "在下载目录创建 .nomedia 防止被系统相册扫描",
            checked = state.downloadNoMedia,
            onCheckedChange = { callbacks.onToggleBool("pref_download_nomedia", it) },
            shape = segmentedCardShape(1, 4),
        )
        SettingsRow(
            title = "下载路径",
            summary = state.downloadPathDisplay.ifEmpty { "点击选择保存目录" },
            onClick = callbacks::onDownloadPathClick,
            shape = segmentedCardShape(2, 4),
        )
        SettingsRow(
            title = "导入已下载图册",
            summary = "扫描下载目录并导入本地图册",
            onClick = { showImportDownloadDialog = true },
            shape = segmentedCardShape(3, 4),
        )

        SectionLabel("收藏夹")
        SettingsSwitchRow(
            title = "收藏自动按站点分类",
            summary = "收藏时自动归入站点所属分类的收藏夹；关闭后每次手动选择分组",
            checked = state.favouriteAutoClassify,
            onCheckedChange = { callbacks.onToggleBool("pref_favourite_auto_classify", it) },
            shape = segmentedCardShape(0, 3),
        )
        SettingsRow(
            title = "导出收藏夹",
            summary = "备份所有收藏分组与条目至下载目录",
            onClick = { showExportFavDialog = true },
            shape = segmentedCardShape(1, 3),
        )
        SettingsRow(
            title = "导入收藏夹",
            summary = "从下载目录读取并合并收藏夹备份",
            onClick = { showImportFavDialog = true },
            shape = segmentedCardShape(2, 3),
        )

        SectionLabel("缓存")
        SettingsRow(
            title = "缓存上限",
            pillText = "${state.cacheSizeMb} MB",
            onClick = { showCacheSizeDialog = true },
            shape = segmentedCardShape(0, 2),
        )
        SettingsRow(
            title = "清空图片缓存",
            pillText = state.cacheUsedLabel,
            destructive = true,
            onClick = { showCleanCacheDialog = true },
            shape = segmentedCardShape(1, 2),
        )

        SectionLabel("备份与恢复 · 远程")
        SettingsRow(
            title = "WebDAV",
            summary = state.webDavSummary,
            pillText = if (state.webDavUrl.isEmpty()) "绑定" else "已绑定",
            onClick = { showWebDavDialog = true },
            shape = segmentedCardShape(0, 3),
        )
        SettingsRow(
            title = "备份到 WebDAV",
            summary = "站点 / 收藏 / 订阅 / WARP / 偏好",
            onClick = callbacks::onWebDavBackup,
            shape = segmentedCardShape(1, 3),
        )
        SettingsRow(
            title = "从 WebDAV 恢复",
            summary = "按恢复策略合并或覆盖",
            onClick = { showWebDavRestoreDialog = true },
            shape = segmentedCardShape(2, 3),
        )
        SectionLabel("备份与恢复 · 本地")
        SettingsRow(
            title = "备份",
            summary = "导出到下载目录",
            onClick = { showBackupDialog = true },
            shape = segmentedCardShape(0, 2),
        )
        SettingsRow(
            title = "恢复",
            summary = "从下载目录恢复",
            onClick = { showRestoreDialog = true },
            shape = segmentedCardShape(1, 2),
        )
        SectionLabel("选项")
        SettingsRow(
            title = "恢复策略",
            pillText = if (state.restoreStrategyIndex == 1) "覆盖" else "兼容",
            onClick = { showStrategyDialog = true },
            shape = segmentedCardShape(0, 1),
        )

        SectionLabel("安全")
        SettingsRow(
            title = "应用解锁",
            pillText = state.lockSummary,
            onClick = callbacks::onOpenLockMethods,
            shape = segmentedCardShape(0, 1),
        )

        SectionLabel("诊断")
        SettingsRow(
            title = "发送日志",
            summary = "详细日志一键上传，含闪退记录，已脱敏",
            onClick = callbacks::onSendLog,
            shape = segmentedCardShape(0, 2),
        )
        SettingsSwitchRow(
            title = "出错时提示发送日志",
            summary = "加载一直失败或闪退后弹出提示",
            checked = state.errorPrompt,
            onCheckedChange = { callbacks.onToggleErrorPrompt(it) },
            shape = segmentedCardShape(1, 2),
        )

        SectionLabel("关于")
        SettingsRow(
            title = "检查更新",
            onClick = callbacks::onCheckUpdate,
            shape = segmentedCardShape(0, 4),
        )
        SettingsRow(
            title = "开源协议",
            onClick = callbacks::onOpenLicense,
            shape = segmentedCardShape(1, 4),
        )
        SettingsRow(
            title = "隐私政策",
            onClick = callbacks::onOpenPrivacy,
            shape = segmentedCardShape(2, 4),
        )
        SettingsRow(
            title = "关于 H-Viewer",
            onClick = callbacks::onOpenAbout,
            shape = segmentedCardShape(3, 4),
        )
    }

    if (showPreloadDialog) {
        NumberStepperSheetDialog(
            title = "预加载页数",
            unit = "页",
            current = state.preloadPages,
            min = 1,
            max = 10,
            step = 1,
            presets = listOf(1, 2, 4, 6, 10),
            onConfirm = callbacks::onPreloadPagesChange,
            onDismiss = { showPreloadDialog = false },
        )
    }
    if (showDirectionDialog && state.viewDirectionEntries.isNotEmpty()) {
        OptionSheetDialog(
            title = "阅读方向",
            entries = state.viewDirectionEntries,
            selectedIndex = state.viewDirectionIndex,
            onSelected = callbacks::onViewDirectionChange,
            onDismiss = { showDirectionDialog = false },
        )
    }
    if (showVideoPlayerDialog && state.videoPlayerEntries.isNotEmpty()) {
        OptionSheetDialog(
            title = "视频播放器",
            entries = state.videoPlayerEntries,
            selectedIndex = state.videoPlayerIndex,
            onSelected = callbacks::onVideoPlayerChange,
            onDismiss = { showVideoPlayerDialog = false },
        )
    }
    if (showCacheSizeDialog) {
        NumberStepperSheetDialog(
            title = "图片缓存上限",
            unit = "MB",
            current = state.cacheSizeMb.coerceAtLeast(50),
            min = 50,
            max = 600,
            step = 50,
            presets = listOf(100, 200, 300, 500),
            onConfirm = callbacks::onCacheSizeChange,
            onDismiss = { showCacheSizeDialog = false },
        )
    }
    if (showCleanCacheDialog) {
        ConfirmSheetDialog(
            title = "清空图片缓存",
            message = "清理本地磁盘图片缓存，近期浏览过的图片再次查看时将重新加载。",
            confirmText = "清空缓存",
            destructive = true,
            onConfirm = callbacks::onCleanCache,
            onDismiss = { showCleanCacheDialog = false },
        )
    }
    if (showBackupDialog) {
        ConfirmSheetDialog(
            title = "备份数据",
            message = "将当前站点规则、设置与历史记录备份到下载目录。",
            confirmText = "开始备份",
            onConfirm = callbacks::onBackup,
            onDismiss = { showBackupDialog = false },
        )
    }
    if (showRestoreDialog) {
        ConfirmSheetDialog(
            title = "恢复备份",
            message = "从备份中恢复站点与设置；如已存在同名站点则不会覆盖。",
            confirmText = "开始恢复",
            onConfirm = callbacks::onRestore,
            onDismiss = { showRestoreDialog = false },
        )
    }
    if (showImportDownloadDialog) {
        ConfirmSheetDialog(
            title = "导入已下载图册",
            message = "将扫描当前指定的下载目录并导入本地已下载的图册。",
            confirmText = "开始扫描",
            onConfirm = callbacks::onDownloadImport,
            onDismiss = { showImportDownloadDialog = false },
        )
    }
    if (showExportFavDialog) {
        ConfirmSheetDialog(
            title = "导出收藏夹",
            message = "将所有收藏夹分组与条目导出至当前指定的下载目录。",
            confirmText = "导出",
            onConfirm = callbacks::onFavouriteExport,
            onDismiss = { showExportFavDialog = false },
        )
    }
    if (showImportFavDialog) {
        ConfirmSheetDialog(
            title = "导入收藏夹",
            message = "将从当前指定的下载目录读取收藏夹备份并合并到现有收藏。",
            confirmText = "导入",
            onConfirm = callbacks::onFavouriteImport,
            onDismiss = { showImportFavDialog = false },
        )
    }

    if (showStrategyDialog) {
        OptionSheetDialog(
            title = "恢复策略",
            entries = listOf("兼容（合并，同名不覆盖）", "覆盖（清空后恢复）"),
            selectedIndex = state.restoreStrategyIndex,
            onSelected = callbacks::onRestoreStrategyChange,
            onDismiss = { showStrategyDialog = false },
        )
    }
    if (showWebDavRestoreDialog) {
        ConfirmSheetDialog(
            title = "从 WebDAV 恢复",
            message = "将从 WebDAV 下载备份并按恢复策略恢复站点、收藏、订阅与设置。",
            confirmText = "开始恢复",
            onConfirm = callbacks::onWebDavRestore,
            onDismiss = { showWebDavRestoreDialog = false },
        )
    }
    if (showWebDavDialog) {
        var url by remember { mutableStateOf(state.webDavUrl) }
        var user by remember { mutableStateOf(state.webDavUser) }
        var pass by remember { mutableStateOf("") }
        FloatingSheetDialog(title = "WebDAV 配置", onDismiss = { showWebDavDialog = false }) {
            OutlinedTextField(
                value = url, onValueChange = { url = it },
                label = { androidx.compose.material3.Text("地址") },
                placeholder = { androidx.compose.material3.Text("https://dav.example.com/dav/") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = user, onValueChange = { user = it },
                label = { androidx.compose.material3.Text("账号") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = pass, onValueChange = { pass = it },
                label = { androidx.compose.material3.Text("密码") },
                placeholder = if (state.webDavUrl.isNotEmpty()) {
                    { androidx.compose.material3.Text("留空则保留原密码") }
                } else null,
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                visualTransformation = PasswordVisualTransformation(),
            )
            SheetFooterButtons(
                confirmText = "绑定",
                onCancel = { showWebDavDialog = false },
                onConfirm = {
                    val trimmed = url.trim()
                    callbacks.onWebDavConfig(trimmed, user.trim(), pass)
                    if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                        showWebDavDialog = false
                    }
                },
            )
        }
    }
}
