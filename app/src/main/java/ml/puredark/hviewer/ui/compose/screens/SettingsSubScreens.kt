package ml.puredark.hviewer.ui.compose.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import ml.puredark.hviewer.R
import ml.puredark.hviewer.ui.compose.components.HViewerCard
import ml.puredark.hviewer.ui.compose.components.HViewerTopBar
import ml.puredark.hviewer.ui.compose.components.InputSheetDialog
import ml.puredark.hviewer.ui.compose.components.SectionLabel
import ml.puredark.hviewer.ui.compose.components.SettingsRow
import ml.puredark.hviewer.ui.compose.components.SettingsSwitchRow
import ml.puredark.hviewer.ui.compose.components.SubPageHeader
import ml.puredark.hviewer.ui.compose.components.ValuePill
import ml.puredark.hviewer.ui.compose.components.segmentedCardShape
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme

/**
 * Migrated from res/xml/proxy.xml & ProxyFragment.java.
 */
@Composable
fun ProxySettingsScreen(
    proxyEnabled: Boolean,
    proxyRequest: Boolean,
    proxyPicture: Boolean,
    proxyServer: String,
    onProxyEnabledChange: (Boolean) -> Unit,
    onProxyRequestChange: (Boolean) -> Unit,
    onProxyPictureChange: (Boolean) -> Unit,
    onProxyServerChange: (String) -> Unit,
    onBack: () -> Unit,
) {
    var showServerDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = { HViewerTopBar(title = "代理设置", onBack = onBack) },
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
                title = "代理设置",
                subtitle = "配置自定义 HTTP 请求与图片转发服务器",
            )
            SectionLabel("代理选项")
            SettingsSwitchRow(
                title = "启用代理",
                summary = "使用自定义 HTTP 代理转发网络请求",
                checked = proxyEnabled,
                onCheckedChange = onProxyEnabledChange,
                shape = segmentedCardShape(0, 4),
            )
            SettingsSwitchRow(
                title = "代理网页请求",
                summary = "对站点列表与详情请求启用代理",
                checked = proxyRequest,
                enabled = proxyEnabled,
                onCheckedChange = onProxyRequestChange,
                shape = segmentedCardShape(1, 4),
            )
            SettingsSwitchRow(
                title = "代理图片请求",
                summary = "对图片与缩略图加载启用代理",
                checked = proxyPicture,
                enabled = proxyEnabled,
                onCheckedChange = onProxyPictureChange,
                shape = segmentedCardShape(2, 4),
            )
            SettingsRow(
                title = "代理服务器地址",
                pillText = proxyServer.ifEmpty { "未配置" },
                enabled = proxyEnabled,
                shape = segmentedCardShape(3, 4),
                onClick = { showServerDialog = true },
            )
        }
    }

    if (showServerDialog) {
        InputSheetDialog(
            title = "代理服务器地址",
            subtitle = "请输入完整代理转发地址（如 http://host:port）",
            hint = "http://127.0.0.1:8080",
            initialText = proxyServer,
            onConfirm = { onProxyServerChange(it.trim()) },
            onDismiss = { showServerDialog = false },
        )
    }
}

/**
 * Migrated from res/xml/about.xml, view_about_hero.xml & AboutFragment.java.
 */
@Composable
fun AboutScreen(
    versionName: String,
    onAuthorClick: () -> Unit,
    onGithubClick: () -> Unit,
    onChangelogClick: () -> Unit,
    onQqGroupClick: () -> Unit,
    onDonateClick: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = { HViewerTopBar(title = "关于", onBack = onBack) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 36.dp)
                .navigationBarsPadding(),
        ) {
            SubPageHeader(title = "关于")
            HViewerCard(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                        painter = painterResource(R.mipmap.ic_launcher),
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "H-Viewer Embed",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "开源图站浏览器 · Embed 定制版",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ValuePill(
                        text = "v$versionName",
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        containerColor = HViewerTheme.extendedColors.valuePillBg,
                    )
                }
            }
            SectionLabel("关于 H-Viewer")
            SettingsRow(
                title = "作者",
                summary = "PureDark / Embed Fork",
                shape = segmentedCardShape(0, 6),
                onClick = onAuthorClick,
            )
            SettingsRow(
                title = "GitHub",
                summary = "https://github.com/PureDark/H-Viewer",
                shape = segmentedCardShape(1, 6),
                onClick = onGithubClick,
            )
            SettingsRow(
                title = "更新日志",
                summary = "查看历史版本更新记录",
                shape = segmentedCardShape(2, 6),
                onClick = onChangelogClick,
            )
            SettingsRow(
                title = "当前版本",
                pillText = versionName,
                showChevron = false,
                shape = segmentedCardShape(3, 6),
            )
            SettingsRow(
                title = "QQ 交流群",
                summary = "590668841",
                shape = segmentedCardShape(4, 6),
                onClick = onQqGroupClick,
            )
            SettingsRow(
                title = "赞赏支持",
                summary = "支持开源项目持续维护",
                shape = segmentedCardShape(5, 6),
                onClick = onDonateClick,
            )
        }
    }
}
