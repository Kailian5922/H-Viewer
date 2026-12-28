package ml.puredark.hviewer.ui.compose.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ml.puredark.hviewer.ui.compose.components.ConfirmSheetDialog
import ml.puredark.hviewer.ui.compose.components.OptionSheetDialog
import ml.puredark.hviewer.ui.compose.components.SectionLabel
import ml.puredark.hviewer.ui.compose.components.SettingsRow
import ml.puredark.hviewer.ui.compose.components.SettingsSwitchRow
import ml.puredark.hviewer.ui.compose.components.SubPageHeader
import ml.puredark.hviewer.ui.compose.components.segmentedCardShape

/**
 * Migrated from res/xml/preferences_lock_methods.xml & LockMethodFragment.java.
 */
@Composable
fun LockMethodSettingsScreen(
    hasPattern: Boolean,
    hasPin: Boolean,
    fingerprintEnabled: Boolean,
    onSetPatternClick: () -> Unit,
    onSetPinClick: () -> Unit,
    onToggleFingerprint: (enable: Boolean, clearPasswords: Boolean) -> Boolean,
    onClearAllLocks: () -> Unit,
    relockOnReturn: Boolean,
    onToggleRelockOnReturn: (Boolean) -> Unit,
    secureScreen: Boolean,
    onToggleSecureScreen: (Boolean) -> Unit,
) {
    var showFpModeDialog by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }

    val hasPassword = hasPattern || hasPin
    val fpSummary = when {
        !fingerprintEnabled -> "使用系统指纹验证解锁应用"
        hasPassword -> "已开启 · 与图案/数字密码同时生效"
        else -> "已开启 · 仅指纹解锁"
    }

    // No top bar here: SettingActivity already provides one (back + 设置).
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 36.dp)
                .navigationBarsPadding(),
        ) {
            SubPageHeader(
                title = "应用解锁",
                subtitle = "支持单独使用指纹解锁，或配合图案与数字密码",
            )
            SectionLabel("解锁方式")
            SettingsRow(
                title = "图案解锁",
                pillText = if (hasPattern) "已设置" else "未设置",
                shape = segmentedCardShape(0, 3),
                onClick = onSetPatternClick,
            )
            SettingsRow(
                title = "数字密码",
                pillText = if (hasPin) "已设置" else "未设置",
                shape = segmentedCardShape(1, 3),
                onClick = onSetPinClick,
            )
            SettingsSwitchRow(
                title = "指纹解锁",
                summary = fpSummary,
                checked = fingerprintEnabled,
                shape = segmentedCardShape(2, 3),
                onCheckedChange = { enable ->
                    if (!enable) {
                        onToggleFingerprint(false, false)
                    } else if (hasPassword) {
                        showFpModeDialog = true
                    } else {
                        onToggleFingerprint(true, false)
                    }
                },
            )
            SectionLabel("隐私保护")
            SettingsSwitchRow(
                title = "回前台验证",
                summary = "切到后台再回来时重新验证指纹或密码",
                checked = relockOnReturn,
                shape = segmentedCardShape(0, 2),
                onCheckedChange = onToggleRelockOnReturn,
            )
            SettingsSwitchRow(
                title = "后台卡片模糊",
                summary = "最近任务卡片不显示内容，截图录屏不受影响",
                checked = secureScreen,
                shape = segmentedCardShape(1, 2),
                onCheckedChange = onToggleSecureScreen,
            )
            SettingsRow(
                title = "清除所有解锁方式",
                destructive = true,
                showChevron = false,
                shape = segmentedCardShape(0, 1),
                onClick = { showClearDialog = true },
            )
        }
    }

    if (showFpModeDialog) {
        OptionSheetDialog(
            title = "选择指纹解锁模式",
            entries = listOf(
                "仅使用指纹解锁（清除图案/数字密码）",
                "指纹与当前密码同时使用",
            ),
            selectedIndex = 0,
            onSelected = { idx ->
                onToggleFingerprint(true, idx == 0)
            },
            onDismiss = { showFpModeDialog = false },
        )
    }

    if (showClearDialog) {
        ConfirmSheetDialog(
            title = "清除所有解锁方式",
            message = "清除后应用启动将不再要求解锁验证，确定继续吗？",
            confirmText = "清除",
            destructive = true,
            onConfirm = onClearAllLocks,
            onDismiss = { showClearDialog = false },
        )
    }
}
