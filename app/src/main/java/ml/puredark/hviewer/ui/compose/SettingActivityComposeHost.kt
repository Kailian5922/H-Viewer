package ml.puredark.hviewer.ui.compose

import android.app.Activity
import android.widget.FrameLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import ml.puredark.hviewer.ui.compose.components.HViewerTopBar

/**
 * Hosts SettingActivity chrome in Compose (replacing activity_preference.xml)
 * while embedding the fragment container for SettingFragment and its Compose sub-pages.
 */
object SettingActivityComposeHost {

    @JvmStatic
    fun attach(
        activity: Activity,
        containerId: Int,
        onBack: Runnable,
        onContainerReady: ContainerCallback,
    ) {
        ComposeHost.setComposeContent(activity) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.surface,
                topBar = {
                    HViewerTopBar(
                        title = "设置",
                        onBack = { onBack.run() },
                    )
                },
            ) { innerPadding ->
                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .navigationBarsPadding(),
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            id = containerId
                            post { onContainerReady.onReady(this) }
                        }
                    },
                )
            }
        }
    }

    fun interface ContainerCallback {
        fun onReady(container: FrameLayout)
    }
}
