package ml.puredark.hviewer.ui.compose.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ml.puredark.hviewer.ui.compose.components.HViewerCard
import ml.puredark.hviewer.ui.compose.components.HViewerTopBar
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme

/**
 * Migrated from res/layout/activity_text.xml.
 * Used by both LicenseActivity and PrivacyActivity.
 */
@Composable
fun TextViewerScreen(
    title: String,
    content: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            HViewerTopBar(
                title = title,
                onBack = onBack,
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 28.dp)
                .navigationBarsPadding(),
        ) {
            HViewerCard(modifier = Modifier.fillMaxWidth()) {
                SelectionContainer {
                    Text(
                        text = content,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.5.sp,
                            lineHeight = 20.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun TextViewerScreenPreview() {
    HViewerTheme {
        TextViewerScreen(
            title = "开源协议",
            content = "Apache License\nVersion 2.0, January 2004\n...",
            onBack = {},
        )
    }
}
