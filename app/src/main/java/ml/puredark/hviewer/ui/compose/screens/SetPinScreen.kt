package ml.puredark.hviewer.ui.compose.screens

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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ml.puredark.hviewer.ui.compose.components.HViewerTopBar
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme

/**
 * Migrated from res/layout/activity_set_pin.xml.
 */
@Composable
fun SetPinScreen(
    promptStep1: String,
    promptStep2: String,
    errorMismatch: String,
    onBack: () -> Unit,
    onCancel: () -> Unit,
    onPinConfirmed: (String) -> Unit,
    onErrorVibrate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var step by rememberSaveable { mutableIntStateOf(1) }
    var firstPin by rememberSaveable { mutableStateOf("") }
    var currentPin by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf(promptStep1) }
    var rightEnabled by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            HViewerTopBar(
                title = "数字密码",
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
                    onClick = onCancel,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) {
                    Text("取消")
                }
                Button(
                    onClick = {
                        if (step == 1) {
                            firstPin = currentPin
                            currentPin = ""
                            step = 2
                            message = promptStep2
                            rightEnabled = false
                        } else {
                            onPinConfirmed(firstPin)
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
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))
            Text(
                text = message,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(36.dp))
            Box(contentAlignment = Alignment.Center) {
                PinPad(
                    pin = currentPin,
                    pinLength = 4,
                    onPinChange = { newPin ->
                        currentPin = newPin
                        if (newPin.length < 4) {
                            rightEnabled = false
                            message = if (step == 1) promptStep1 else promptStep2
                        } else {
                            if (step == 1) {
                                rightEnabled = true
                            } else {
                                if (newPin == firstPin) {
                                    message = promptStep2
                                    rightEnabled = true
                                } else {
                                    message = errorMismatch
                                    rightEnabled = false
                                    onErrorVibrate()
                                }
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
private fun SetPinScreenPreview() {
    HViewerTheme {
        SetPinScreen(
            promptStep1 = "请设置4位数字密码",
            promptStep2 = "请再次输入以确认",
            errorMismatch = "两次输入不一致，请重试",
            onBack = {},
            onCancel = {},
            onPinConfirmed = {},
            onErrorVibrate = {},
        )
    }
}
