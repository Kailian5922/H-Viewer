package ml.puredark.hviewer.ui.compose

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.facebook.common.util.ByteConstants
import com.facebook.drawee.backends.pipeline.Fresco
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import androidx.core.util.Pair
import androidx.documentfile.provider.DocumentFile
import ml.puredark.hviewer.R
import ml.puredark.hviewer.beans.CollectionGroup
import ml.puredark.hviewer.beans.LocalCollection
import ml.puredark.hviewer.configs.Names
import ml.puredark.hviewer.dataholders.FavouriteHolder
import ml.puredark.hviewer.download.DownloadManager
import ml.puredark.hviewer.helpers.DataBackup
import ml.puredark.hviewer.helpers.DataRestore
import ml.puredark.hviewer.helpers.WebDavBackup
import ml.puredark.hviewer.helpers.FileHelper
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
        private val webDavPrefs = activity.getSharedPreferences("webdav_backup", Context.MODE_PRIVATE)
        private val directionEntries = activity.resources.getStringArray(R.array.settings_view_direction_option).toList()
        private val directionValues = activity.resources.getStringArray(R.array.settings_view_direction_values).toList()
        private val playerEntries = activity.resources.getStringArray(R.array.settings_view_video_player_option).toList()
        private val playerValues = activity.resources.getStringArray(R.array.settings_view_video_player_values).toList()
        private var currentHeroPage = if (VlessManager.get(activity).isEnabledPref) 1 else 0

        fun refresh() {
            val warp = WarpManager.get(activity)
            val vless = VlessManager.get(activity)
            if (vless.isEnabledPref) currentHeroPage = 1
            else if (warp.isEnabledPref) currentHeroPage = 0

            val warpStatus = when (warp.state) {
                WarpManager.State.ON -> {
                    val ep = warp.bestEndpoint
                    val rtt = warp.bestRttMs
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

            val vlessStatus = if (vless.state == VlessManager.State.OFF) {
                "未开启 · 点按管理节点与订阅"
            } else vless.detail ?: "正在运行"

            val dirVal = prefs.getString(SettingFragment.KEY_PREF_VIEW_DIRECTION, directionValues.firstOrNull() ?: "0")
            val dirIdx = directionValues.indexOf(dirVal).coerceAtLeast(0)

            val playerVal = prefs.getString(SettingFragment.KEY_PREF_VIEW_VIDEO_PLAYER, playerValues.firstOrNull() ?: "0")
            val playerIdx = playerValues.indexOf(playerVal).coerceAtLeast(0)

            // Fresco returns -1 when cache size is not yet known; clamp so
            // the label never shows "-0.00 MB".
            val cacheBytes = try {
                Fresco.getImagePipelineFactory().mainFileCache.size.coerceAtLeast(0L)
            } catch (_: Throwable) { 0L }
            val cacheUsed = String.format("%.2f MB", cacheBytes.toFloat() / ByteConstants.MB)

            val lockSummary = when (LockMethodFragment.getCurrentLockMethod(activity)) {
                LockMethodFragment.METHOD_PATTERN -> "图案"
                LockMethodFragment.METHOD_PIN -> "数字密码"
                LockMethodFragment.METHOD_FINGERPRINT -> "指纹"
                else -> "未设置"
            }

            val proxyEnabled = prefs.getBoolean(SettingFragment.KEY_PREF_PROXY_ENABLED, false)
            val proxyServer = prefs.getString(SettingFragment.KEY_PREF_PROXY_SERVER, "") ?: ""
            val proxySummary = if (!proxyEnabled) "未启用" else proxyServer.ifEmpty { "已启用" }

            uiState.value = SettingsMainUiState(
                heroPage = currentHeroPage,
                warpEnabled = warp.isEnabledPref,
                warpStatus = warpStatus,
                vlessEnabled = vless.isEnabledPref,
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
                downloadPathDisplay = DownloadManager.getDownloadPath()?.let { Uri.decode(it) } ?: "",
                cacheSizeMb = prefs.getInt(SettingFragment.KEY_PREF_CACHE_SIZE, 300),
                cacheUsedLabel = cacheUsed,
                lockSummary = lockSummary,
                proxySummary = proxySummary,
                webDavSummary = webDavPrefs.getString("url", "")?.takeIf { it.isNotEmpty() }
                    ?: "请绑定 WebDAV",
                webDavUrl = webDavPrefs.getString("url", "") ?: "",
                webDavUser = webDavPrefs.getString("user", "") ?: "",
                restoreStrategyIndex = webDavPrefs.getInt("strategy", 0),
            )
        }

        fun createView(
            onWarpDialog: Runnable,
            onVlessDialog: Runnable,
            onChooseDownloadPath: Runnable,
            onImportDownload: Runnable,
            onCheckUpdate: Runnable,
            onOpenProxy: Runnable,
            onOpenLockMethods: Runnable,
            onOpenAbout: Runnable,
        ): ComposeView {
            refresh()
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
                                        prefs.edit().putString(VlessManager.KEY_MODE, "warp").apply()
                                    }
                                    WarpManager.get(activity).setEnabled(enable)
                                    refresh()
                                }

                                override fun onVlessCardClick() = onVlessDialog.run()

                                override fun onVlessToggle(enable: Boolean) {
                                    if (enable) {
                                        WarpManager.get(activity).setEnabled(false)
                                        prefs.edit().putString(VlessManager.KEY_MODE, "vless").apply()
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
                                    val file: DocumentFile? = FileHelper.createFileIfNotExist(
                                        Names.favouritesname, DownloadManager.getDownloadPath(), Names.backupdirname
                                    )
                                    if (file != null) {
                                        val holder = FavouriteHolder(activity)
                                        FileHelper.writeString(Gson().toJson(holder.favourites), file)
                                        holder.onDestroy()
                                        Toast.makeText(activity, "导出收藏夹成功", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(activity, "创建文件失败，请检查下载目录", Toast.LENGTH_SHORT).show()
                                    }
                                }

                                override fun onFavouriteImport() {
                                    val json = FileHelper.readString(
                                        Names.favouritesname, DownloadManager.getDownloadPath(), Names.backupdirname
                                    )
                                    if (json == null) {
                                        Toast.makeText(activity, "未在下载目录中找到收藏夹备份", Toast.LENGTH_SHORT).show()
                                    } else {
                                        try {
                                            val type = object : TypeToken<ArrayList<Pair<CollectionGroup, ArrayList<LocalCollection>>>>() {}.type
                                            val favGroups: List<Pair<CollectionGroup, List<LocalCollection>>> = Gson().fromJson(json, type)
                                            val holder = FavouriteHolder(activity)
                                            for (pair in favGroups) {
                                                var group = holder.getGroupByTitle(pair.first.title)
                                                if (group == null) {
                                                    group = pair.first
                                                    group.gid = holder.addFavGroup(group)
                                                }
                                                for (col in pair.second) {
                                                    col.gid = group.gid
                                                    holder.addFavourite(col)
                                                }
                                            }
                                            holder.onDestroy()
                                            Toast.makeText(activity, "导入收藏夹成功", Toast.LENGTH_SHORT).show()
                                        } catch (e: Exception) {
                                            Toast.makeText(activity, "导入收藏夹失败", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }

                                override fun onCacheSizeChange(mb: Int) {
                                    prefs.edit().putInt(SettingFragment.KEY_PREF_CACHE_SIZE, mb).apply()
                                    refresh()
                                }

                                override fun onCleanCache() {
                                    try {
                                        Fresco.getImagePipeline().clearDiskCaches()
                                    } catch (_: Throwable) {}
                                    Toast.makeText(activity, "缓存清理成功", Toast.LENGTH_SHORT).show()
                                    refresh()
                                }

                                override fun onOpenProxy() = onOpenProxy.run()

                                override fun onBackup() {
                                    val msg = DataBackup().DoBackup()
                                    Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
                                }

                                override fun onRestore() {
                                    val msg = DataRestore().DoRestore()
                                    activity.setResult(Activity.RESULT_OK, Intent())
                                    Toast.makeText(activity, msg, Toast.LENGTH_LONG).show()
                                    activity.finish()
                                }

                                override fun onWebDavConfig(url: String, user: String, pass: String) {
                                    val e = webDavPrefs.edit().putString("url", url).putString("user", user)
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
                                    Toast.makeText(activity, "正在备份到 WebDAV…", Toast.LENGTH_SHORT).show()
                                    Thread {
                                        val msg = WebDavBackup.upload(
                                            url,
                                            webDavPrefs.getString("user", "") ?: "",
                                            webDavPrefs.getString("pass", "") ?: "",
                                        )
                                        activity.runOnUiThread {
                                            Toast.makeText(activity, msg, Toast.LENGTH_LONG).show()
                                        }
                                    }.start()
                                }

                                override fun onWebDavRestore() {
                                    val url = webDavPrefs.getString("url", "") ?: ""
                                    if (url.isEmpty()) {
                                        Toast.makeText(activity, "请先绑定 WebDAV", Toast.LENGTH_SHORT).show()
                                        return
                                    }
                                    Toast.makeText(activity, "正在从 WebDAV 恢复…", Toast.LENGTH_SHORT).show()
                                    Thread {
                                        val msg = WebDavBackup.downloadAndRestore(
                                            url,
                                            webDavPrefs.getString("user", "") ?: "",
                                            webDavPrefs.getString("pass", "") ?: "",
                                            webDavPrefs.getInt("strategy", 0) == 1,
                                        )
                                        activity.runOnUiThread {
                                            Toast.makeText(activity, msg, Toast.LENGTH_LONG).show()
                                            if (msg == "恢复成功") {
                                                activity.setResult(Activity.RESULT_OK, Intent())
                                                activity.finish()
                                            }
                                        }
                                    }.start()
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
                            },
                        )
                    }
                }
            }
        }
    }
}
