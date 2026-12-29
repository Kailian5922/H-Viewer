package ml.puredark.hviewer.ui.compose.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ml.puredark.hviewer.ui.compose.components.HViewerTopBar
import ml.puredark.hviewer.ui.compose.components.PatternDisplayMode
import ml.puredark.hviewer.ui.compose.components.PatternLockGrid
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme

private const val MIN_PATTERN_DOTS = 4
private const val PROMPT_STEP_1 = "请绘制解锁图案"
private const val PROMPT_STEP_2 = "请再次绘制图案以确认"
private const val PROMPT_RECORDING = "完成后松开手指"
private const val PROMPT_RECORDED = "已记录图案，请点「继续」"
private const val PROMPT_CONFIRMED = "图案一致，请点「确认」保存"
private const val ERROR_TOO_SHORT = "至少连接 4 个点，请重画"
private const val ERROR_MISMATCH = "两次绘制不一致，请重试"

/**
 * Pure Compose replacement for me.zhanghai.android.patternlock.SetPatternActivity.
 * Matches SetPinScreen M3E layout with a 2-step pattern setup and confirmation flow.
 */
@Composable
fun SetPatternScreen(
    onBack: () -> Unit,
    onCancel: () -> Unit,
    onPatternConfirmed: (List<Int>) -> Unit,
    onErrorVibrate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var step by rememberSaveable { mutableIntStateOf(1) }
    var firstPatternCsv by rememberSaveable { mutableStateOf("") }
    var confirmed by rememberSaveable { mutableStateOf(false) }
    var hasError by rememberSaveable { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf(PROMPT_STEP_1) }
    var displayMode by remember { mutableStateOf(PatternDisplayMode.Normal) }
    var clearTrigger by remember { mutableIntStateOf(0) }
    var wrongToken by remember { mutableIntStateOf(0) }

    val firstPattern = remember(firstPatternCsv) {
        if (firstPatternCsv.isEmpty()) emptyList()
        else firstPatternCsv.split(",").mapNotNull { it.toIntOrNull() }
    }

    LaunchedEffect(displayMode, wrongToken) {
        if (displayMode == PatternDisplayMode.Wrong) {
            delay(900)
            displayMode = PatternDisplayMode.Normal
            clearTrigger += 1
        }
    }

    fun resetToStep1() {
        step = 1
        firstPatternCsv = ""
        confirmed = false
        hasError = false
        displayMode = PatternDisplayMode.Normal
        message = PROMPT_STEP_1
        clearTrigger += 1
    }

    val showRetryButton = step == 2 || firstPattern.isNotEmpty() || hasError
    val rightEnabled = if (step == 1) firstPattern.size >= MIN_PATTERN_DOTS else confirmed

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            HViewerTopBar(
                title = "解锁图案",
                onBack = onBack,
            )
        },
        bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    onClick = {
                        if (showRetryButton) {
                            resetToStep1()
                        } else {
                            onCancel()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) {
                    Text(if (showRetryButton) "重画" else "取消")
                }
                Button(
                    onClick = {
                        if (step == 1) {
                            step = 2
                            confirmed = false
                            hasError = false
                            displayMode = PatternDisplayMode.Normal
                            message = PROMPT_STEP_2
                            clearTrigger += 1
                        } else if (firstPattern.size >= MIN_PATTERN_DOTS) {
                            onPatternConfirmed(firstPattern)
                        }
                    },
                    enabled = rightEnabled,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) {
                    Text(if (step == 1) "继续" else "确认")
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))

            AnimatedContent(targetState = message, label = "set_pattern_message") { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (displayMode == PatternDisplayMode.Wrong) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    textAlign = TextAlign.Center,
                )
            }

            Spacer(Modifier.height(36.dp))

            Box(
                modifier = Modifier.size(288.dp),
                contentAlignment = Alignment.Center,
            ) {
                PatternLockGrid(
                    modifier = Modifier.fillMaxSize(),
                    displayMode = displayMode,
                    clearTrigger = clearTrigger,
                    onPatternStart = {
                        displayMode = PatternDisplayMode.Normal
                        hasError = false
                        if (step == 1) {
                            firstPatternCsv = ""
                        } else {
                            confirmed = false
                        }
                        message = PROMPT_RECORDING
                    },
                    onPatternComplete = { pattern ->
                        if (step == 1) {
                            if (pattern.size < MIN_PATTERN_DOTS) {
                                firstPatternCsv = ""
                                hasError = true
                                displayMode = PatternDisplayMode.Wrong
                                wrongToken += 1
                                message = ERROR_TOO_SHORT
                                onErrorVibrate()
                            } else {
                                firstPatternCsv = pattern.joinToString(",")
                                hasError = false
                                displayMode = PatternDisplayMode.Correct
                                message = PROMPT_RECORDED
                            }
                        } else {
                            if (pattern == firstPattern) {
                                confirmed = true
                                hasError = false
                                displayMode = PatternDisplayMode.Correct
                                message = PROMPT_CONFIRMED
                            } else {
                                confirmed = false
                                hasError = true
                                displayMode = PatternDisplayMode.Wrong
                                wrongToken += 1
                                message = ERROR_MISMATCH
                                onErrorVibrate()
                            }
                        }
                    },
                )
            }

            Spacer(Modifier.weight(1f))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SetPatternScreenPreview() {
    HViewerTheme {
        SetPatternScreen(
            onBack = {},
            onCancel = {},
            onPatternConfirmed = {},
            onErrorVibrate = {},
        )
    }
}
