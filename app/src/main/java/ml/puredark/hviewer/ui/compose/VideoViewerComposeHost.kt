package ml.puredark.hviewer.ui.compose

import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer
import ml.puredark.hviewer.ui.activities.BaseActivity
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme

/**
 * Pure native Jetpack Compose shell for VideoViewerActivity.
 * Uses AndroidView only for WebView (embed video) and StandardGSYVideoPlayer (local/ijk video).
 */
object VideoViewerComposeHost {

    class Controller(private val activity: BaseActivity) {
        val loading = mutableStateOf(false)
        val showPlayer = mutableStateOf(false)
        val darkBackground = mutableStateOf(false)
        val webViewRef = mutableStateOf<WebView?>(null)
        val playerRef = mutableStateOf<StandardGSYVideoPlayer?>(null)

        fun attach(webView: WebView, player: StandardGSYVideoPlayer?) {
            webViewRef.value = webView
            playerRef.value = player
            activity.setContent {
                HViewerTheme(darkTheme = true) {
                    VideoViewerScreen(controller = this)
                }
            }
        }
    }
}

@Composable
private fun VideoViewerScreen(controller: VideoViewerComposeHost.Controller) {
    val bg = if (controller.darkBackground.value || controller.showPlayer.value) {
        Color.Black
    } else {
        Color.Black
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bg),
    ) {
        if (!controller.showPlayer.value) {
            controller.webViewRef.value?.let { wv ->
                AndroidView(
                    factory = {
                        (wv.parent as? ViewGroup)?.removeView(wv)
                        wv.layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        wv
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            controller.playerRef.value?.let { p ->
                AndroidView(
                    factory = {
                        (p.parent as? ViewGroup)?.removeView(p)
                        p.layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        p
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (controller.loading.value) {
            CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier
                    .size(40.dp)
                    .align(Alignment.Center),
            )
        }
    }
}
