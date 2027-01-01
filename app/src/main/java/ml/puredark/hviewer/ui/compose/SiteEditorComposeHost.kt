package ml.puredark.hviewer.ui.compose

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonSyntaxException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ml.puredark.hviewer.beans.Category
import ml.puredark.hviewer.beans.CategoryRule
import ml.puredark.hviewer.beans.Collection
import ml.puredark.hviewer.beans.Rule
import ml.puredark.hviewer.beans.Selector
import ml.puredark.hviewer.beans.Site
import ml.puredark.hviewer.beans.SiteGroup
import ml.puredark.hviewer.core.RuleParser
import ml.puredark.hviewer.http.HViewerHttpClient
import ml.puredark.hviewer.ui.activities.BaseActivity
import ml.puredark.hviewer.ui.compose.components.FloatingSheetDialog
import ml.puredark.hviewer.ui.compose.components.HViewerCard
import ml.puredark.hviewer.ui.compose.components.HViewerIcons
import ml.puredark.hviewer.ui.compose.components.HViewerTopBar
import ml.puredark.hviewer.ui.compose.components.OptionSheetDialog
import ml.puredark.hviewer.ui.compose.components.SectionLabel
import ml.puredark.hviewer.ui.compose.components.SheetFooterButtons
import ml.puredark.hviewer.ui.compose.components.popEnter
import ml.puredark.hviewer.ui.compose.theme.HViewerTheme
import okhttp3.Call

/**
 * Pure native Jetpack Compose editor shared by AddSiteActivity and ModifySiteActivity.
 */
object SiteEditorComposeHost {

    const val MODE_FORM = 0
    const val MODE_JSON = 1
    const val MODE_QR = 2

    const val FIELD_INDEX_URL = "indexUrl"
    const val FIELD_INDEX_RULE = "indexRule"
    const val FIELD_GALLERY_RULE = "galleryRule"
    const val FIELD_SEARCH_RULE = "searchRule"
    const val FIELD_EXTRA_RULE = "extraRule"
    const val FIELD_CATEGORY_RULE = "categoryRule"

    data class SiteJsonFields(
        val indexRuleJson: String,
        val galleryRuleJson: String,
        val searchRuleJson: String,
        val extraRuleJson: String,
        val categoryRuleJson: String,
        val rawJson: String,
    )

    data class EditableCategory(
        val key: Long,
        val cid: Int,
        val title: String,
        val url: String,
    )

    data class BuildSiteResult(
        val site: Site? = null,
        val errorMessage: String? = null,
        val errorField: String? = null,
    )

    data class SnackbarEvent(
        val id: Long,
        val message: String,
    )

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
        private val gson: Gson = GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create()

        private var baseSite: Site? = null
        private var nextCategoryKey = 1L
        private var nextSnackbarId = 1L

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
        val categories = mutableStateListOf<EditableCategory>()
        val indexRuleJson = mutableStateOf("")
        val galleryRuleJson = mutableStateOf("")
        val searchRuleJson = mutableStateOf("")
        val extraRuleJson = mutableStateOf("")
        val categoryRuleJson = mutableStateOf("")
        val rawJson = mutableStateOf("")
        val qrBitmap = mutableStateOf<Bitmap?>(null)
        val validationError = mutableStateOf<String?>(null)
        val errorField = mutableStateOf<String?>(null)
        val snackbarEvent = mutableStateOf<SnackbarEvent?>(null)

        fun setGroups(list: List<SiteGroup>) {
            groups.clear()
            groups.addAll(list)
            if (list.isNotEmpty()) {
                val curr = selectedGid.value
                if (curr == 0 || (!isModify && list.none { it.gid == curr })) {
                    selectedGid.value = list.first().gid
                }
            }
        }

        fun prepareSiteJson(site: Site): SiteJsonFields = SiteJsonFields(
            indexRuleJson = site.indexRule?.let { gson.toJson(it) } ?: "",
            galleryRuleJson = site.galleryRule?.let { gson.toJson(it) } ?: "",
            searchRuleJson = site.searchRule?.let { gson.toJson(it) } ?: "",
            extraRuleJson = site.extraRule?.let { gson.toJson(it) } ?: "",
            categoryRuleJson = site.categoryRule?.let { gson.toJson(it) } ?: "",
            rawJson = gson.toJson(site),
        )

        fun applyPreparedSite(site: Site, fields: SiteJsonFields) {
            baseSite = cloneSite(site)
            selectedGid.value = when {
                site.gid != 0 && (groups.isEmpty() || groups.any { it.gid == site.gid }) -> site.gid
                isModify && site.gid != 0 -> site.gid
                selectedGid.value != 0 && groups.any { it.gid == selectedGid.value } -> selectedGid.value
                groups.isNotEmpty() -> groups.first().gid
                else -> site.gid
            }
            siteTitle.value = site.title ?: ""
            indexUrl.value = site.indexUrl ?: ""
            galleryUrl.value = site.galleryUrl ?: ""
            searchUrl.value = site.searchUrl ?: ""
            loginUrl.value = site.loginUrl ?: ""
            cookie.value = site.cookie ?: ""
            header.value = site.header ?: ""
            flag.value = site.flag ?: ""

            categories.clear()
            site.categories?.forEach { cat ->
                if (cat != null) {
                    categories.add(
                        EditableCategory(
                            key = nextCategoryKey++,
                            cid = cat.cid,
                            title = cat.title ?: "",
                            url = cat.url ?: "",
                        )
                    )
                }
            }

            indexRuleJson.value = fields.indexRuleJson
            galleryRuleJson.value = fields.galleryRuleJson
            searchRuleJson.value = fields.searchRuleJson
            extraRuleJson.value = fields.extraRuleJson
            categoryRuleJson.value = fields.categoryRuleJson
            rawJson.value = fields.rawJson
            clearError()
        }

        fun fillFromSite(site: Site) {
            applyPreparedSite(site, prepareSiteJson(site))
        }

        @JvmOverloads
        fun showError(message: String, field: String? = null) {
            validationError.value = message
            errorField.value = field
            snackbarEvent.value = SnackbarEvent(nextSnackbarId++, message)
        }

        @JvmOverloads
        fun clearError(field: String? = null) {
            if (field == null || errorField.value == field) {
                validationError.value = null
                errorField.value = null
            }
        }

        fun showSnackbar(message: String) {
            snackbarEvent.value = SnackbarEvent(nextSnackbarId++, message)
        }

        fun addCategory(title: String, url: String) {
            val cleanTitle = title.trim()
            val cleanUrl = url.trim()
            if (cleanTitle.isEmpty() || cleanUrl.isEmpty()) return
            val maxCid = categories.maxOfOrNull { it.cid } ?: 0
            val nextCid = maxOf(maxCid, categories.size) + 1
            categories.add(
                EditableCategory(
                    key = nextCategoryKey++,
                    cid = nextCid,
                    title = cleanTitle,
                    url = cleanUrl,
                )
            )
        }

        fun updateCategory(index: Int, title: String, url: String) {
            if (index !in categories.indices) return
            val cleanTitle = title.trim()
            val cleanUrl = url.trim()
            if (cleanTitle.isEmpty() || cleanUrl.isEmpty()) return
            val existing = categories[index]
            categories[index] = existing.copy(
                title = cleanTitle,
                url = cleanUrl,
            )
        }

        fun deleteCategory(index: Int) {
            if (index !in categories.indices) return
            categories.removeAt(index)
        }

        fun moveCategory(fromIndex: Int, toIndex: Int) {
            if (fromIndex !in categories.indices || toIndex !in categories.indices || fromIndex == toIndex) return
            val moved = categories.removeAt(fromIndex)
            categories.add(toIndex, moved)
            for (i in categories.indices) {
                categories[i] = categories[i].copy(cid = i + 1)
            }
        }

        fun buildSite(): BuildSiteResult {
            val trimmedIndexUrl = indexUrl.value.trim()
            if (trimmedIndexUrl.isEmpty()) {
                return BuildSiteResult(
                    errorMessage = "首页 URL 不能为空",
                    errorField = FIELD_INDEX_URL,
                )
            }

            val (idxRule, idxErr) = parseRuleJson(FIELD_INDEX_RULE, indexRuleJson.value, required = true)
            if (idxErr != null) {
                return BuildSiteResult(errorMessage = idxErr, errorField = FIELD_INDEX_RULE)
            }

            val (galRule, galErr) = parseRuleJson(FIELD_GALLERY_RULE, galleryRuleJson.value, required = false)
            if (galErr != null) {
                return BuildSiteResult(errorMessage = galErr, errorField = FIELD_GALLERY_RULE)
            }

            val (srchRule, srchErr) = parseRuleJson(FIELD_SEARCH_RULE, searchRuleJson.value, required = false)
            if (srchErr != null) {
                return BuildSiteResult(errorMessage = srchErr, errorField = FIELD_SEARCH_RULE)
            }

            val (extRule, extErr) = parseRuleJson(FIELD_EXTRA_RULE, extraRuleJson.value, required = false)
            if (extErr != null) {
                return BuildSiteResult(errorMessage = extErr, errorField = FIELD_EXTRA_RULE)
            }

            val (catRule, catErr) = parseCategoryRuleJson(FIELD_CATEGORY_RULE, categoryRuleJson.value)
            if (catErr != null) {
                return BuildSiteResult(errorMessage = catErr, errorField = FIELD_CATEGORY_RULE)
            }

            val orig = baseSite
            val built = cloneSite(orig).apply {
                gid = selectedGid.value
                title = siteTitle.value.trim()
                indexUrl = trimmedIndexUrl
                galleryUrl = resolveOptionalString(this@Controller.galleryUrl.value, orig?.galleryUrl, trim = true)
                searchUrl = resolveOptionalString(this@Controller.searchUrl.value, orig?.searchUrl, trim = true)
                loginUrl = resolveOptionalString(this@Controller.loginUrl.value, orig?.loginUrl, trim = true)
                cookie = resolveOptionalString(this@Controller.cookie.value, orig?.cookie, trim = false)
                header = resolveOptionalString(this@Controller.header.value, orig?.header, trim = false)
                flag = resolveOptionalString(this@Controller.flag.value, orig?.flag, trim = true)
                categories = buildCategoriesList()
                indexRule = idxRule
                galleryRule = galRule
                searchRule = srchRule
                extraRule = extRule
                categoryRule = catRule
            }
            return BuildSiteResult(site = built)
        }

        fun buildSiteForDebug(): BuildSiteResult {
            if (mode.value == MODE_JSON) {
                val raw = rawJson.value.trim()
                if (raw.isEmpty()) {
                    return BuildSiteResult(errorMessage = "站点规则 JSON 不能为空")
                }
                return try {
                    val parsed = gson.fromJson(raw, Site::class.java)
                    if (parsed == null || parsed.indexUrl.isNullOrBlank() || parsed.indexRule == null) {
                        BuildSiteResult(errorMessage = "JSON 缺少 indexUrl 或 indexRule")
                    } else {
                        BuildSiteResult(site = parsed)
                    }
                } catch (e: Exception) {
                    val detail = (e.cause?.message ?: e.message ?: "语法无效")
                        .replace('\n', ' ')
                        .trim()
                    BuildSiteResult(errorMessage = "站点 JSON 格式错误: $detail")
                }
            }
            return buildSite()
        }

        fun buildSiteOrNull(): Site? = buildSite().site

        fun showJsonPreview(stripCookie: Boolean) {
            val result = buildSite()
            val s = result.site
            if (s == null) {
                showError(result.errorMessage ?: "规则格式错误，请检查", result.errorField)
                return
            }
            clearError()
            if (stripCookie) s.cookie = null
            rawJson.value = gson.toJson(s)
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

        private fun parseRuleJson(
            ruleName: String,
            raw: String,
            required: Boolean,
        ): Pair<Rule?, String?> {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) {
                return if (required) {
                    null to "$ruleName 不能为空"
                } else {
                    null to null
                }
            }
            return try {
                val parsed = gson.fromJson(trimmed, Rule::class.java)
                if (parsed == null) {
                    null to "$ruleName JSON 格式错误: 期望 JSON 对象"
                } else {
                    parsed to null
                }
            } catch (e: JsonSyntaxException) {
                val detail = (e.cause?.message ?: e.message ?: "语法无效")
                    .replace('\n', ' ')
                    .trim()
                null to "$ruleName JSON 格式错误: $detail"
            } catch (e: Exception) {
                val detail = (e.cause?.message ?: e.message ?: "解析失败")
                    .replace('\n', ' ')
                    .trim()
                null to "$ruleName JSON 格式错误: $detail"
            }
        }

        private fun parseCategoryRuleJson(
            ruleName: String,
            raw: String,
        ): Pair<CategoryRule?, String?> {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null to null
            return try {
                val parsed = gson.fromJson(trimmed, CategoryRule::class.java)
                if (parsed == null) {
                    null to "$ruleName JSON 格式错误: 期望 JSON 对象"
                } else {
                    parsed to null
                }
            } catch (e: JsonSyntaxException) {
                val detail = (e.cause?.message ?: e.message ?: "语法无效")
                    .replace('\n', ' ')
                    .trim()
                null to "$ruleName JSON 格式错误: $detail"
            } catch (e: Exception) {
                val detail = (e.cause?.message ?: e.message ?: "解析失败")
                    .replace('\n', ' ')
                    .trim()
                null to "$ruleName JSON 格式错误: $detail"
            }
        }

        private fun buildCategoriesList(): ArrayList<Category>? {
            val valid = categories.filter { it.title.isNotBlank() && it.url.isNotBlank() }
            if (valid.isEmpty()) return null
            var maxCid = valid.maxOfOrNull { it.cid }?.coerceAtLeast(0) ?: 0
            val result = ArrayList<Category>(valid.size)
            for (item in valid) {
                val cid = if (item.cid > 0) item.cid else ++maxCid
                result.add(Category(cid, item.title.trim(), item.url.trim()))
            }
            return result
        }

        private fun resolveOptionalString(current: String, original: String?, trim: Boolean): String? {
            val value = if (trim) current.trim() else current
            return if (value.isEmpty() && original == null) null else value
        }

        private fun cloneSite(src: Site?): Site {
            val copy = Site()
            if (src == null) return copy
            copy.sid = src.sid
            copy.gid = src.gid
            copy.title = src.title
            copy.indexUrl = src.indexUrl
            copy.galleryUrl = src.galleryUrl
            copy.searchUrl = src.searchUrl
            copy.loginUrl = src.loginUrl
            copy.versionCode = src.versionCode
            @Suppress("DEPRECATION")
            copy.picUrlSelector = src.picUrlSelector?.let { sel ->
                Selector().apply {
                    selector = sel.selector
                    path = sel.path
                    `fun` = sel.`fun`
                    param = sel.param
                    regex = sel.regex
                    replacement = sel.replacement
                    transform = sel.transform
                }
            }
            copy.cookie = src.cookie
            copy.header = src.header
            copy.flag = src.flag
            copy.index = src.index
            copy.isGrid = src.isGrid
            copy.categories = src.categories
                ?.filterNotNull()
                ?.map { Category(it.cid, it.title, it.url) }
                ?.let { ArrayList(it) }
            copy.indexRule = src.indexRule
            copy.galleryRule = src.galleryRule
            copy.searchRule = src.searchRule
            copy.extraRule = src.extraRule
            copy.categoryRule = src.categoryRule
            copy.favoriteAction = src.favoriteAction?.let { fa ->
                ml.puredark.hviewer.beans.FavoriteAction().apply {
                    addUrl = fa.addUrl
                    removeUrl = fa.removeUrl
                    listUrl = fa.listUrl
                }
            }
            return copy
        }
    }
}

private const val COLLAPSED_CATEGORY_LIMIT = 5

@Composable
private fun SiteEditorScreen(
    controller: SiteEditorComposeHost.Controller,
    isModify: Boolean,
    titleText: String,
    callbacks: SiteEditorComposeHost.Callbacks,
) {
    var showGroupSheet by remember { mutableStateOf(false) }
    var showAddCategorySheet by remember { mutableStateOf(false) }
    var editingCategoryIndex by remember { mutableStateOf<Int?>(null) }
    var categoriesExpanded by remember { mutableStateOf(false) }
    var debuggerSite by remember { mutableStateOf<Site?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val currentMode = controller.mode.value

    val pendingSnackbar = controller.snackbarEvent.value
    LaunchedEffect(pendingSnackbar?.id) {
        if (pendingSnackbar != null) {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = pendingSnackbar.message,
                duration = SnackbarDuration.Long,
            )
        }
    }

    BackHandler(enabled = currentMode != SiteEditorComposeHost.MODE_FORM) {
        controller.mode.value = SiteEditorComposeHost.MODE_FORM
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    shape = RoundedCornerShape(14.dp),
                )
            }
        },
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
                        icon = HViewerIcons.PlayArrow,
                        contentDescription = "测试规则",
                        onClick = {
                            val result = controller.buildSiteForDebug()
                            if (result.site != null) {
                                controller.clearError()
                                debuggerSite = result.site
                            } else {
                                controller.showError(
                                    result.errorMessage ?: "规则格式错误，请检查",
                                    result.errorField,
                                )
                            }
                        },
                    )
                    Spacer(Modifier.width(6.dp))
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
                                val result = controller.buildSite()
                                if (result.site != null) {
                                    controller.clearError()
                                    callbacks.onGenerateQr(result.site)
                                } else {
                                    controller.showError(
                                        result.errorMessage ?: "规则格式错误，请检查",
                                        result.errorField,
                                    )
                                }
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
                        val result = controller.buildSite()
                        if (result.site != null) {
                            controller.clearError()
                            callbacks.onSubmit(result.site)
                        } else {
                            controller.showError(
                                result.errorMessage ?: "规则缺少必要参数，请检查",
                                result.errorField,
                            )
                        }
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
                val currentError = controller.validationError.value
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(16.dp)
                        .navigationBarsPadding(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (!currentError.isNullOrBlank()) {
                        ValidationErrorBanner(
                            message = currentError,
                            onDismiss = { controller.clearError() },
                        )
                    }
                    OutlinedTextField(
                        value = controller.rawJson.value,
                        onValueChange = {
                            controller.rawJson.value = it
                            if (controller.validationError.value != null && controller.errorField.value == null) {
                                controller.clearError()
                            }
                        },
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
                val currentError = controller.validationError.value
                val currentErrorField = controller.errorField.value

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 96.dp)
                        .navigationBarsPadding(),
                ) {
                    if (!currentError.isNullOrBlank()) {
                        ValidationErrorBanner(
                            message = currentError,
                            onDismiss = { controller.clearError() },
                            modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp),
                        )
                    }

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
                                onValueChange = {
                                    controller.indexUrl.value = it
                                    controller.clearError(SiteEditorComposeHost.FIELD_INDEX_URL)
                                },
                                label = { Text("首页 URL") },
                                singleLine = true,
                                isError = currentErrorField == SiteEditorComposeHost.FIELD_INDEX_URL,
                                supportingText = if (currentErrorField == SiteEditorComposeHost.FIELD_INDEX_URL && !currentError.isNullOrBlank()) {
                                    {
                                        Text(
                                            text = currentError,
                                            color = HViewerTheme.extendedColors.oiDangerText,
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                } else {
                                    null
                                },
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

                    val catCount = controller.categories.size
                    SectionLabel(if (catCount > 0) "分类管理 ($catCount)" else "分类管理")
                    HViewerCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (catCount == 0) {
                                Text(
                                    text = "暂无分类，点击下方按钮添加",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 4.dp),
                                )
                            } else {
                                val visibleCount = if (categoriesExpanded || catCount <= COLLAPSED_CATEGORY_LIMIT) {
                                    catCount
                                } else {
                                    COLLAPSED_CATEGORY_LIMIT
                                }
                                for (idx in 0 until visibleCount) {
                                    val cat = controller.categories[idx]
                                    CategoryRowItem(
                                        category = cat,
                                        canMoveUp = idx > 0,
                                        canMoveDown = idx < catCount - 1,
                                        onEdit = { editingCategoryIndex = idx },
                                        onMoveUp = { controller.moveCategory(idx, idx - 1) },
                                        onMoveDown = { controller.moveCategory(idx, idx + 1) },
                                        onDelete = { controller.deleteCategory(idx) },
                                    )
                                }
                                if (catCount > COLLAPSED_CATEGORY_LIMIT) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = HViewerTheme.extendedColors.oiFill,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { categoriesExpanded = !categoriesExpanded },
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 10.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = if (categoriesExpanded) {
                                                    "收起分类列表"
                                                } else {
                                                    "展开剩余 ${catCount - COLLAPSED_CATEGORY_LIMIT} 个分类"
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Icon(
                                                imageVector = if (categoriesExpanded) HViewerIcons.ExpandLess else HViewerIcons.ExpandMore,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { showAddCategorySheet = true },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = HViewerIcons.Add,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "添加分类",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                            }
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
                        }
                    }

                    SectionLabel("解析规则 (JSON)")
                    HViewerCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            RuleJsonField(
                                label = "Index Rule",
                                value = controller.indexRuleJson.value,
                                isError = currentErrorField == SiteEditorComposeHost.FIELD_INDEX_RULE,
                                errorText = if (currentErrorField == SiteEditorComposeHost.FIELD_INDEX_RULE) currentError else null,
                            ) {
                                controller.indexRuleJson.value = it
                                controller.clearError(SiteEditorComposeHost.FIELD_INDEX_RULE)
                            }
                            RuleJsonField(
                                label = "Gallery Rule",
                                value = controller.galleryRuleJson.value,
                                isError = currentErrorField == SiteEditorComposeHost.FIELD_GALLERY_RULE,
                                errorText = if (currentErrorField == SiteEditorComposeHost.FIELD_GALLERY_RULE) currentError else null,
                            ) {
                                controller.galleryRuleJson.value = it
                                controller.clearError(SiteEditorComposeHost.FIELD_GALLERY_RULE)
                            }
                            RuleJsonField(
                                label = "Search Rule",
                                value = controller.searchRuleJson.value,
                                isError = currentErrorField == SiteEditorComposeHost.FIELD_SEARCH_RULE,
                                errorText = if (currentErrorField == SiteEditorComposeHost.FIELD_SEARCH_RULE) currentError else null,
                            ) {
                                controller.searchRuleJson.value = it
                                controller.clearError(SiteEditorComposeHost.FIELD_SEARCH_RULE)
                            }
                            RuleJsonField(
                                label = "Extra Rule",
                                value = controller.extraRuleJson.value,
                                isError = currentErrorField == SiteEditorComposeHost.FIELD_EXTRA_RULE,
                                errorText = if (currentErrorField == SiteEditorComposeHost.FIELD_EXTRA_RULE) currentError else null,
                            ) {
                                controller.extraRuleJson.value = it
                                controller.clearError(SiteEditorComposeHost.FIELD_EXTRA_RULE)
                            }
                            RuleJsonField(
                                label = "Category Rule (动态分类)",
                                value = controller.categoryRuleJson.value,
                                isError = currentErrorField == SiteEditorComposeHost.FIELD_CATEGORY_RULE,
                                errorText = if (currentErrorField == SiteEditorComposeHost.FIELD_CATEGORY_RULE) currentError else null,
                            ) {
                                controller.categoryRuleJson.value = it
                                controller.clearError(SiteEditorComposeHost.FIELD_CATEGORY_RULE)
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

    if (showAddCategorySheet) {
        CategoryEditorSheet(
            editingCategory = null,
            onConfirm = { title, url ->
                controller.addCategory(title, url)
                if (controller.categories.size > COLLAPSED_CATEGORY_LIMIT) {
                    categoriesExpanded = true
                }
            },
            onDismiss = { showAddCategorySheet = false },
        )
    }

    val editIdx = editingCategoryIndex
    if (editIdx != null) {
        val target = controller.categories.getOrNull(editIdx)
        if (target == null) {
            editingCategoryIndex = null
        } else {
            CategoryEditorSheet(
                editingCategory = target,
                onConfirm = { title, url ->
                    controller.updateCategory(editIdx, title, url)
                },
                onDismiss = { editingCategoryIndex = null },
            )
        }
    }

    val debugTarget = debuggerSite
    if (debugTarget != null) {
        RuleDebuggerSheet(
            site = debugTarget,
            onDismiss = { debuggerSite = null },
        )
    }
}

@Composable
private fun ValidationErrorBanner(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = HViewerTheme.extendedColors
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ext.oiDangerBg,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = HViewerIcons.Info,
                contentDescription = null,
                tint = ext.oiDangerText,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = ext.oiDangerText,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = HViewerIcons.Close,
                    contentDescription = "关闭提示",
                    tint = ext.oiDangerText,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun CategoryRowItem(
    category: SiteEditorComposeHost.EditableCategory,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onEdit: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
) {
    val ext = HViewerTheme.extendedColors
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ext.oiFill,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onEdit),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 10.dp, end = 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = ext.valuePillBg,
            ) {
                Text(
                    text = "#${category.cid}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = ext.valuePillText,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = category.title.ifBlank { "未命名分类" },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = category.url,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                CategoryActionIcon(
                    icon = HViewerIcons.ExpandLess,
                    contentDescription = "上移",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    enabled = canMoveUp,
                    onClick = onMoveUp,
                )
                CategoryActionIcon(
                    icon = HViewerIcons.ExpandMore,
                    contentDescription = "下移",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    enabled = canMoveDown,
                    onClick = onMoveDown,
                )
                CategoryActionIcon(
                    icon = HViewerIcons.DeleteOutline,
                    contentDescription = "删除分类",
                    tint = ext.oiDangerText,
                    enabled = true,
                    onClick = onDelete,
                )
            }
        }
    }
}

@Composable
private fun CategoryActionIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .alpha(if (enabled) 1f else 0.3f)
            .clip(CircleShape)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun CategoryEditorSheet(
    editingCategory: SiteEditorComposeHost.EditableCategory?,
    onConfirm: (title: String, url: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember(editingCategory) { mutableStateOf(editingCategory?.title ?: "") }
    var url by remember(editingCategory) { mutableStateOf(editingCategory?.url ?: "") }
    var errorMsg by remember(editingCategory) { mutableStateOf<String?>(null) }

    FloatingSheetDialog(
        title = if (editingCategory == null) "添加分类" else "编辑分类",
        onDismiss = onDismiss,
    ) {
        if (editingCategory != null && editingCategory.cid > 0) {
            Text(
                text = "分类 ID #${editingCategory.cid}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 10.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = title,
                onValueChange = {
                    title = it
                    if (errorMsg != null) errorMsg = null
                },
                label = { Text("分类名称") },
                singleLine = true,
                isError = errorMsg != null && title.isBlank(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = url,
                onValueChange = {
                    url = it
                    if (errorMsg != null) errorMsg = null
                },
                label = { Text("分类 URL") },
                singleLine = true,
                isError = errorMsg != null && url.isBlank(),
                textStyle = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            if (!errorMsg.isNullOrBlank()) {
                Text(
                    text = errorMsg!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = HViewerTheme.extendedColors.oiDangerText,
                )
            }
        }
        SheetFooterButtons(
            cancelText = "取消",
            confirmText = if (editingCategory == null) "添加" else "保存",
            onCancel = onDismiss,
            onConfirm = {
                val cleanTitle = title.trim()
                val cleanUrl = url.trim()
                if (cleanTitle.isEmpty() || cleanUrl.isEmpty()) {
                    errorMsg = "分类名称和 URL 不能为空"
                } else {
                    onConfirm(cleanTitle, cleanUrl)
                    onDismiss()
                }
            },
        )
    }
}

@Composable
private fun RuleJsonField(
    label: String,
    value: String,
    isError: Boolean = false,
    errorText: String? = null,
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        isError = isError,
        supportingText = if (!errorText.isNullOrBlank()) {
            {
                Text(
                    text = errorText,
                    color = HViewerTheme.extendedColors.oiDangerText,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        } else {
            null
        },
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

private data class ListDebugResult(
    val url: String,
    val elapsedMs: Long,
    val contentType: String,
    val bodyLength: Int,
    val isJson: Boolean,
    val items: List<Collection>,
    val nextPageUrl: String?,
    val dynamicCategories: List<Category>,
    val warning: String? = null,
)

private data class DetailDebugResult(
    val title: String,
    val url: String,
    val elapsedMs: Long,
    val pictureCount: Int,
    val videoCount: Int,
    val commentCount: Int,
    val tagCount: Int,
    val nextPageUrl: String?,
    val description: String?,
    val samplePictures: List<String>,
    val sampleVideos: List<String>,
)

@Composable
private fun RuleDebuggerSheet(
    site: Site,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var pageText by remember(site) { mutableStateOf("1") }
    var keywordText by remember(site) { mutableStateOf("") }
    var activeCall by remember { mutableStateOf<Call?>(null) }
    var loadingLabel by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var listResult by remember(site) { mutableStateOf<ListDebugResult?>(null) }
    var detailResult by remember(site) { mutableStateOf<DetailDebugResult?>(null) }
    var requestSeq by remember { mutableStateOf(0) }

    DisposableEffect(Unit) {
        onDispose {
            activeCall?.cancel()
            activeCall = null
        }
    }

    fun cancelActive() {
        requestSeq++
        activeCall?.cancel()
        activeCall = null
        loadingLabel = null
    }

    fun runListTest() {
        cancelActive()
        val mySeq = ++requestSeq
        val page = pageText.trim().toIntOrNull()?.coerceAtLeast(1) ?: 1
        val kw = keywordText.trim()
        val useSearch = kw.isNotEmpty() && !site.searchUrl.isNullOrBlank()
        val templateUrl = if (useSearch) site.searchUrl else site.indexUrl
        val activeRule = if (useSearch && site.searchRule != null) site.searchRule else site.indexRule
        val post = site.hasFlag(Site.FLAG_POST_INDEX) || site.hasFlag(Site.FLAG_POST_ALL)
        val targetUrl = try {
            site.getListUrl(templateUrl, page, kw, null)
        } catch (e: Exception) {
            errorMsg = "URL 模板解析失败: ${e.message ?: "未知错误"}"
            return
        }
        if (targetUrl.isNullOrBlank()) {
            errorMsg = "生成的请求 URL 为空，请检查 indexUrl / searchUrl"
            return
        }

        errorMsg = null
        detailResult = null
        loadingLabel = if (useSearch) "正在测试搜索规则..." else "正在测试列表规则..."
        val startMs = System.currentTimeMillis()
        activeCall = HViewerHttpClient.getCall(
            targetUrl,
            site.getHeaders(),
            post,
            object : HViewerHttpClient.OnResponseListener {
                override fun onSuccess(contentType: String?, result: Any?) {
                    if (mySeq != requestSeq) return
                    val elapsed = System.currentTimeMillis() - startMs
                    val body = result as? String
                    if (body == null) {
                        activeCall = null
                        loadingLabel = null
                        errorMsg = "响应非文本内容 (${contentType ?: "unknown"})"
                        return
                    }
                    scope.launch {
                        val parsed = withContext(Dispatchers.Default) {
                            val trimmed = body.trimStart()
                            val isJson = trimmed.startsWith("{") || trimmed.startsWith("[") ||
                                (contentType?.contains("json", ignoreCase = true) == true)
                            val cols = ArrayList<Collection>()
                            try {
                                if (activeRule != null) {
                                    RuleParser.getCollections(cols, body, activeRule, targetUrl)
                                }
                                if (site.hasFlag(Site.FLAG_EXTRA_INDEX_INFO) && site.extraRule != null) {
                                    val extraCols = RuleParser.getCollections(
                                        ArrayList(),
                                        body,
                                        site.extraRule,
                                        targetUrl,
                                    )
                                    val count = minOf(cols.size, extraCols.size)
                                    for (i in 0 until count) {
                                        cols[i].fillEmpty(extraCols[i])
                                    }
                                }
                            } catch (e: Exception) {
                                return@withContext Result.failure<ListDebugResult>(e)
                            }
                            val nextPage = if (activeRule != null) {
                                try {
                                    RuleParser.getNextPageUrl(body, activeRule, targetUrl)
                                } catch (_: Exception) {
                                    null
                                }
                            } else {
                                null
                            }
                            val dynCats = if (site.categoryRule != null) {
                                try {
                                    RuleParser.getCategories(body, site.categoryRule, targetUrl) ?: emptyList()
                                } catch (_: Exception) {
                                    emptyList()
                                }
                            } else {
                                emptyList()
                            }
                            val warning = when {
                                cols.isEmpty() && (site.hasFlag(Site.FLAG_JS_NEEDED_ALL) || site.hasFlag(Site.FLAG_JS_NEEDED_INDEX)) ->
                                    "该站点标记了 JS 渲染，静态 HTTP 调试可能为空，实际浏览会使用 WebView 渲染"
                                activeRule == null -> "未配置对应的列表解析规则"
                                else -> null
                            }
                            Result.success(
                                ListDebugResult(
                                    url = targetUrl,
                                    elapsedMs = elapsed,
                                    contentType = contentType ?: "text/html",
                                    bodyLength = body.length,
                                    isJson = isJson,
                                    items = cols,
                                    nextPageUrl = nextPage,
                                    dynamicCategories = dynCats,
                                    warning = warning,
                                )
                            )
                        }
                        if (mySeq != requestSeq) return@launch
                        activeCall = null
                        loadingLabel = null
                        parsed.onSuccess { listResult = it }
                            .onFailure { errorMsg = "规则解析异常: ${it.message ?: it.javaClass.simpleName}" }
                    }
                }

                override fun onFailure(error: HViewerHttpClient.HttpError?) {
                    if (mySeq != requestSeq) return
                    activeCall = null
                    loadingLabel = null
                    errorMsg = if (error != null && error.errorCode == HViewerHttpClient.HttpError.ERROR_CLOUDFLARE) {
                        "触发 Cloudflare 人机验证 (403/503)，实际浏览该站点时会自动弹出验证窗口并缓存 Cookie"
                    } else {
                        "请求失败: ${error?.errorString ?: "网络错误"} (${error?.errorCode ?: -1})"
                    }
                }
            },
        )
    }

    fun runDetailTest(item: Collection) {
        if (site.galleryRule == null) {
            errorMsg = "未配置 galleryRule，无法测试详情页"
            return
        }
        val galleryUrl = try {
            site.getGalleryUrl(item.idCode, 1, null)
        } catch (e: Exception) {
            errorMsg = "详情 URL 解析失败: ${e.message ?: "未知错误"}"
            return
        }
        if (galleryUrl.isNullOrBlank()) {
            errorMsg = "详情 URL 为空，请检查 galleryUrl 模板与 idCode"
            return
        }
        cancelActive()
        val mySeq = ++requestSeq
        val post = site.hasFlag(Site.FLAG_POST_GALLERY) || site.hasFlag(Site.FLAG_POST_ALL)
        errorMsg = null
        loadingLabel = "正在测试详情规则..."
        val startMs = System.currentTimeMillis()
        activeCall = HViewerHttpClient.getCall(
            galleryUrl,
            site.getHeaders(),
            post,
            object : HViewerHttpClient.OnResponseListener {
                override fun onSuccess(contentType: String?, result: Any?) {
                    if (mySeq != requestSeq) return
                    val elapsed = System.currentTimeMillis() - startMs
                    val body = result as? String
                    if (body == null) {
                        activeCall = null
                        loadingLabel = null
                        errorMsg = "详情页响应非文本内容 (${contentType ?: "unknown"})"
                        return
                    }
                    scope.launch {
                        val parsed = withContext(Dispatchers.Default) {
                            try {
                                val probe = Collection(item.cid).apply {
                                    idCode = item.idCode
                                    title = item.title
                                    cover = item.cover
                                }
                                RuleParser.getCollectionDetail(probe, body, site.galleryRule, galleryUrl)
                                val nextPage = try {
                                    RuleParser.getNextPageUrl(body, site.galleryRule, galleryUrl)
                                } catch (_: Exception) {
                                    null
                                }
                                val pics = probe.pictures?.filterNotNull().orEmpty()
                                val vids = probe.videos?.filterNotNull().orEmpty()
                                val cmts = probe.comments?.filterNotNull().orEmpty()
                                val tags = probe.tags?.filterNotNull().orEmpty()
                                Result.success(
                                    DetailDebugResult(
                                        title = probe.title?.takeIf { it.isNotBlank() } ?: item.idCode.orEmpty(),
                                        url = galleryUrl,
                                        elapsedMs = elapsed,
                                        pictureCount = pics.size,
                                        videoCount = vids.size,
                                        commentCount = cmts.size,
                                        tagCount = tags.size,
                                        nextPageUrl = nextPage,
                                        description = probe.description?.trim()?.take(160),
                                        samplePictures = pics.take(2).mapNotNull { p ->
                                            p.pic?.takeIf { it.isNotBlank() } ?: p.url?.takeIf { it.isNotBlank() }
                                        },
                                        sampleVideos = vids.take(3).mapIndexed { idx, v ->
                                            val label = v.title?.takeIf { it.isNotBlank() } ?: "视频 ${idx + 1}"
                                            val src = v.content?.takeIf { it.isNotBlank() } ?: "(空)"
                                            "$label -> $src"
                                        },
                                    )
                                )
                            } catch (e: Exception) {
                                Result.failure(e)
                            }
                        }
                        if (mySeq != requestSeq) return@launch
                        activeCall = null
                        loadingLabel = null
                        parsed.onSuccess { detailResult = it }
                            .onFailure { errorMsg = "详情解析异常: ${it.message ?: it.javaClass.simpleName}" }
                    }
                }

                override fun onFailure(error: HViewerHttpClient.HttpError?) {
                    if (mySeq != requestSeq) return
                    activeCall = null
                    loadingLabel = null
                    errorMsg = if (error != null && error.errorCode == HViewerHttpClient.HttpError.ERROR_CLOUDFLARE) {
                        "详情页触发 Cloudflare 人机验证 (403/503)"
                    } else {
                        "详情请求失败: ${error?.errorString ?: "网络错误"} (${error?.errorCode ?: -1})"
                    }
                }
            },
        )
    }

    val ext = HViewerTheme.extendedColors
    FloatingSheetDialog(
        title = "规则实时调试",
        onDismiss = {
            cancelActive()
            onDismiss()
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = pageText,
                    onValueChange = { pageText = it.filter { ch -> ch.isDigit() }.take(4) },
                    label = { Text("页码") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.width(80.dp),
                )
                OutlinedTextField(
                    value = keywordText,
                    onValueChange = { keywordText = it },
                    label = { Text("搜索词（留空测首页）") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ActionPillButton(
                    text = loadingLabel ?: "测试列表",
                    primary = true,
                    modifier = Modifier.weight(1f),
                    onClick = { if (loadingLabel == null) runListTest() },
                )
                if (loadingLabel != null) {
                    ActionPillButton(
                        text = "取消",
                        primary = false,
                        modifier = Modifier.width(88.dp),
                        onClick = { cancelActive() },
                    )
                }
            }

            if (!errorMsg.isNullOrBlank()) {
                ValidationErrorBanner(
                    message = errorMsg!!,
                    onDismiss = { errorMsg = null },
                )
            }

            val res = listResult
            if (res != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ext.oiFill,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "列表结果：${res.items.size} 条 · ${res.elapsedMs}ms · ${if (res.isJson) "JSON" else "HTML"} (${res.bodyLength / 1024}KB)",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = res.url,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (site.categoryRule != null) {
                            Text(
                                text = "动态分类：${res.dynamicCategories.size} 个" +
                                    if (res.dynamicCategories.isNotEmpty()) {
                                        " (" + res.dynamicCategories.take(4).joinToString(" / ") { it.title ?: "" } + ")"
                                    } else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!res.nextPageUrl.isNullOrBlank()) {
                            Text(
                                text = "下一页：${res.nextPageUrl}",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                ),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!res.warning.isNullOrBlank()) {
                            Text(
                                text = res.warning,
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.oiDangerText,
                            )
                        }
                    }
                }

                if (res.items.isNotEmpty()) {
                    res.items.take(5).forEachIndexed { idx, item ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${idx + 1}. ${item.title?.takeIf { it.isNotBlank() } ?: "(无标题)"}",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val meta = buildString {
                                        append("id=").append(item.idCode?.takeIf { it.isNotBlank() } ?: "(空)")
                                        append(if (item.cover.isNullOrBlank()) " · 无封面" else " · 有封面")
                                        val tagCnt = item.tags?.size ?: 0
                                        if (tagCnt > 0) append(" · ${tagCnt}标签")
                                    }
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (site.galleryRule != null && !site.galleryUrl.isNullOrBlank() && !item.idCode.isNullOrBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable(enabled = loadingLabel == null) { runDetailTest(item) },
                                    ) {
                                        Text(
                                            text = "测详情",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val detail = detailResult
            if (detail != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "详情结果：${detail.pictureCount} 图 · ${detail.videoCount} 视频 · ${detail.commentCount} 评 · ${detail.tagCount} 标签 (${detail.elapsedMs}ms)",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = detail.url,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!detail.nextPageUrl.isNullOrBlank()) {
                            Text(
                                text = "详情下一页：${detail.nextPageUrl}",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                ),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!detail.description.isNullOrBlank()) {
                            Text(
                                text = "简介：${detail.description}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        detail.sampleVideos.forEach { v ->
                            Text(
                                text = "视频：$v",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                ),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        detail.samplePictures.forEachIndexed { idx, p ->
                            Text(
                                text = "图片${idx + 1}：$p",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        ActionPillButton(
            text = "关闭",
            primary = false,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                cancelActive()
                onDismiss()
            },
        )
    }
}

