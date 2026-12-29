package ml.puredark.hviewer.ui.compose

import android.app.Activity
import android.content.res.Configuration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import ml.puredark.hviewer.ui.compose.components.HViewerTopBar
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme

/**
 * Hosts SettingActivity chrome in Compose (replacing activity_preference.xml)
 * while attaching the fragment container FrameLayout synchronously in onCreate()
 * so FragmentManager can always locate R.id.setting_content across config changes
 * (such as dark/light mode toggles).
 */
object SettingActivityComposeHost {

    @JvmStatic
    fun attach(
        activity: Activity,
        containerId: Int,
        onBack: Runnable,
    ): FrameLayout {
        val isNight = (activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val surfaceColor = if (isNight) 0xFF0E1512.toInt() else 0xFFF3F5F4.toInt()

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setBackgroundColor(surfaceColor)
        }

        val topBarView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            setContent {
                HViewerTheme {
                    HViewerTopBar(
                        title = "设置",
                        onBack = { onBack.run() },
                    )
                }
            }
        }

        val container = FrameLayout(activity).apply {
            id = containerId
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
        }
        ViewCompat.setOnApplyWindowInsetsListener(container) { view, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            view.setPadding(nav.left, 0, nav.right, nav.bottom)
            WindowInsetsCompat.Builder(insets)
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.NONE)
                .build()
        }

        root.addView(topBarView)
        root.addView(container)
        activity.setContentView(root)
        return container
    }
}
