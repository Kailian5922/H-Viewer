package ml.puredark.hviewer.ui.compose

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.TextUtils
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import ml.puredark.hviewer.HViewerApplication
import ml.puredark.hviewer.ui.activities.SetPatternActivity
import ml.puredark.hviewer.ui.activities.SetPinActivity
import ml.puredark.hviewer.ui.compose.screens.AboutScreen
import ml.puredark.hviewer.ui.compose.screens.LockMethodSettingsScreen
import ml.puredark.hviewer.ui.compose.screens.ProxySettingsScreen
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme
import ml.puredark.hviewer.ui.fragments.LockMethodFragment
import ml.puredark.hviewer.ui.fragments.SettingFragment
import ml.puredark.hviewer.utils.BiometricAuthHelper
import ml.puredark.hviewer.utils.PatternLockUtils
import ml.puredark.hviewer.utils.SharedPreferencesUtil

/**
 * Factory creating ComposeViews for the Settings sub-fragments (Proxy, Lock Methods, About).
 */
object SettingsSubHost {

    @JvmStatic
    fun createProxyView(activity: Activity): ComposeView {
        val prefs = activity.getSharedPreferences(SharedPreferencesUtil.FILE_NAME, Context.MODE_PRIVATE)
        return ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                var enabled by remember { mutableStateOf(prefs.getBoolean(SettingFragment.KEY_PREF_PROXY_ENABLED, false)) }
                var req by remember { mutableStateOf(prefs.getBoolean(SettingFragment.KEY_PREF_PROXY_REQUEST, true)) }
                var pic by remember { mutableStateOf(prefs.getBoolean(SettingFragment.KEY_PREF_PROXY_PICTURE, false)) }
                var server by remember { mutableStateOf(prefs.getString(SettingFragment.KEY_PREF_PROXY_SERVER, "") ?: "") }
                HViewerTheme {
                    ProxySettingsScreen(
                        proxyEnabled = enabled,
                        proxyRequest = req,
                        proxyPicture = pic,
                        proxyServer = server,
                        onProxyEnabledChange = {
                            enabled = it
                            prefs.edit().putBoolean(SettingFragment.KEY_PREF_PROXY_ENABLED, it).apply()
                        },
                        onProxyRequestChange = {
                            req = it
                            prefs.edit().putBoolean(SettingFragment.KEY_PREF_PROXY_REQUEST, it).apply()
                        },
                        onProxyPictureChange = {
                            pic = it
                            prefs.edit().putBoolean(SettingFragment.KEY_PREF_PROXY_PICTURE, it).apply()
                        },
                        onProxyServerChange = {
                            server = it
                            prefs.edit().putString(SettingFragment.KEY_PREF_PROXY_SERVER, it).apply()
                        },
                        onBack = { activity.onBackPressed() },
                    )
                }
            }
        }
    }

    @JvmStatic
    fun createLockMethodsView(activity: Activity): ComposeView {
        return ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                var hasPattern by remember { mutableStateOf(PatternLockUtils.hasPattern(activity)) }
                var hasPin by remember {
                    val p = SharedPreferencesUtil.getData(activity, LockMethodFragment.KEY_PREF_PIN_LOCK, "") as? String
                    mutableStateOf(!TextUtils.isEmpty(p))
                }
                var fpEnabled by remember { mutableStateOf(LockMethodFragment.isFingerprintEnabled(activity)) }

                fun refresh() {
                    hasPattern = PatternLockUtils.hasPattern(activity)
                    val p = SharedPreferencesUtil.getData(activity, LockMethodFragment.KEY_PREF_PIN_LOCK, "") as? String
                    hasPin = !TextUtils.isEmpty(p)
                    fpEnabled = LockMethodFragment.isFingerprintEnabled(activity)
                }

                HViewerTheme {
                    LockMethodSettingsScreen(
                        hasPattern = hasPattern,
                        hasPin = hasPin,
                        fingerprintEnabled = fpEnabled,
                        onSetPatternClick = {
                            activity.startActivity(Intent(activity, SetPatternActivity::class.java))
                        },
                        onSetPinClick = {
                            activity.startActivity(Intent(activity, SetPinActivity::class.java))
                        },
                        onToggleFingerprint = { enable, clearPasswords ->
                            if (!enable) {
                                SharedPreferencesUtil.saveData(activity, LockMethodFragment.KEY_PREF_FINGERPRINT_LOCK, false)
                                refresh()
                                true
                            } else {
                                val unavailable = BiometricAuthHelper.getUnavailableReason(activity)
                                if (unavailable != null) {
                                    Toast.makeText(activity, unavailable, Toast.LENGTH_SHORT).show()
                                    false
                                } else {
                                    if (clearPasswords) {
                                        PatternLockUtils.clearPattern(activity)
                                        SharedPreferencesUtil.deleteData(activity, LockMethodFragment.KEY_PREF_PIN_LOCK)
                                        SharedPreferencesUtil.saveData(activity, LockMethodFragment.KEY_PREF_CURR_LOCK_METHOD, "fingerprint")
                                        Toast.makeText(activity, "已切换为仅指纹解锁", Toast.LENGTH_SHORT).show()
                                    } else if (!hasPattern && !hasPin) {
                                        SharedPreferencesUtil.saveData(activity, LockMethodFragment.KEY_PREF_CURR_LOCK_METHOD, "fingerprint")
                                        Toast.makeText(activity, "已开启仅指纹解锁", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(activity, "已开启指纹与密码共同解锁", Toast.LENGTH_SHORT).show()
                                    }
                                    SharedPreferencesUtil.saveData(activity, LockMethodFragment.KEY_PREF_FINGERPRINT_LOCK, true)
                                    refresh()
                                    true
                                }
                            }
                        },
                        onClearAllLocks = {
                            PatternLockUtils.clearPattern(activity)
                            SharedPreferencesUtil.deleteData(activity, LockMethodFragment.KEY_PREF_PIN_LOCK)
                            SharedPreferencesUtil.deleteData(activity, LockMethodFragment.KEY_PREF_FINGERPRINT_LOCK)
                            SharedPreferencesUtil.deleteData(activity, LockMethodFragment.KEY_PREF_CURR_LOCK_METHOD)
                            refresh()
                            Toast.makeText(activity, "已清除所有解锁方式", Toast.LENGTH_SHORT).show()
                        },
                        onBack = { activity.onBackPressed() },
                    )
                }
            }
        }
    }

    @JvmStatic
    fun createAboutView(activity: Activity): ComposeView {
        var pressCount = 0
        fun openUrl(url: String, clipLabel: String) {
            try {
                activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            } catch (e: Exception) {
                val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText(clipLabel, url))
                Toast.makeText(activity, "没有可调用的浏览器，网址已复制到剪贴板", Toast.LENGTH_SHORT).show()
            }
        }
        return ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                HViewerTheme {
                    AboutScreen(
                        versionName = HViewerApplication.getVersionName(),
                        onAuthorClick = {
                            val r18 = SharedPreferencesUtil.getData(
                                HViewerApplication.mContext,
                                SettingFragment.KEY_PREF_MODE_R18_ENABLED,
                                false,
                            ) == true
                            val msg = if (r18) {
                                "已开启R18模式！无法关闭！"
                            } else {
                                when (pressCount) {
                                    0 -> "为什么按我，觉得我帅吗"
                                    1 -> "快住手！还有5步！"
                                    2 -> "别这样！还有4步！"
                                    3 -> "还有3步！"
                                    4 -> "还有2步！"
                                    5 -> "还有1步！"
                                    else -> {
                                        SharedPreferencesUtil.saveData(
                                            HViewerApplication.mContext,
                                            SettingFragment.KEY_PREF_MODE_R18_ENABLED,
                                            true,
                                        )
                                        "已开启R18模式"
                                    }
                                }
                            }
                            pressCount++
                            Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
                        },
                        onGithubClick = { openUrl("https://github.com/PureDark/H-Viewer", "github_url") },
                        onChangelogClick = { openUrl("https://github.com/PureDark/H-Viewer/releases", "changelog_url") },
                        onQqGroupClick = {
                            val intent = Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("mqqopensdkapi://bizAgent/qm/qr?url=http%3A%2F%2Fqm.qq.com%2Fcgi-bin%2Fqm%2Fqr%3Ffrom%3Dapp%26p%3Dandroid%26k%3DxphJHB9LFttGePEHhca0-RiSvdmBINdC"),
                            )
                            try {
                                activity.startActivity(intent)
                            } catch (e: Exception) {
                                val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("qq_group", "590668841"))
                                Toast.makeText(activity, "群号已复制到剪贴板", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onDonateClick = { openUrl("https://qr.alipay.com/a6x076685fa21yei9s5zbd5", "donate_url") },
                        onBack = { activity.onBackPressed() },
                    )
                }
            }
        }
    }
}
