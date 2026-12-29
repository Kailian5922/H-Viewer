package ml.puredark.hviewer.ui.compose.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import ml.puredark.hviewer.R
import ml.puredark.hviewer.ui.compose.components.HViewerIcons
import ml.puredark.hviewer.ui.compose.components.PatternDisplayMode
import ml.puredark.hviewer.ui.compose.components.PatternLockGrid
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme

enum class LockMode {
    FINGERPRINT,
    PIN,
    PATTERN,
}

/**
 * Migrated from res/layout/activity_lock.xml.
 * Preserves the clean M3E surface design with native Compose PIN keypad,
 * fingerprint-only unlock controls, and pure Compose PatternLockGrid.
 */
@Composable
fun LockScreen(
    mode: LockMode,
    message: String,
    fingerprintEnabled: Boolean,
    showFingerprintButtons: Boolean,
    patternDisplayMode: PatternDisplayMode = PatternDisplayMode.Normal,
    patternErrorToken: Int = 0,
    onPatternAutoClear: () -> Unit = {},
    onPinComplete: (String) -> Unit,
    onPinChanged: (Int) -> Unit,
    onPatternDetected: (List<Int>) -> Unit,
    onPatternStart: () -> Unit,
    onTriggerFingerprint: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1.1f))

            Image(
                painter = painterResource(R.drawable.ic_app_logo),
                contentDescription = "H-Viewer",
                modifier = Modifier.size(84.dp),
            )

            Spacer(Modifier.height(28.dp))

            Text(
                text = "应用已锁定",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(10.dp))

            AnimatedContent(targetState = message, label = "lock_message") { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.then(
                        if (fingerprintEnabled && mode != LockMode.FINGERPRINT) {
                            Modifier.clickable(onClick = onTriggerFingerprint)
                        } else {
                            Modifier
                        }
                    ),
                )
            }

            Spacer(Modifier.height(28.dp))

            when (mode) {
                LockMode.FINGERPRINT -> {
                    if (showFingerprintButtons) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp)
                                    .clip(RoundedCornerShape(50))
                                    .clickable(onClick = onTriggerFingerprint),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    Icon(
                                        imageVector = HViewerIcons.Fingerprint,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.surface,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(Modifier.size(8.dp))
                                    Text(
                                        text = "解锁",
                                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                                        color = MaterialTheme.colorScheme.surface,
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp)
                                    .clip(RoundedCornerShape(50))
                                    .clickable(onClick = onExit),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "退出",
                                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    } else {
                        Spacer(Modifier.height(124.dp))
                    }
                }

                LockMode.PIN -> {
                    var pin by remember { mutableStateOf("") }
                    PinPad(
                        pin = pin,
                        pinLength = 4,
                        onPinChange = { newPin ->
                            pin = newPin
                            onPinChanged(newPin.length)
                            if (newPin.length == 4) {
                                onPinComplete(newPin)
                                pin = ""
                            }
                        },
                    )
                }

                LockMode.PATTERN -> {
                    var clearTrigger by remember { mutableIntStateOf(0) }
                    LaunchedEffect(patternDisplayMode, patternErrorToken) {
                        if (patternDisplayMode == PatternDisplayMode.Wrong) {
                            delay(900)
                            onPatternAutoClear()
                            clearTrigger += 1
                        }
                    }
                    Box(
                        modifier = Modifier.size(288.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        PatternLockGrid(
                            modifier = Modifier.fillMaxSize(),
                            displayMode = patternDisplayMode,
                            enabled = patternDisplayMode != PatternDisplayMode.Correct,
                            clearTrigger = clearTrigger,
                            onPatternStart = onPatternStart,
                            onPatternComplete = onPatternDetected,
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1.4f))
        }
    }
}

/**
 * Reusable native Compose 4-digit PIN indicator dots & numeric keypad.
 * Replaces com.andrognito.pinlockview.PinLockView and IndicatorDots.
 */
@Composable
fun PinPad(
    pin: String,
    pinLength: Int = 4,
    onPinChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(bottom = 24.dp),
        ) {
            repeat(pinLength) { index ->
                val filled = index < pin.length
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(
                            if (filled) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceContainerHigh
                        ),
                )
            }
        }

        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("", "0", "DEL"),
        )
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            rows.forEach { row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    row.forEach { key ->
                        when (key) {
                            "" -> Spacer(Modifier.size(72.dp))
                            "DEL" -> Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                                    .clickable(enabled = pin.isNotEmpty()) {
                                        onPinChange(pin.dropLast(1))
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = HViewerIcons.Backspace,
                                    contentDescription = "删除",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                            else -> Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        if (pin.length < pinLength) {
                                            onPinChange(pin + key)
                                        }
                                    },
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = key,
                                        style = MaterialTheme.typography.headlineMedium.copy(
                                            fontSize = 24.sp,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun LockScreenPinPreview() {
    HViewerTheme {
        LockScreen(
            mode = LockMode.PIN,
            message = "请输入4位数字密码",
            fingerprintEnabled = false,
            showFingerprintButtons = false,
            onPinComplete = {},
            onPinChanged = {},
            onPatternDetected = {},
            onPatternStart = {},
            onTriggerFingerprint = {},
            onExit = {},
        )
    }
}
