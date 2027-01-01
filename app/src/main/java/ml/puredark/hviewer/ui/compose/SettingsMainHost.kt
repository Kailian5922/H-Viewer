package ml.puredark.hviewer.ui.compose

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.util.Pair
import androidx.documentfile.provider.DocumentFile
import coil3.SingletonImageLoader
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import ml.puredark.hviewer.R
import ml.puredark.hviewer.beans.CollectionGroup
import ml.puredark.hviewer.beans.LocalCollection
import ml.puredark.hviewer.configs.Names
import ml.puredark.hviewer.dataholders.FavouriteHolder
import ml.puredark.hviewer.download.DownloadManager
import ml.puredark.hviewer.http.CoilSetup
import ml.puredark.hviewer.helpers.AppLog
import ml.puredark.hviewer.helpers.DataBackup
import ml.puredark.hviewer.helpers.DataRestore
import ml.puredark.hviewer.helpers.FileHelper
import ml.puredark.hviewer.helpers.WebDavBackup
import ml.puredark.hviewer.ui.activities.BaseActivity
import ml.puredark.hviewer.ui.activities.LicenseActivity
import ml.puredark.hviewer.ui.activities.PrivacyActivity
import ml.puredark.hviewer.ui.compose.screens.SettingsMainCallbacks
import ml.puredark.hviewer.ui.compose.screens.SettingsMainScreen
import ml.puredark.hviewer.ui.compose.screens.SettingsMainUiState
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme
import ml.puredark.hviewer.ui.fragments.LockMethodFragment
import ml.puredark.hviewer.ui.fragments.SettingFragment
import ml.puredark.hviewer.utils.SharedPreferencesUtil
import ml.puredark.hviewer.vless.VlessManager
import ml.puredark.hviewer.warp.WarpManager

/**
 * Pure Compose host for SettingFragment's main settings list + swipeable WARP/VLESS hero card.
 */
object SettingsMainHost {

    class Controller(private val activity: BaseActivity) {
        val uiState = mutableStateOf(SettingsMainUiState())
        private val prefs = activity.getSharedPreferences(SharedPreferencesUtil.FILE_NAME, Context.MODE_PRIVATE)
        private val vlessPrefs = activity.getSharedPreferences("vless_nodes", Context.MODE_PRIVATE)
        private val webDavPrefs = activity.getSharedPreferences("webdav_backup", Context.MODE_PRIVATE)
        private val directionEntries = activity.resources.getStringArray(R.array.settings_view_direction_option).toList()
        private val directionValues = activity.resources.getStringArray(R.array.settings_view_direction_values).toList()
        private val playerEntries = activity.resources.getStringArray(R.array.settings_view_video_player_option).toList()
        private val playerValues = activity.resources.getStringArray(R.array.settings_view_video_player_values).toList()
        private var currentHeroPage = if (ml.puredark.hviewer.BuildConfig.HAS_PROXY
            && VlessManager.get(activity).isEnabledPref) 1 else 0
        private val ioExecutor: ExecutorService = Executors.newSingleThreadExecutor()

        @Volatile private var frescoCacheBytes = -1L
        @Volatile private var coilCacheBytes = -1L
        @Volatile private var cachedDownloadPath: String? = null
        @Volatile private var storageMeasureRunning = false
        @Volatile private var ioBusy = false
        @Volatile private var destroyed = false

        private fun isAlive(): Boolean =
            !destroyed && !activity.isFinishing && !activity.isDestroyed

        private fun postUi(block: () -> Unit) {
            if (destroyed) return
            activity.runOnUiThread {
                if (isAlive()) block()
            }
        }

        private fun cacheUsedLabel(): String {
            val legacy = frescoCacheBytes.coerceAtLeast(0L)
            val coil = coilCacheBytes.coerceAtLeast(0L)
            return String.format("%.2f MB", (coil + legacy).toFloat() / (1024f * 1024f))
        }

        private fun measureStorageAsync(forcePath: Boolean = false) {
            if (destroyed || (storageMeasureRunning && !forcePath)) return
            storageMeasureRunning = true
            try {
                ioExecutor.execute {
                    var legacyTotal = 0L
                    try {
                        val base = CoilSetup.getDiskCacheDir(activity)
                        for (name in listOf("ImagePipelineCacheDefault", "ImagePipelineCacheSmall")) {
                            val dir = File(base, name)
                            if (dir.isDirectory) {
                                dir.walkTopDown().forEach { if (it.isFile) legacyTotal += it.length() }
                            }
                        }
                    } catch (_: Throwable) {}
                    val coilTotal = try {
                        SingletonImageLoader.get(activity).diskCache?.size?.coerceAtLeast(0L) ?: 0L
                    } catch (_: Throwable) { 0L }
                    val dlPath = try {
                        DownloadManager.getDownloadPath()?.let { Uri.decode(it) } ?: ""
                    } catch (_: Throwable) { "" }
                    frescoCacheBytes = legacyTotal
                    coilCacheBytes = coilTotal
                    cachedDownloadPath = dlPath
                    storageMeasureRunning = false
                    postUi {
                        val label = cacheUsedLabel()
                        val cur = uiState.value
                        if (cur.cacheUsedLabel != label || cur.downloadPathDisplay != dlPath) {
                            uiState.value = cur.copy(
                                cacheUsedLabel = label,
                                downloadPathDisplay = dlPath,
                            )
                        }
                    }
                }
            } catch (_: Throwable) {
                storageMeasureRunning = false
            }
        }

        fun destroy() {
            destroyed = true
            ioExecutor.shutdownNow()
        }

        @JvmOverloads
        fun refresh(recheckStorage: Boolean = false) {
            if (destroyed) return
            val warpEnabled: Boolean
            val warpStatus: String
            val vlessEnabled: Boolean
            val vlessStatus: String
            if (ml.puredark.hviewer.BuildConfig.HAS_PROXY) {
                val warp = WarpManager.get(activity)
                val vless = VlessManager.get(activity)
                if (vless.isEnabledPref) currentHeroPage = 1
                else if (warp.isEnabledPref) currentHeroPage = 0

                warpEnabled = warp.isEnabledPref
                warpStatus = when (warp.state) {
                    WarpManager.State.ON -> {
                        val ep = warp.connectedEndpoint?.takeIf { it.isNotEmpty() } ?: warp.bestEndpoint
                        val rtt = if (warp.connectedRttMs >= 0) warp.connectedRttMs else warp.bestRttMs
                        if (!ep.isNullOrEmpty()) {
                            val host = ep.substringBefore(':')
                            "已连接 · $host" + if (rtt >= 0) " · ${rtt}ms" else ""
                        } else "已连接 · 点按管理节点"
                    }
                    WarpManager.State.STARTING -> warp.detail ?: "正在连接..."
                    else -> if (warp.detail == "未开启" || warp.detail.isNullOrEmpty()) {
                        "未开启 · 点按管理节点与账号"
                    } else warp.detail
                }
                vlessEnabled = vless.isEnabledPref
                vlessStatus = if (vless.state == VlessManager.State.OFF) {
                    "未开启 · 点按管理节点与订阅"
                } else vless.detail ?: "正在运行"
            } else {
                warpEnabled = false
                warpStatus = ""
                vlessEnabled = false
                vlessStatus = ""
            }

            val dirVal = prefs.getString(SettingFragment.KEY_PREF_VIEW_DIRECTION, directionValues.firstOrNull() ?: "0")
            val dirIdx = directionValues.indexOf(dirVal).coerceAtLeast(0)

            val playerVal = prefs.getString(SettingFragment.KEY_PREF_VIEW_VIDEO_PLAYER, playerValues.firstOrNull() ?: "0")
            val playerIdx = playerValues.indexOf(playerVal).coerceAtLeast(0)

            if (recheckStorage || frescoCacheBytes < 0L || coilCacheBytes < 0L || cachedDownloadPath == null) {
                measureStorageAsync(forcePath = recheckStorage)
            }
            val cacheUsed = cacheUsedLabel()
            val dlPath = cachedDownloadPath ?: uiState.value.downloadPathDisplay

            val lockSummary = when (LockMethodFragment.getCurrentLockMethod(activity)) {
                LockMethodFragment.METHOD_PATTERN -> "图案"
                LockMethodFragment.METHOD_PIN -> "数字密码"
                LockMethodFragment.METHOD_FINGERPRINT -> "指纹"
                else -> "未设置"
            }

            uiState.value = SettingsMainUiState(
                heroPage = currentHeroPage,
                warpEnabled = warpEnabled,
                warpStatus = warpStatus,
                vlessEnabled = vlessEnabled,
                vlessStatus = vlessStatus,
                rememberLastSite = prefs.getBoolean(SettingFragment.KEY_PRER_VIEW_REMLASTSITE, false),
                viewHighRes = prefs.getBoolean(SettingFragment.KEY_PREF_VIEW_HIGH_RES, false),
                preloadPages = prefs.getInt(SettingFragment.KEY_PREF_VIEW_PRELOAD_PAGES, 2),
                viewDirectionIndex = dirIdx,
                viewDirectionEntries = directionEntries,
                volumeFlick = prefs.getBoolean(SettingFragment.KEY_PREF_VIEW_VOLUME_FLICK, true),
                onePicGallery = prefs.getBoolean(SettingFragment.KEY_PREF_VIEW_ONE_PIC_GALLERY, false),
                oneHandMode = prefs.getBoolean(SettingFragment.KEY_PREF_VIEW_ONE_HAND, false),
                videoPlayerIndex = playerIdx,
                videoPlayerEntries = playerEntries,
                downloadHighRes = prefs.getBoolean(SettingFragment.KEY_PREF_DOWNLOAD_HIGH_RES, true),
                downloadNoMedia = prefs.getBoolean(SettingFragment.KEY_PREF_DOWNLOAD_NOMEDIA, true),
                downloadPathDisplay = dlPath,
                cacheSizeMb = prefs.getInt(SettingFragment.KEY_PREF_CACHE_SIZE, 300),
                cacheUsedLabel = cacheUsed,
                lockSummary = lockSummary,
                webDavSummary = webDavPrefs.getString("url", "")?.takeIf { it.isNotEmpty() }
                    ?: "请绑定 WebDAV",
                webDavUrl = webDavPrefs.getString("url", "") ?: "",
                webDavUser = webDavPrefs.getString("user", "") ?: "",
                restoreStrategyIndex = webDavPrefs.getInt("strategy", 0),
                errorPrompt = !ml.puredark.hviewer.helpers.AppLog.isErrorPromptMuted(activity),
                favouriteAutoClassify = prefs.getBoolean(
                    SettingFragment.KEY_PREF_FAVOURITE_AUTO_CLASSIFY, true),
            )
        }

        private fun runIoTask(startToast: String? = null, block: () -> Unit) {
            if (destroyed) return
            if (ioBusy) {
                Toast.makeText(activity, "已有任务正在执行，请稍候…", Toast.LENGTH_SHORT).show()
                return
            }
            ioBusy = true
            if (!startToast.isNullOrEmpty()) {
                Toast.makeText(activity, startToast, Toast.LENGTH_SHORT).show()
            }
            try {
                ioExecutor.execute {
                    try {
                        block()
                    } finally {
                        ioBusy = false
                    }
                }
            } catch (_: Throwable) {
                ioBusy = false
            }
        }

        fun createView(
            onWarpDialog: Runnable,
            onVlessDialog: Runnable,
            onChooseDownloadPath: Runnable,
            onImportDownload: Runnable,
            onCheckUpdate: Runnable,
            onOpenLockMethods: Runnable,
            onOpenAbout: Runnable,
        ): ComposeView {
            refresh(recheckStorage = true)
            return ComposeView(activity).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    HViewerTheme {
                        SettingsMainScreen(
                            state = uiState.value,
                            callbacks = object : SettingsMainCallbacks {
                                override fun onHeroPageChanged(page: Int) {
                                    currentHeroPage = page
                                }

                                override fun onWarpCardClick() = onWarpDialog.run()

                                override fun onWarpToggle(enable: Boolean) {
                                    if (enable) {
                                        VlessManager.get(activity).setEnabled(false)
                                        vlessPrefs.edit().putString(VlessManager.KEY_MODE, "warp").apply()
                                    }
                                    WarpManager.get(activity).setEnabled(enable)
                                    refresh()
                                }

                                override fun onVlessCardClick() = onVlessDialog.run()

                                override fun onVlessToggle(enable: Boolean) {
                                    if (enable) {
                                        WarpManager.get(activity).setEnabled(false)
                                        vlessPrefs.edit().putString(VlessManager.KEY_MODE, "vless").apply()
                                    }
                                    VlessManager.get(activity).setEnabled(enable)
                                    refresh()
                                }

                                override fun onToggleBool(key: String, value: Boolean) {
                                    prefs.edit().putBoolean(key, value).apply()
                                    refresh()
                                }

                                override fun onPreloadPagesChange(pages: Int) {
                                    prefs.edit().putInt(SettingFragment.KEY_PREF_VIEW_PRELOAD_PAGES, pages).apply()
                                    refresh()
                                }

                                override fun onViewDirectionChange(index: Int) {
                                    directionValues.getOrNull(index)?.let {
                                        prefs.edit().putString(SettingFragment.KEY_PREF_VIEW_DIRECTION, it).apply()
                                    }
                                    refresh()
                                }

                                override fun onVideoPlayerChange(index: Int) {
                                    playerValues.getOrNull(index)?.let {
                                        prefs.edit().putString(SettingFragment.KEY_PREF_VIEW_VIDEO_PLAYER, it).apply()
                                    }
                                    refresh()
                                }

                                override fun onDownloadPathClick() = onChooseDownloadPath.run()
                                override fun onDownloadImport() = onImportDownload.run()

                                override fun onFavouriteExport() {
                                    runIoTask("正在导出收藏夹…") {
                                        val msg = try {
                                            val file: DocumentFile? = FileHelper.createFileIfNotExist(
                                                Names.favouritesname, DownloadManager.getDownloadPath(), Names.backupdirname
                                            )
                                            if (file != null) {
                                                val holder = FavouriteHolder(activity)
                                                val ok = try {
                                                    FileHelper.writeString(Gson().toJson(holder.favourites), file)
                                                } finally {
                                                    holder.onDestroy()
                                                }
                                                if (ok) "导出收藏夹成功" else {
                                                    AppLog.append("favourite", "export failed: write returned false")
                                                    "写入收藏夹备份失败"
                                                }
                                            } else {
                                                AppLog.append("favourite", "export failed: cannot create backup file")
                                                "创建文件失败，请检查下载目录"
                                            }
                                        } catch (e: Exception) {
                                            AppLog.append("favourite", "export failed " +
                                                e.javaClass.simpleName + ": " + e.message)
                                            "导出收藏夹失败"
                                        }
                                        postUi { Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show() }
                                    }
                                }

                                override fun onFavouriteImport() {
                                    runIoTask("正在导入收藏夹…") {
                                        val msg = try {
                                            val json = FileHelper.readString(
                                                Names.favouritesname, DownloadManager.getDownloadPath(), Names.backupdirname
                                            )
                                            if (json.isNullOrEmpty()) {
                                                AppLog.append("favourite", "import failed: backup file missing/empty")
                                                "未在下载目录中找到收藏夹备份"
                                            } else {
                                                val type = object : TypeToken<ArrayList<Pair<CollectionGroup?, ArrayList<LocalCollection?>?>>>() {}.type
                                                val favGroups: List<Pair<CollectionGroup?, List<LocalCollection?>?>?>? = Gson().fromJson(json, type)
                                                if (favGroups == null) {
                                                    AppLog.append("favourite", "import failed: parsed null len=" + json.length)
                                                    "收藏夹备份内容为空"
                                                } else {
                                                    val holder = FavouriteHolder(activity)
                                                    try {
                                                        for (pair in favGroups) {
                                                            val srcGroup = pair?.first ?: continue
                                                            var group = holder.getGroupByTitle(srcGroup.title)
                                                            if (group == null) {
                                                                group = srcGroup
                                                                group.gid = holder.addFavGroup(group)
                                                            }
                                                            val list = pair.second ?: continue
                                                            for (col in list) {
                                                                if (col == null) continue
                                                                col.gid = group.gid
                                                                holder.addFavourite(col)
                                                            }
                                                        }
                                                    } finally {
                                                        holder.onDestroy()
                                                    }
                                                    "导入收藏夹成功"
                                                }
                                            }
                                        } catch (e: Exception) {
                                            AppLog.append("favourite", "import failed " +
                                                e.javaClass.simpleName + ": " + e.message)
                                            "导入收藏夹失败"
                                        }
                                        postUi { Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show() }
                                    }
                                }

                                override fun onCacheSizeChange(mb: Int) {
                                    prefs.edit().putInt(SettingFragment.KEY_PREF_CACHE_SIZE, mb).apply()
                                    refresh()
                                }

                                override fun onCleanCache() {
                                    runIoTask {
                                        try {
                                            val loader = SingletonImageLoader.get(activity)
                                            loader.diskCache?.clear()
                                            loader.memoryCache?.clear()
                                        } catch (_: Throwable) {}
                                        try {
                                            val base = CoilSetup.getDiskCacheDir(activity)
                                            for (name in listOf("ImagePipelineCacheDefault", "ImagePipelineCacheSmall")) {
                                                val dir = File(base, name)
                                                if (dir.isDirectory) {
                                                    dir.deleteRecursively()
                                                }
                                            }
                                        } catch (_: Throwable) {}
                                        frescoCacheBytes = -1L
                                        coilCacheBytes = -1L
                                        postUi {
                                            Toast.makeText(activity, "缓存清理成功", Toast.LENGTH_SHORT).show()
                                            refresh(recheckStorage = true)
                                        }
                                    }
                                }

                                override fun onBackup() {
                                    runIoTask("正在备份…") {
                                        val msg = DataBackup().DoBackup()
                                        postUi { Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show() }
                                    }
                                }

                                override fun onRestore() {
                                    runIoTask("正在恢复备份…") {
                                        val msg = DataRestore().DoRestore()
                                        postUi {
                                            Toast.makeText(activity, msg, Toast.LENGTH_LONG).show()
                                            if (msg.contains("还原成功")) {
                                                activity.setResult(Activity.RESULT_OK, Intent())
                                                activity.finish()
                                            } else {
                                                refresh(recheckStorage = true)
                                            }
                                        }
                                    }
                                }

                                override fun onWebDavConfig(url: String, user: String, pass: String) {
                                    val trimmedUrl = url.trim()
                                    if (trimmedUrl.isEmpty()) {
                                        Toast.makeText(activity, "请输入 WebDAV 地址", Toast.LENGTH_SHORT).show()
                                        return
                                    }
                                    if (!trimmedUrl.startsWith("http://") && !trimmedUrl.startsWith("https://")) {
                                        Toast.makeText(activity, "WebDAV 地址需以 http:// 或 https:// 开头", Toast.LENGTH_SHORT).show()
                                        return
                                    }
                                    val e = webDavPrefs.edit().putString("url", trimmedUrl).putString("user", user.trim())
                                    if (pass.isNotEmpty()) e.putString("pass", pass)
                                    e.apply()
                                    Toast.makeText(activity, "WebDAV 已绑定", Toast.LENGTH_SHORT).show()
                                    refresh()
                                }

                                override fun onWebDavBackup() {
                                    val url = webDavPrefs.getString("url", "") ?: ""
                                    if (url.isEmpty()) {
                                        Toast.makeText(activity, "请先绑定 WebDAV", Toast.LENGTH_SHORT).show()
                                        return
                                    }
                                    val user = webDavPrefs.getString("user", "") ?: ""
                                    val pass = webDavPrefs.getString("pass", "") ?: ""
                                    runIoTask("正在备份到 WebDAV…") {
                                        val msg = WebDavBackup.upload(url, user, pass)
                                        postUi { Toast.makeText(activity, msg, Toast.LENGTH_LONG).show() }
                                    }
                                }

                                override fun onWebDavRestore() {
                                    val url = webDavPrefs.getString("url", "") ?: ""
                                    if (url.isEmpty()) {
                                        Toast.makeText(activity, "请先绑定 WebDAV", Toast.LENGTH_SHORT).show()
                                        return
                                    }
                                    val user = webDavPrefs.getString("user", "") ?: ""
                                    val pass = webDavPrefs.getString("pass", "") ?: ""
                                    val overwrite = webDavPrefs.getInt("strategy", 0) == 1
                                    runIoTask("正在从 WebDAV 恢复…") {
                                        val msg = WebDavBackup.downloadAndRestore(url, user, pass, overwrite)
                                        postUi {
                                            Toast.makeText(activity, msg, Toast.LENGTH_LONG).show()
                                            if (msg.startsWith("恢复成功")) {
                                                activity.setResult(Activity.RESULT_OK, Intent())
                                                activity.finish()
                                            }
                                        }
                                    }
                                }

                                override fun onRestoreStrategyChange(index: Int) {
                                    webDavPrefs.edit().putInt("strategy", index).apply()
                                    refresh()
                                }

                                override fun onOpenLockMethods() = onOpenLockMethods.run()
                                override fun onCheckUpdate() = onCheckUpdate.run()

                                override fun onOpenLicense() {
                                    activity.startActivity(Intent(activity, LicenseActivity::class.java))
                                }

                                override fun onOpenPrivacy() {
                                    activity.startActivity(Intent(activity, PrivacyActivity::class.java))
                                }

                                override fun onOpenAbout() = onOpenAbout.run()

                                override fun onSendLog() {
                                    ml.puredark.hviewer.helpers.AppLog.upload(activity, null)
                                }

                                override fun onToggleErrorPrompt(enabled: Boolean) {
                                    ml.puredark.hviewer.helpers.AppLog
                                        .setErrorPromptMuted(activity, !enabled)
                                    refresh()
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
