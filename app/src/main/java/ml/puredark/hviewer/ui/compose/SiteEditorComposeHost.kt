package ml.puredark.hviewer.ui.compose

import android.graphics.Bitmap
import androidx.activity.compose.setContent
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import ml.puredark.hviewer.beans.Rule
import ml.puredark.hviewer.beans.Site
import ml.puredark.hviewer.beans.SiteGroup
import ml.puredark.hviewer.ui.activities.BaseActivity
import ml.puredark.hviewer.ui.compose.components.HViewerCard
import ml.puredark.hviewer.ui.compose.components.HViewerIcons
import ml.puredark.hviewer.ui.compose.components.HViewerTopBar
import ml.puredark.hviewer.ui.compose.components.OptionSheetDialog
import ml.puredark.hviewer.ui.compose.components.SectionLabel
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme
import ml.puredark.hviewer.ui.compose.components.popEnter

/**
 * Pure native Jetpack Compose editor shared by AddSiteActivity and ModifySiteActivity.
 */
object SiteEditorComposeHost {

    const val MODE_FORM = 0
    const val MODE_JSON = 1
    const val MODE_QR = 2

    interface Callbacks {
        fun onBack()
        fun onSubmit(site: Site)
        fun onParseJson(json: String)
        fun onScanQr()
        fun onGenerateQr(site: Site)
        fun onCopyJson(json: String)
        fun onSaveQr(bitmap: Bitmap)
    }

    class Controller(
        private val activity: BaseActivity,
        private val isModify: Boolean,
        private val titleText: String,
    ) {
        private val gson: Gson = GsonBuilder().setPrettyPrinting().create()

        val mode = mutableStateOf(MODE_FORM)
        val groups = mutableStateListOf<SiteGroup>()
        val selectedGid = mutableStateOf(0)
        val siteTitle = mutableStateOf("")
        val indexUrl = mutableStateOf("")
        val galleryUrl = mutableStateOf("")
        val searchUrl = mutableStateOf("")
        val loginUrl = mutableStateOf("")
        val cookie = mutableStateOf("")
        val header = mutableStateOf("")
        val flag = mutableStateOf("")
        val disableHProxy = mutableStateOf(false)
        val indexRuleJson = mutableStateOf("")
        val galleryRuleJson = mutableStateOf("")
        val searchRuleJson = mutableStateOf("")
        val extraRuleJson = mutableStateOf("")
        val rawJson = mutableStateOf("")
        val qrBitmap = mutableStateOf<Bitmap?>(null)

        fun setGroups(list: List<SiteGroup>) {
            groups.clear()
            groups.addAll(list)
            if (selectedGid.value == 0 && list.isNotEmpty()) {
                selectedGid.value = list.first().gid
            }
        }

        fun fillFromSite(site: Site) {
            selectedGid.value = site.gid
            siteTitle.value = site.title ?: ""
            indexUrl.value = site.indexUrl ?: ""
            galleryUrl.value = site.galleryUrl ?: ""
            searchUrl.value = site.searchUrl ?: ""
            loginUrl.value = site.loginUrl ?: ""
            cookie.value = site.cookie ?: ""
            header.value = site.header ?: ""
            flag.value = site.flag ?: ""
            disableHProxy.value = site.disableHProxy
            indexRuleJson.value = site.indexRule?.let { gson.toJson(it) } ?: ""
            galleryRuleJson.value = site.galleryRule?.let { gson.toJson(it) } ?: ""
            searchRuleJson.value = site.searchRule?.let { gson.toJson(it) } ?: ""
            extraRuleJson.value = site.extraRule?.let { gson.toJson(it) } ?: ""
            rawJson.value = gson.toJson(site)
        }

        fun buildSiteOrNull(): Site? {
            if (indexUrl.value.isBlank()) return null
            val idxRule = try {
                if (indexRuleJson.value.isBlank()) null
                else gson.fromJson(indexRuleJson.value, Rule::class.java)
            } catch (_: Exception) {
                return null
            } ?: return null
            val galRule = try {
                if (galleryRuleJson.value.isBlank()) null
                else gson.fromJson(galleryRuleJson.value, Rule::class.java)
            } catch (_: Exception) {
                null
            }
            val srchRule = try {
                if (searchRuleJson.value.isBlank()) null
                else gson.fromJson(searchRuleJson.value, Rule::class.java)
            } catch (_: Exception) {
                null
            }
            val extRule = try {
                if (extraRuleJson.value.isBlank()) null
                else gson.fromJson(extraRuleJson.value, Rule::class.java)
            } catch (_: Exception) {
                null
            }
            return Site().apply {
                gid = selectedGid.value
                title = siteTitle.value.trim()
                indexUrl = this@Controller.indexUrl.value.trim()
                galleryUrl = this@Controller.galleryUrl.value.trim()
                searchUrl = this@Controller.searchUrl.value.trim()
                loginUrl = this@Controller.loginUrl.value.trim()
                cookie = this@Controller.cookie.value
                header = this@Controller.header.value
                flag = this@Controller.flag.value.trim()
                disableHProxy = this@Controller.disableHProxy.value
                indexRule = idxRule
                galleryRule = galRule
                searchRule = srchRule
                extraRule = extRule
            }
        }

        fun showJsonPreview(stripCookie: Boolean) {
            val s = buildSiteOrNull()
            if (s != null) {
                if (stripCookie) s.cookie = null
                rawJson.value = gson.toJson(s)
            }
            mode.value = MODE_JSON
        }

        fun showQr(bitmap: Bitmap) {
            qrBitmap.value = bitmap
            mode.value = MODE_QR
        }

        fun attach(callbacks: Callbacks) {
            activity.setContent {
                HViewerTheme {
                    SiteEditorScreen(
                        controller = this,
                        isModify = isModify,
                        titleText = titleText,
                        callbacks = callbacks,
                    )
                }
            }
        }
    }
}

@Composable
private fun SiteEditorScreen(
    controller: SiteEditorComposeHost.Controller,
    isModify: Boolean,
    titleText: String,
    callbacks: SiteEditorComposeHost.Callbacks,
) {
    var showGroupSheet by remember { mutableStateOf(false) }
    val currentMode = controller.mode.value

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            HViewerTopBar(
                title = titleText,
                onBack = {
                    if (currentMode != SiteEditorComposeHost.MODE_FORM) {
                        controller.mode.value = SiteEditorComposeHost.MODE_FORM
                    } else {
                        callbacks.onBack()
                    }
                },
                actions = {
                    TopIconButton(
                        icon = HViewerIcons.Code,
                        contentDescription = "JSON",
                        onClick = {
                            if (currentMode == SiteEditorComposeHost.MODE_JSON) {
                                controller.mode.value = SiteEditorComposeHost.MODE_FORM
                            } else {
                                if (isModify) controller.showJsonPreview(true)
                                else controller.mode.value = SiteEditorComposeHost.MODE_JSON
                            }
                        },
                    )
                    Spacer(Modifier.width(6.dp))
                    TopIconButton(
                        icon = HViewerIcons.QrCode,
                        contentDescription = "二维码",
                        onClick = {
                            if (isModify) {
                                val site = controller.buildSiteOrNull()
                                if (site != null) callbacks.onGenerateQr(site)
                            } else {
                                callbacks.onScanQr()
                            }
                        },
                    )
                    Spacer(Modifier.width(4.dp))
                },
            )
        },
        floatingActionButton = {
            if (currentMode == SiteEditorComposeHost.MODE_FORM) {
                FloatingActionButton(
                    modifier = Modifier.popEnter(),
                    onClick = {
                        val s = controller.buildSiteOrNull()
                        if (s != null) callbacks.onSubmit(s)
                        else callbacks.onSubmit(Site()) // triggers snackbar error in activity
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Icon(
                        imageVector = HViewerIcons.Check,
                        contentDescription = "保存",
                    )
                }
            }
        },
    ) { innerPadding ->
        when (currentMode) {
            SiteEditorComposeHost.MODE_JSON -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(16.dp)
                        .navigationBarsPadding(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedTextField(
                        value = controller.rawJson.value,
                        onValueChange = { controller.rawJson.value = it },
                        label = { Text("站点规则 JSON") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (isModify) {
                            ActionPillButton(
                                text = "复制 JSON",
                                primary = true,
                                modifier = Modifier.weight(1f),
                                onClick = { callbacks.onCopyJson(controller.rawJson.value) },
                            )
                        } else {
                            ActionPillButton(
                                text = "解析到表单",
                                primary = true,
                                modifier = Modifier.weight(1f),
                                onClick = { callbacks.onParseJson(controller.rawJson.value) },
                            )
                        }
                        ActionPillButton(
                            text = "返回表单",
                            primary = false,
                            modifier = Modifier.weight(1f),
                            onClick = { controller.mode.value = SiteEditorComposeHost.MODE_FORM },
                        )
                    }
                }
            }

            SiteEditorComposeHost.MODE_QR -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(24.dp)
                        .navigationBarsPadding(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    val bmp = controller.qrBitmap.value
                    if (bmp != null) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = Color.White,
                            tonalElevation = 2.dp,
                            modifier = Modifier.padding(16.dp),
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "站点二维码",
                                modifier = Modifier
                                    .size(240.dp)
                                    .padding(16.dp),
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        ActionPillButton(
                            text = "保存到下载目录",
                            primary = true,
                            modifier = Modifier.fillMaxWidth(0.75f),
                            onClick = { callbacks.onSaveQr(bmp) },
                        )
                    } else {
                        Text(
                            text = "暂无二维码",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            else -> {
                val selectedGroupTitle = controller.groups.firstOrNull {
                    it.gid == controller.selectedGid.value
                }?.title ?: "未选择"

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 96.dp)
                        .navigationBarsPadding(),
                ) {
                    SectionLabel("基本信息")
                    HViewerCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedTextField(
                                value = controller.siteTitle.value,
                                onValueChange = { controller.siteTitle.value = it },
                                label = { Text("站点名称") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = HViewerTheme.extendedColors.oiFill,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { if (controller.groups.isNotEmpty()) showGroupSheet = true },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "所属分组",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = selectedGroupTitle,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Icon(
                                        imageVector = HViewerIcons.ChevronRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = controller.indexUrl.value,
                                onValueChange = { controller.indexUrl.value = it },
                                label = { Text("首页 URL") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = controller.galleryUrl.value,
                                onValueChange = { controller.galleryUrl.value = it },
                                label = { Text("画册详情 URL") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = controller.searchUrl.value,
                                onValueChange = { controller.searchUrl.value = it },
                                label = { Text("搜索 URL") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = controller.loginUrl.value,
                                onValueChange = { controller.loginUrl.value = it },
                                label = { Text("登录 URL") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    SectionLabel("请求与标记")
                    HViewerCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedTextField(
                                value = controller.flag.value,
                                onValueChange = { controller.flag.value = it },
                                label = { Text("Flag") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = controller.cookie.value,
                                onValueChange = { controller.cookie.value = it },
                                label = { Text("Cookie") },
                                maxLines = 3,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = controller.header.value,
                                onValueChange = { controller.header.value = it },
                                label = { Text("Header") },
                                maxLines = 3,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "禁用内置代理 (disableHProxy)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Switch(
                                    checked = controller.disableHProxy.value,
                                    onCheckedChange = { controller.disableHProxy.value = it },
                                )
                            }
                        }
                    }

                    SectionLabel("解析规则 (JSON)")
                    HViewerCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            RuleJsonField("Index Rule", controller.indexRuleJson.value) {
                                controller.indexRuleJson.value = it
                            }
                            RuleJsonField("Gallery Rule", controller.galleryRuleJson.value) {
                                controller.galleryRuleJson.value = it
                            }
                            RuleJsonField("Search Rule", controller.searchRuleJson.value) {
                                controller.searchRuleJson.value = it
                            }
                            RuleJsonField("Extra Rule", controller.extraRuleJson.value) {
                                controller.extraRuleJson.value = it
                            }
                        }
                    }
                }
            }
        }
    }

    if (showGroupSheet) {
        val entries = controller.groups.map { it.title ?: "未命名" }
        val selectedIndex = controller.groups.indexOfFirst { it.gid == controller.selectedGid.value }
        OptionSheetDialog(
            title = "选择分组",
            entries = entries,
            selectedIndex = selectedIndex,
            onSelected = { idx ->
                controller.groups.getOrNull(idx)?.let {
                    controller.selectedGid.value = it.gid
                }
            },
            onDismiss = { showGroupSheet = false },
        )
    }
}

@Composable
private fun RuleJsonField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        textStyle = MaterialTheme.typography.bodySmall.copy(
            fontFamily = FontFamily.Monospace,
            fontSize = 11.5.sp,
        ),
        maxLines = 6,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun TopIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun ActionPillButton(
    text: String,
    primary: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (primary) MaterialTheme.colorScheme.primary else HViewerTheme.extendedColors.oiFill,
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = text,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                color = if (primary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
