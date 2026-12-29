package ml.puredark.hviewer.ui.compose

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.TextUtils
import android.widget.Toast
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ml.puredark.hviewer.HViewerApplication
import ml.puredark.hviewer.ui.activities.SetPatternActivity
import ml.puredark.hviewer.ui.activities.SetPinActivity
import ml.puredark.hviewer.ui.compose.screens.AboutScreen
import ml.puredark.hviewer.ui.compose.screens.LockMethodSettingsScreen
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
                var relockOnReturn by remember {
                    mutableStateOf(ml.puredark.hviewer.ui.PrivacyGuard.isRelockEnabled(activity))
                }
                var secureScreen by remember {
                    mutableStateOf(ml.puredark.hviewer.ui.PrivacyGuard.isSecureScreenEnabled(activity))
                }

                fun refresh() {
                    hasPattern = PatternLockUtils.hasPattern(activity)
                    val p = SharedPreferencesUtil.getData(activity, LockMethodFragment.KEY_PREF_PIN_LOCK, "") as? String
                    hasPin = !TextUtils.isEmpty(p)
                    fpEnabled = LockMethodFragment.isFingerprintEnabled(activity)
                    relockOnReturn = ml.puredark.hviewer.ui.PrivacyGuard.isRelockEnabled(activity)
                    secureScreen = ml.puredark.hviewer.ui.PrivacyGuard.isSecureScreenEnabled(activity)
                }

                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            refresh()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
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
                        relockOnReturn = relockOnReturn,
                        onToggleRelockOnReturn = { enable ->
                            SharedPreferencesUtil.saveData(
                                activity, LockMethodFragment.KEY_PREF_RELOCK_ON_RETURN, enable,
                            )
                            relockOnReturn = enable
                        },
                        secureScreen = secureScreen,
                        onToggleSecureScreen = { enable ->
                            SharedPreferencesUtil.saveData(
                                activity, LockMethodFragment.KEY_PREF_SECURE_SCREEN, enable,
                            )
                            secureScreen = enable
                            ml.puredark.hviewer.ui.PrivacyGuard.applySecureFlag(activity)
                        },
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
                        onGithubClick = { openUrl("https://github.com/Kailian5922/H-Viewer", "github_url") },
                        onChangelogClick = { openUrl("https://github.com/Kailian5922/H-Viewer/releases", "changelog_url") },
                        onOriginalClick = { openUrl("https://github.com/PureDark/H-Viewer", "original_url") },
                    )
                }
            }
        }
    }
}
