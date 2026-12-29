package ml.puredark.hviewer.ui.compose

import android.app.Activity
import android.webkit.WebView
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import ml.puredark.hviewer.ui.compose.components.PatternDisplayMode
import ml.puredark.hviewer.ui.compose.screens.LockMode
import ml.puredark.hviewer.ui.compose.screens.LockScreen
import ml.puredark.hviewer.ui.compose.screens.LoginWebViewScreen
import ml.puredark.hviewer.ui.compose.screens.SetPatternScreen
import ml.puredark.hviewer.ui.compose.screens.SetPinScreen
import ml.puredark.hviewer.ui.compose.screens.TextViewerScreen
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme

/**
 * Interop bridge allowing legacy Java Activities (extending BaseActivity / SwipeBackActivity)
 * to host full Jetpack Compose screens cleanly via ComposeView.
 */
object ComposeHost {

    @JvmStatic
    fun setComposeContent(activity: Activity, content: @Composable () -> Unit): ComposeView {
        val view = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                HViewerTheme {
                    content()
                }
            }
        }
        activity.setContentView(view)
        return view
    }

    @JvmStatic
    fun setTextViewerContent(
        activity: Activity,
        title: String,
        content: String,
        onBack: Runnable,
    ) {
        setComposeContent(activity) {
            TextViewerScreen(
                title = title,
                content = content,
                onBack = { onBack.run() },
            )
        }
    }

    @JvmStatic
    fun setSetPinContent(
        activity: Activity,
        promptStep1: String,
        promptStep2: String,
        errorMismatch: String,
        onBack: Runnable,
        onCancel: Runnable,
        onPinConfirmed: PinCallback,
        onErrorVibrate: Runnable,
    ) {
        setComposeContent(activity) {
            SetPinScreen(
                promptStep1 = promptStep1,
                promptStep2 = promptStep2,
                errorMismatch = errorMismatch,
                onBack = { onBack.run() },
                onCancel = { onCancel.run() },
                onPinConfirmed = { pin -> onPinConfirmed.onPin(pin) },
                onErrorVibrate = { onErrorVibrate.run() },
            )
        }
    }

    @JvmStatic
    fun setSetPatternContent(
        activity: Activity,
        onBack: Runnable,
        onCancel: Runnable,
        onPatternConfirmed: PatternCallback,
        onErrorVibrate: Runnable,
    ) {
        setComposeContent(activity) {
            SetPatternScreen(
                onBack = { onBack.run() },
                onCancel = { onCancel.run() },
                onPatternConfirmed = { pattern -> onPatternConfirmed.onPattern(pattern) },
                onErrorVibrate = { onErrorVibrate.run() },
            )
        }
    }

    @JvmStatic
    fun setLoginWebViewContent(
        activity: Activity,
        title: String,
        loginUrl: String,
        userAgent: String,
        onCookieUpdated: StringCallback,
        onPageFinished: Runnable,
        onWebViewReady: WebViewCallback,
        onCheckIndex: Runnable,
        onBack: Runnable,
    ) {
        setComposeContent(activity) {
            LoginWebViewScreen(
                title = title,
                loginUrl = loginUrl,
                userAgent = userAgent,
                snackbarHostState = SnackbarHostState(),
                onCookieUpdated = { c -> onCookieUpdated.onValue(c) },
                onPageFinished = { onPageFinished.run() },
                onWebViewReady = { wv -> onWebViewReady.onReady(wv) },
                onCheckIndex = { onCheckIndex.run() },
                onBack = { onBack.run() },
            )
        }
    }

    class LockStateHolder(
        initialMode: LockMode,
        initialMessage: String,
        initialShowFpButtons: Boolean,
    ) {
        val modeState = mutableStateOf(initialMode)
        val messageState = mutableStateOf(initialMessage)
        val showFpButtonsState = mutableStateOf(initialShowFpButtons)
        val patternDisplayModeState = mutableStateOf(PatternDisplayMode.Normal)
        val patternErrorTokenState = mutableIntStateOf(0)

        fun setMessage(msg: String) {
            messageState.value = msg
        }

        fun setShowFingerprintButtons(show: Boolean) {
            showFpButtonsState.value = show
        }

        fun setPatternDisplayMode(mode: PatternDisplayMode) {
            patternDisplayModeState.value = mode
            if (mode == PatternDisplayMode.Wrong) {
                patternErrorTokenState.intValue += 1
            }
        }
    }

    @JvmStatic
    fun setLockContent(
        activity: Activity,
        state: LockStateHolder,
        fingerprintEnabled: Boolean,
        onPinComplete: PinCallback,
        onPinChanged: IntCallback,
        onPatternDetected: PatternCallback,
        onPatternStart: Runnable,
        onTriggerFingerprint: Runnable,
        onExit: Runnable,
    ) {
        setComposeContent(activity) {
            LockScreen(
                mode = state.modeState.value,
                message = state.messageState.value,
                fingerprintEnabled = fingerprintEnabled,
                showFingerprintButtons = state.showFpButtonsState.value,
                patternDisplayMode = state.patternDisplayModeState.value,
                patternErrorToken = state.patternErrorTokenState.intValue,
                onPatternAutoClear = {
                    if (state.patternDisplayModeState.value == PatternDisplayMode.Wrong) {
                        state.patternDisplayModeState.value = PatternDisplayMode.Normal
                    }
                },
                onPinComplete = { pin -> onPinComplete.onPin(pin) },
                onPinChanged = { len -> onPinChanged.onValue(len) },
                onPatternDetected = { pattern -> onPatternDetected.onPattern(pattern) },
                onPatternStart = { onPatternStart.run() },
                onTriggerFingerprint = { onTriggerFingerprint.run() },
                onExit = { onExit.run() },
            )
        }
    }

    fun interface PinCallback {
        fun onPin(pin: String)
    }

    fun interface StringCallback {
        fun onValue(value: String?)
    }

    fun interface IntCallback {
        fun onValue(value: Int)
    }

    fun interface WebViewCallback {
        fun onReady(webView: WebView)
    }

    fun interface PatternCallback {
        fun onPattern(pattern: List<@JvmSuppressWildcards Int>)
    }
}
