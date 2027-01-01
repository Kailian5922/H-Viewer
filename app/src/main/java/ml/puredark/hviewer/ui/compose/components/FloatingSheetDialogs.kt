package ml.puredark.hviewer.ui.compose.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.ripple
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme

/**
 * Floating 28dp rounded sheet dialog container replacing OpenUiSheet.createFloatingDialog().
 */
@Composable
fun FloatingSheetDialog(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        FloatingSheetContent(title, onDismiss, content)
    }
}

/**
 * Sheet body without its own Dialog window, for hosts that already own an
 * android.app.Dialog. Nesting a Compose Dialog inside a Dialog window can
 * wedge input/dismiss on some devices, so such hosts must use this.
 */
@Composable
fun FloatingSheetContent(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 16.dp)
                .navigationBarsPadding(),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = HViewerTheme.extendedColors.oiSurface,
                tonalElevation = 2.dp,
                modifier = Modifier.sheetEnter().fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(HViewerTheme.extendedColors.oiFill)
                                .clickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = HViewerIcons.Close,
                                contentDescription = "关闭",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    content()
                }
            }
        }
}

@Composable
fun SheetFooterButtons(
    cancelText: String = "取消",
    confirmText: String = "确认",
    destructive: Boolean = false,
    showCancel: Boolean = true,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    val ext = HViewerTheme.extendedColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val cancelInteraction = remember { MutableInteractionSource() }
        val confirmInteraction = remember { MutableInteractionSource() }
        if (showCancel) Surface(
            shape = RoundedCornerShape(50),
            color = ext.oiFill,
            modifier = Modifier
                .pressScale(cancelInteraction, pressedScale = 0.92f)
                .weight(1f)
                .height(48.dp)
                .clip(RoundedCornerShape(50))
                .clickable(interactionSource = cancelInteraction, indication = ripple(), onClick = onCancel),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = cancelText,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        Surface(
            shape = RoundedCornerShape(50),
            color = if (destructive) ext.oiDangerText else MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .pressScale(confirmInteraction, pressedScale = 0.92f)
                .weight(1f)
                .height(48.dp)
                .clip(RoundedCornerShape(50))
                .clickable(interactionSource = confirmInteraction, indication = ripple(), onClick = onConfirm),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = confirmText,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
fun OptionSheetDialog(
    title: String,
    entries: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val ext = HViewerTheme.extendedColors
    FloatingSheetDialog(title = title, onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            entries.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else ext.oiFill,
                    modifier = Modifier
                        .staggerEnter(index, replayKey = "opt_${title}_$index")
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            onDismiss()
                            onSelected(index)
                        },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 15.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (selected) ext.oiSelectedText else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        if (selected) {
                            Icon(
                                imageVector = HViewerIcons.Check,
                                contentDescription = null,
                                tint = ext.oiSelectedText,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ConfirmSheetDialog(
    title: String,
    message: String,
    confirmText: String = "确认",
    cancelText: String = "取消",
    destructive: Boolean = false,
    onConfirm: () -> Unit,
    onCancel: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    FloatingSheetDialog(title = title, onDismiss = onDismiss) {
        if (message.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = HViewerTheme.extendedColors.oiFill,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                )
            }
        }
        SheetFooterButtons(
            cancelText = cancelText,
            confirmText = confirmText,
            destructive = destructive,
            onCancel = {
                onDismiss()
                onCancel?.invoke()
            },
            onConfirm = {
                onDismiss()
                onConfirm()
            },
        )
    }
}

@Composable
fun InputSheetDialog(
    title: String,
    subtitle: String? = null,
    hint: String = "",
    initialText: String = "",
    multiline: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    confirmText: String = "保存",
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember(initialText) { mutableStateOf(initialText) }
    FloatingSheetDialog(title = title, onDismiss = onDismiss) {
        if (!subtitle.isNullOrEmpty()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }
        OutlinedTextField(
            value = value,
            onValueChange = { value = it },
            placeholder = { Text(hint) },
            singleLine = !multiline,
            minLines = if (multiline) 5 else 1,
            maxLines = if (multiline) 9 else 1,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = HViewerTheme.extendedColors.oiFill,
                unfocusedContainerColor = HViewerTheme.extendedColors.oiFill,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = Color.Transparent,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        SheetFooterButtons(
            confirmText = confirmText,
            onCancel = onDismiss,
            onConfirm = {
                onDismiss()
                onConfirm(value)
            },
        )
    }
}

@Composable
fun NumberStepperSheetDialog(
    title: String,
    unit: String = "",
    current: Int,
    min: Int,
    max: Int,
    step: Int = 1,
    presets: List<Int> = emptyList(),
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember(current) { mutableIntStateOf(current.coerceIn(min, max)) }
    val ext = HViewerTheme.extendedColors
    FloatingSheetDialog(title = title, onDismiss = onDismiss) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .alpha(if (value <= min) 0.35f else 1f)
                    .clip(CircleShape)
                    .background(ext.oiFill)
                    .clickable(enabled = value > min) { value = (value - step).coerceAtLeast(min) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(HViewerIcons.Remove, contentDescription = "减少", tint = MaterialTheme.colorScheme.onSurface)
            }
            Column(
                modifier = Modifier.width(136.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = value.toString(),
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontSize = 42.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (unit.isNotEmpty()) {
                    Text(
                        text = unit,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .alpha(if (value >= max) 0.35f else 1f)
                    .clip(CircleShape)
                    .background(ext.oiFill)
                    .clickable(enabled = value < max) { value = (value + step).coerceAtMost(max) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(HViewerIcons.Add, contentDescription = "增加", tint = MaterialTheme.colorScheme.onSurface)
            }
        }
        if (presets.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                presets.forEach { preset ->
                    val active = preset == value
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (active) MaterialTheme.colorScheme.primaryContainer else ext.oiFill,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { value = preset },
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (unit.isEmpty()) "$preset" else "$preset $unit",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) ext.oiSelectedText else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        SheetFooterButtons(
            confirmText = "保存",
            onCancel = onDismiss,
            onConfirm = {
                onDismiss()
                onConfirm(value)
            },
        )
    }
}

@Composable
fun LogSheetDialog(
    title: String,
    logText: String,
    onCopy: () -> Unit,
    onDismiss: () -> Unit,
) {
    FloatingSheetDialog(title = title, onDismiss = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = HViewerTheme.extendedColors.oiFill,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp, max = 260.dp),
        ) {
            SelectionContainer {
                Text(
                    text = logText,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        fontFamily = FontFamily.Monospace,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                )
            }
        }
        SheetFooterButtons(
            cancelText = "关闭",
            confirmText = "复制日志",
            onCancel = onDismiss,
            onConfirm = {
                onDismiss()
                onCopy()
            },
        )
    }
}
