package ml.puredark.hviewer.ui.compose

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Window
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import ml.puredark.hviewer.ui.compose.components.FloatingSheetContent
import ml.puredark.hviewer.ui.compose.components.SheetFooterButtons
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme

/**
 * Modern rounded-sheet dialogs for the in-app update flow, replacing the
 * old square AlertDialogs in UpdateManager.
 */
object UpdateDialogHost {

    class ProgressState {
        val progress = mutableIntStateOf(0)
        val sizeText = mutableStateOf("")

        fun update(progressValue: Int, text: String) {
            progress.intValue = progressValue.coerceIn(0, 100)
            sizeText.value = text
        }
    }

    private fun hostDialog(activity: Activity): Pair<Dialog, ComposeView> {
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val view = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        }
        dialog.setContentView(view)
        dialog.setCancelable(true)
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(
            android.view.WindowManager.LayoutParams.MATCH_PARENT,
            android.view.WindowManager.LayoutParams.WRAP_CONTENT,
        )
        dialog.window?.setGravity(android.view.Gravity.BOTTOM)
        // Compose inside a plain Dialog window needs the activity's owners.
        (activity as? LifecycleOwner)?.let { view.setViewTreeLifecycleOwner(it) }
        (activity as? ViewModelStoreOwner)?.let { view.setViewTreeViewModelStoreOwner(it) }
        (activity as? SavedStateRegistryOwner)?.let { view.setViewTreeSavedStateRegistryOwner(it) }
        dialog.window?.decorView?.let { decor ->
            (activity as? LifecycleOwner)?.let { decor.setViewTreeLifecycleOwner(it) }
            (activity as? ViewModelStoreOwner)?.let { decor.setViewTreeViewModelStoreOwner(it) }
            (activity as? SavedStateRegistryOwner)?.let { decor.setViewTreeSavedStateRegistryOwner(it) }
        }
        return dialog to view
    }

    @JvmStatic
    fun showNotice(activity: Activity, title: String, message: String, onDownload: Runnable): Dialog {
        val (dialog, view) = hostDialog(activity)
        view.setContent {
            HViewerTheme {
                FloatingSheetContent(title = title, onDismiss = { dialog.dismiss() }) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = HViewerTheme.extendedColors.oiFill,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .height(220.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                        )
                    }
                    SheetFooterButtons(
                        cancelText = "以后再说",
                        confirmText = "下载更新",
                        onCancel = { dialog.dismiss() },
                        onConfirm = {
                            dialog.dismiss()
                            onDownload.run()
                        },
                    )
                }
            }
        }
        if (!activity.isFinishing && !activity.isDestroyed) {
            dialog.show()
        }
        return dialog
    }

    @JvmStatic
    fun showDownload(activity: Activity, state: ProgressState, onCancel: Runnable): Dialog {
        val (dialog, view) = hostDialog(activity)
        dialog.setCanceledOnTouchOutside(false)
        view.setContent {
            HViewerTheme {
                FloatingSheetContent(
                    title = "正在下载更新",
                    onDismiss = { dialog.dismiss() },
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        LinearProgressIndicator(
                            progress = { state.progress.intValue / 100f },
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = HViewerTheme.extendedColors.oiFill,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "${state.progress.intValue}%  ${state.sizeText.value}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    SheetFooterButtons(
                        cancelText = "取消下载",
                        confirmText = "后台下载",
                        onCancel = {
                            dialog.dismiss()
                            onCancel.run()
                        },
                        onConfirm = { dialog.dismiss() },
                    )
                }
            }
        }
        if (!activity.isFinishing && !activity.isDestroyed) {
            dialog.show()
        }
        return dialog
    }

    @JvmStatic
    fun showAnnouncement(activity: Activity, message: String, onDismiss: Runnable): Dialog {
        val (dialog, view) = hostDialog(activity)
        var notified = false
        fun notifyDismissed() {
            if (!notified) {
                notified = true
                onDismiss.run()
            }
        }
        dialog.setOnDismissListener { notifyDismissed() }
        view.setContent {
            HViewerTheme {
                FloatingSheetContent(title = "公告", onDismiss = { dialog.dismiss() }) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = HViewerTheme.extendedColors.oiFill,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .height(220.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                        )
                    }
                    SheetFooterButtons(
                        confirmText = "知道了",
                        showCancel = false,
                        onCancel = { dialog.dismiss() },
                        onConfirm = { dialog.dismiss() },
                    )
                }
            }
        }
        if (!activity.isFinishing && !activity.isDestroyed) {
            dialog.show()
        }
        return dialog
    }
}
