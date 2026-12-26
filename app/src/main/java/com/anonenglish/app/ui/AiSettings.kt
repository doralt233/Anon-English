package com.anonenglish.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anonenglish.app.data.remote.ChatWritingApi
import com.anonenglish.app.data.remote.RemoteAiModel
import com.anonenglish.app.data.remote.WritingFailure
import com.anonenglish.app.data.remote.defaultExplainSystemPrompt
import com.anonenglish.app.model.*
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException

private val aiOkInk: Color @Composable get() = SuccessInk
private val aiOkBg: Color @Composable get() = SuccessBg
private val aiErrInk: Color @Composable get() = DangerInk
private val aiErrBg: Color @Composable get() = DangerBg

private enum class ModelTierFilter(val label: String) {
    ALL("全部"),
    FREE("仅免费"),
    PAID("付费档")
}

private data class ModelEditorRequest(
    val originalModelId: String? = null,
    val initialModelId: String = "",
    val initialLabel: String = "",
    val initialNote: String = "",
    val initialFree: Boolean = false
)

private const val ZHIPU_PAYG_URL = "https://open.bigmodel.cn/api/paas/v4/"
private const val ZHIPU_CODING_URL = "https://open.bigmodel.cn/api/coding/paas/v4/"

private fun matchedProvider(config: AiConfig): AiProviderPreset = config.matchedProviderPreset()

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiSettingsScreen(
    aiConfig: AiConfig,
    onSave: (AiConfig) -> Unit,
    back: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var draft by remember(aiConfig) { mutableStateOf(aiConfig) }
    val requestPlan = remember(
        draft.baseUrl, draft.model, draft.reasoningMode, draft.explainMaxTokens, draft.gradeMaxTokens,
        draft.autoContinueOnTruncate, draft.defaultTemperature, draft.defaultTopP,
        draft.modelOverrides, draft.customProviders, draft.openRouterModels
    ) { draft.requestPlan() }
    var activeProviderId by remember(aiConfig) { mutableStateOf(matchedProvider(aiConfig).id) }
    var tierFilter by remember(activeProviderId) { mutableStateOf(ModelTierFilter.ALL) }
    val allProviders = remember(draft.customProviders, draft.customModels, draft.hiddenModels) { draft.allProviderPresets() }
    val activeProvider = remember(activeProviderId, allProviders) {
        allProviders.firstOrNull { it.id == activeProviderId } ?: allProviders.first()
    }
    val isCustomProvider = remember(activeProvider.id, draft.customProviders) {
        draft.customProviders.any { it.id == activeProvider.id }
    }
    val hasBothTiers = remember(activeProvider) {
        activeProvider.models.any { it.badge.isNotBlank() } && activeProvider.models.any { it.badge.isBlank() }
    }
    var modelFilter by remember(activeProvider.id, tierFilter) { mutableStateOf("") }
    val tierModels = remember(activeProvider, tierFilter, hasBothTiers) {
        if (!hasBothTiers || tierFilter == ModelTierFilter.ALL) activeProvider.models
        else if (tierFilter == ModelTierFilter.FREE) activeProvider.models.filter { it.badge.isNotBlank() }
        else activeProvider.models.filter { it.badge.isBlank() }
    }
    val searchable = tierModels.size > 6
    val visibleModels = remember(tierModels, modelFilter) {
        val term = modelFilter.trim()
        if (!searchable || term.isEmpty()) tierModels else tierModels.filter {
            it.id.contains(term, ignoreCase = true) || it.label.contains(term, ignoreCase = true) ||
                it.note.contains(term, ignoreCase = true)
        }
    }
    var revealKey by remember(draft.baseUrl) { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testSuccess by remember { mutableStateOf<Boolean?>(null) }
    var testMessage by remember { mutableStateOf<String?>(null) }
    var showAddProviderDialog by remember { mutableStateOf(false) }
    var resetList by remember(activeProvider.id) { mutableStateOf(false) }
    var removing by remember(activeProvider.id) { mutableStateOf<AiModelOption?>(null) }
    var modelEditor by remember { mutableStateOf<ModelEditorRequest?>(null) }
    var showFetchModelsDialog by remember { mutableStateOf(false) }
    // A model catalogue is scoped to the exact endpoint and the active account.
    val catalogueUrl = draft.baseUrl.trim().ifBlank { activeProvider.defaultBaseUrl }
    val catalogueKey = draft.apiKey.trim()
    var fetchJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var fetchingModels by remember(catalogueUrl, catalogueKey) { mutableStateOf(false) }
    var fetchModelsError by remember(catalogueUrl, catalogueKey) { mutableStateOf<String?>(null) }
    var fetchedModels by remember(catalogueUrl, catalogueKey) { mutableStateOf<List<RemoteAiModel>>(emptyList()) }
    var fetchQuery by remember(catalogueUrl, catalogueKey) { mutableStateOf("") }
    var fetchOnlyFree by remember(catalogueUrl, catalogueKey) { mutableStateOf(false) }
    DisposableEffect(catalogueUrl, catalogueKey) {
        onDispose {
            fetchJob?.cancel()
            fetchJob = null
        }
    }

    fun closeCatalogue() {
        fetchJob?.cancel()
        fetchJob = null
        fetchingModels = false
        showFetchModelsDialog = false
    }

    fun effectiveBaseUrlForActive(): String =
        draft.baseUrl.trim().ifBlank { activeProvider.defaultBaseUrl }

    fun applyEndpointPreservingBlankDefault(targetUrl: String): AiConfig =
        if (draft.baseUrl.isBlank() && targetUrl == activeProvider.defaultBaseUrl) {
            draft.copy(baseUrl = targetUrl)
        } else {
            draft.withEndpoint(targetUrl)
        }

    fun launchFetchModels(force: Boolean = false) {
        val targetUrl = effectiveBaseUrlForActive()
        val expectedKey = draft.apiKey.trim()
        showFetchModelsDialog = true
        if (!force && fetchedModels.isNotEmpty() && fetchModelsError == null) {
            return
        }
        val queryConfig = applyEndpointPreservingBlankDefault(targetUrl).sanitized()
        fetchJob?.cancel()
        fetchingModels = true
        fetchModelsError = null
        if (force) {
            fetchOnlyFree = false
            fetchQuery = ""
            fetchedModels = emptyList()
        }
        fetchJob = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                val list = ChatWritingApi.from(queryConfig).fetchAvailableModels()
                if (effectiveBaseUrlForActive().trimEnd('/') != targetUrl.trimEnd('/') ||
                    draft.apiKey.trim() != expectedKey
                ) {
                    return@launch
                }
                fetchedModels = list
                if (providerIdForEndpoint(queryConfig.baseUrl) == "openrouter") {
                    val capabilities = list.mapNotNull { model ->
                        model.routerInfo?.let { model.id.lowercase() to it }
                    }.toMap()
                    if (capabilities.isNotEmpty()) draft = draft.copy(openRouterModels = capabilities)
                }
                fetchModelsError = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (effectiveBaseUrlForActive().trimEnd('/') != targetUrl.trimEnd('/') ||
                    draft.apiKey.trim() != expectedKey
                ) {
                    return@launch
                }
                fetchModelsError = when (e) {
                    is WritingFailure -> e.messageForUser
                    is IOException -> "网络请求失败（${e.message ?: "请检查网络或代理"}），请稍后重试。"
                    else -> "拉取模型列表失败：${e.message ?: "未知错误"}"
                }
            } finally {
                if (kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job] === fetchJob) fetchingModels = false
            }
        }
        fetchJob?.start()
    }

    Column(
        Modifier.fillMaxSize().navigationBarsPadding().imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AppTopBar(
            title = "AI 服务与学习助手",
            subtitle = if (draft.isOnlineReady) "当前模型 ${draft.model.trim()}" else "本地离线规则模式",
            maxWidth = 640.dp,
            back = back,
            trailing = {
                Text(
                    if (draft.isOnlineReady) "已就绪" else "离线模拟",
                    Modifier.padding(end = 8.dp)
                        .background(if (draft.isOnlineReady) aiOkBg else SoftAccent, CircleShape)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    color = if (draft.isOnlineReady) aiOkInk else AccentColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        )

        Column(
            Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Panel {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Subheading("启用在线 AI")
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (draft.isOnlineReady) "批改、精讲及下方已开启的助手将调用 ${draft.model.trim()}"
                            else if (draft.enabled) "请先填写 API Key；未填写时暂以离线规则运行"
                            else "关闭时默认使用内置离线规则批改，无需联网与密钥",
                            color = if (draft.isOnlineReady) aiOkInk else Muted,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                    }
                    Switch(
                        checked = draft.enabled,
                        onCheckedChange = { draft = draft.copy(enabled = it) },
                        modifier = Modifier.testTag("aiEnabledSwitch")
                    )
                }
            }

            CoachSettings(draft) { draft=it }
            Panel {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Subheading("服务商与模型预设")
                    TextButton(
                        onClick = withFeedback { showAddProviderDialog = true },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.heightIn(min = 30.dp).testTag("aiAddProvider")
                    ) {
                        Text("+ 添加接口", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text("严格按 Base URL 识别所属服务商（在百炼等接口下填写第三方模型不会误跳）。支持自定义添加常用接口与模型。", color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
                Spacer(Modifier.height(10.dp))
                val currentEndpointProviderId = remember(draft.baseUrl, draft.model, draft.customProviders) {
                    providerIdForEndpoint(draft.baseUrl, draft.model, draft.customProviders)
                }
                val isDarkTheme = LocalDark.current
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    allProviders.forEach { preset ->
                        val selected = preset.id == activeProvider.id
                        val hasFree = preset.models.any { it.badge.isNotBlank() }
                        val currentMatchesPreset = currentEndpointProviderId == preset.id
                        val hasSavedKey = draft.saveProviderKeysLocally &&
                            ((currentMatchesPreset && draft.apiKey.isNotBlank()) || draft.hasValidSavedProfileFor(preset))
                        FilterChip(
                            selected = selected,
                            onClick = withFeedback {
                                activeProviderId = preset.id
                                tierFilter = ModelTierFilter.ALL
                                testMessage = null
                                val switched = draft.switchToProvider(preset)
                                draft = switched
                            },
                            border = null,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentColor,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                containerColor = Track,
                                labelColor = Muted
                            ),
                            label = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(preset.name, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                    if (hasSavedKey) {
                                        Text(
                                            "已存",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = when {
                                                !selected -> AccentColor
                                                isDarkTheme -> MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.88f)
                                                else -> Color(0xFFFFF3B0)
                                            }
                                        )
                                    } else if (hasFree) {
                                        Box(
                                            Modifier
                                                .size(6.dp)
                                                .background(
                                                    when {
                                                        !selected -> aiOkInk
                                                        isDarkTheme -> MaterialTheme.colorScheme.onPrimary
                                                        else -> Color(0xFFA7F3D0)
                                                    },
                                                    CircleShape
                                                )
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
                if (isCustomProvider) {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("当前为自定义接口 · ${activeProvider.defaultBaseUrl}", color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        TextButton(
                            onClick = withFeedback {
                                val next = draft.removeCustomProvider(activeProvider.id)
                                draft = next
                                activeProviderId = next.matchedProviderPreset().id
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 26.dp).testTag("aiDeleteCustomProvider")
                        ) {
                            Text("删除此接口", fontSize = 11.sp, color = aiErrInk)
                        }
                    }
                }
                if (hasBothTiers) {
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            "计费档位",
                            Modifier.align(Alignment.CenterVertically),
                            fontSize = 12.sp,
                            color = Muted,
                            fontWeight = FontWeight.Medium
                        )
                        ModelTierFilter.entries.forEach { tier ->
                            val selected = tier == tierFilter
                            FilterChip(
                                selected = selected,
                                onClick = withFeedback {
                                    tierFilter = tier
                                    testMessage = null
                                    val filtered = when (tier) {
                                        ModelTierFilter.ALL -> activeProvider.models
                                        ModelTierFilter.FREE -> activeProvider.models.filter { it.badge.isNotBlank() }
                                        ModelTierFilter.PAID -> activeProvider.models.filter { it.badge.isBlank() }
                                    }
                                    val currentRaw = draft.model.trim()
                                    val curOpt = filtered.firstOrNull { it.id.equals(currentRaw, ignoreCase = true) }
                                    val targetOpt = curOpt ?: filtered.firstOrNull()
                                    if (targetOpt != null) {
                                        val nextBase = if (activeProvider.id == "zhipu" && tier == ModelTierFilter.FREE) {
                                            ZHIPU_PAYG_URL
                                        } else {
                                            draft.baseUrl.ifBlank { activeProvider.defaultBaseUrl }
                                        }
                                        draft = draft.withEndpoint(nextBase).copy(
                                            model = targetOpt.id
                                        )
                                    }
                                },
                                border = null,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = if (tier == ModelTierFilter.FREE) aiOkBg else SoftAccent,
                                    selectedLabelColor = if (tier == ModelTierFilter.FREE) aiOkInk else AccentColor,
                                    containerColor = Track,
                                    labelColor = Muted
                                ),
                                modifier = Modifier.testTag("tierFilter_${tier.name}"),
                                label = { Text(tier.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                            )
                        }
                    }
                    if (tierFilter == ModelTierFilter.PAID) {
                        when (activeProvider.id) {
                            "zhipu" -> {
                                val codingMode = draft.baseUrl.trim().contains("/coding/", ignoreCase = true)
                                FlowRow(
                                    Modifier.fillMaxWidth().padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text("付费通道", Modifier.align(Alignment.CenterVertically), fontSize = 11.sp, color = Muted)
                                    FilterChip(
                                        selected = !codingMode,
                                        onClick = withFeedback { draft = draft.withEndpoint(ZHIPU_PAYG_URL) },
                                        border = null,
                                        label = { Text("按量 paas/v4", fontSize = 11.sp) }
                                    )
                                    FilterChip(
                                        selected = codingMode,
                                        onClick = withFeedback { draft = draft.withEndpoint(ZHIPU_CODING_URL) },
                                        border = null,
                                        label = { Text("Coding 套餐", fontSize = 11.sp) }
                                    )
                                }
                            }
                            "siliconflow" -> Text(
                                "按模型列表中的完整 ID 调用。如需 Pro 版本，请从联网列表选择对应型号。",
                                color = Muted,
                                fontSize = 12.sp,
                                lineHeight = 18.sp
                            )
                            "gemini" -> {
                                Text(
                                    "Gemini 的可用模型和额度取决于账号、地区与项目计费状态。",
                                    color = Muted,
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                            "openrouter" -> {
                                Text(
                                    "提示：OpenRouter 聚合全球主流与免费模型，支持直接点下方「联网拉取」免 Key 获取实时全量模型并收藏备注。",
                                    color = Muted,
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }
                    }
                }
                if (activeProvider.id == "openrouter" && tierFilter != ModelTierFilter.PAID) {
                    Text(
                        "OpenRouter 支持免 Key 一键联网拉取全量模型列表，拉取后可按「免费」筛选、直接切换或收藏并修改备注名。",
                        color = Muted,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        if (activeProvider.id == "qwen") "阿里云百炼可选模型" else "${activeProvider.name} 可选模型",
                        fontSize = 12.sp,
                        color = Muted,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = withFeedback {
                                fetchQuery = ""
                                fetchOnlyFree = false
                                launchFetchModels(force = false)
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 28.dp).testTag("aiFetchModels")
                        ) {
                            Text("联网拉取", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        TextButton(
                            onClick = withFeedback {
                                modelEditor = ModelEditorRequest(
                                    originalModelId = null,
                                    initialModelId = ""
                                )
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 28.dp).testTag("aiAddModel")
                        ) {
                            Text("+ 添加模型", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("点铅笔修改免费标签。价格以服务商为准，改完请保存配置。", Modifier.weight(1f), color = Muted, fontSize = 11.sp)
                    TextButton(onClick = withFeedback { resetList = true }, modifier = Modifier.testTag("restoreModelList")) {
                        Text("恢复默认列表", fontSize = 12.sp)
                    }
                }
                if (searchable) {
                    OutlinedTextField(
                        value = modelFilter,
                        onValueChange = { modelFilter = it },
                        singleLine = true,
                        placeholder = { Text("搜索名称或模型 ID", fontSize = 14.sp) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp).testTag("modelListSearch"),
                        trailingIcon = {
                            if (modelFilter.isNotEmpty()) {
                                TextButton(onClick = { modelFilter = "" }) { Text("清空") }
                            } else if (tierModels.any { kimiFamily(it.id) != null }) {
                                TextButton(onClick = withFeedback { modelFilter = "Kimi" },
                                    modifier = Modifier.testTag("filterKimi")) { Text("Kimi") }
                            }
                        }
                    )
                }
                val adaptation = requestPlan.notice ?: if (kimiFamily(draft.model) != null) {
                    requestPlan.policy.summary(requestPlan.preferred.reasoningMode)
                } else null
                adaptation?.let { notice ->
                    Text(
                        "自动适配 · $notice", color = AccentColor, fontSize = 13.sp, lineHeight = 19.sp,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                            .background(SoftAccent, RoundedCornerShape(12.dp)).padding(12.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite }.testTag("modelSelectionNotice")
                    )
                }
                if (visibleModels.isEmpty()) {
                    Text(
                        if (tierModels.isNotEmpty()) "没有匹配的模型。试试清空搜索或切换计费档位。"
                        else "暂无模型。可以联网拉取、添加模型，或在下方输入模型 ID。",
                        color = Muted, fontSize = 12.sp
                    )
                }
                val chunkedModels = remember(visibleModels) { visibleModels.chunked(2) }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    chunkedModels.forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { option ->
                                val targetId = option.id
                                val selected = draft.model.trim().equals(targetId, ignoreCase = true)
                                val customModel = draft.isCustomModel(activeProvider.id, option.id)
                                Column(
                                    Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (selected) SoftAccent else CardSubtle)
                                        .border(
                                            width = 1.dp,
                                            color = if (selected) AccentColor else Line,
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .clickable(onClick = withFeedback {
                                            testMessage = null
                                            val nextBase = when {
                                                activeProvider.id == "zhipu" && option.badge.isNotBlank() -> ZHIPU_PAYG_URL
                                                providerIdForEndpoint(draft.baseUrl, draft.model, draft.customProviders) == activeProvider.id &&
                                                    draft.baseUrl.isNotBlank() -> draft.baseUrl
                                                else -> activeProvider.defaultBaseUrl
                                            }
                                            draft = draft.withEndpoint(nextBase).copy(
                                                model = targetId
                                            )
                                        })
                                        .padding(horizontal = 10.dp, vertical = 9.dp)
                                        .testTag("aiModelChip_${option.id}")
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            option.label,
                                            Modifier.weight(1f),
                                            fontSize = 13.sp,
                                            lineHeight = 17.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                            color = if (selected) AccentColor else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (option.badge.isNotBlank()) {
                                            Text(
                                                option.badge,
                                                Modifier
                                                    .background(aiOkBg, CircleShape)
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                                color = aiOkInk,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                        }
                                        if (customModel) {
                                            Text(
                                                "自添",
                                                Modifier
                                                    .background(SoftAccent, CircleShape)
                                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                                                color = AccentColor,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    Text(option.note, fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val hasOverride = draft.hasModelOverride(activeProvider.id, option.id)
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            targetId,
                                            Modifier.weight(1f),
                                            fontSize = 11.sp,
                                            color = Muted,
                                            lineHeight = 15.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (hasOverride) {
                                            Text(
                                                "已调参",
                                                Modifier
                                                    .background(SoftAccent, CircleShape)
                                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                                                color = AccentColor,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        IconButton(
                                            onClick = withFeedback {
                                                val saved = draft.customModelFor(activeProvider.id, option.id)
                                                modelEditor = ModelEditorRequest(
                                                    originalModelId = option.id,
                                                    initialModelId = saved?.id ?: option.id,
                                                    initialLabel = saved?.label ?: option.label,
                                                    initialNote = saved?.note ?: option.note,
                                                    initialFree = (saved?.badge ?: option.badge).isNotBlank()
                                                )
                                            },
                                            modifier = Modifier.size(44.dp).testTag("editCustomModel_${option.id}")
                                        ) {
                                            Icon(Glyphs.Pencil, "编辑模型 ${option.label}", Modifier.size(18.dp), tint = AccentColor)
                                        }
                                        IconButton(
                                            onClick = withFeedback { removing = option },
                                            modifier = Modifier.size(44.dp).testTag("removeCustomModel_${option.id}")
                                        ) {
                                            Icon(Glyphs.Close, "删除模型 ${option.label}", Modifier.size(18.dp), tint = Muted)
                                        }
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            Panel {
                Subheading("自定义接口参数")
                Spacer(Modifier.height(6.dp))
                val savedProviderCount = remember(draft) {
                    if (!draft.saveProviderKeysLocally) 0
                    else draft.withCurrentProviderSaved().savedProviders.count { it.value.apiKey.isNotBlank() }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Text("本地分别保存各家 API 配置", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (draft.saveProviderKeysLocally)
                                "已记住 $savedProviderCount 家，切换服务商自动回填各自配置（不跨站串发、不入备份）"
                            else
                                "关闭后只在本机保存当前接口的密钥，切换服务商时清空输入框",
                            color = Muted,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                    Switch(
                        checked = draft.saveProviderKeysLocally,
                        onCheckedChange = { on ->
                            testMessage = null
                            draft = draft.withLocalSaveEnabled(on)
                        },
                        modifier = Modifier.testTag("aiSaveProviderKeysSwitch")
                    )
                }
                if (draft.saveProviderKeysLocally && savedProviderCount > 0) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(
                            onClick = withFeedback {
                                testMessage = null
                                draft = draft.clearSavedProviders().copy(apiKey = "")
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 28.dp).testTag("aiClearSavedProviders")
                        ) {
                            Text("清空本地已存各家密钥", fontSize = 12.sp, color = aiErrInk)
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Line)
                Text("手动更改不同域名或端口时自动清空密钥以防串发。模型名称和费用请以服务商控制台为准。",
                    color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = draft.baseUrl,
                    onValueChange = { url ->
                        testMessage = null
                        val next = draft.withEndpoint(url)
                        draft = next
                        val pid = providerIdForEndpoint(url, next.model, next.customProviders)
                        if (allProviders.any { it.id == pid }) {
                            activeProviderId = pid
                        }
                    },
                    label = { Text("Base URL（HTTPS）") },
                    placeholder = { Text(activeProvider.defaultBaseUrl, color = Muted) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("aiBaseUrl"),
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp)
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = draft.apiKey,
                    onValueChange = {
                        testMessage = null
                        draft = draft.copy(apiKey = it)
                    },
                    label = { Text("API Key") },
                    placeholder = { Text("sk-... 或服务商密钥", color = Muted) },
                    singleLine = true,
                    visualTransformation = if (revealKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        TextButton(
                            onClick = { revealKey = !revealKey },
                            modifier = Modifier.testTag("aiRevealKey")
                        ) {
                            Text(if (revealKey) "隐藏" else "显示", fontSize = 13.sp)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("aiApiKey"),
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (revealKey) KeyboardType.Ascii else KeyboardType.Password
                    ),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp)
                )
                Spacer(Modifier.height(10.dp))
                val typedModel = draft.model.trim()
                val alreadyInActiveList = typedModel.isNotEmpty() && activeProvider.models.any {
                    it.id.equals(typedModel, ignoreCase = true)
                }
                OutlinedTextField(
                    value = draft.model,
                    onValueChange = {
                        testMessage = null
                        draft = draft.copy(model = it)
                    },
                    label = { Text("模型名称（Model ID，支持自由填写）") },
                    placeholder = { Text(activeProvider.models.firstOrNull()?.id ?: "输入 Model ID", color = Muted) },
                    singleLine = true,
                    trailingIcon = if (typedModel.isNotEmpty() && !alreadyInActiveList) {
                        {
                            TextButton(
                                onClick = withFeedback {
                                    draft = draft.addCustomModel(activeProvider.id, typedModel)
                                },
                                modifier = Modifier.testTag("aiQuickSaveModel")
                            ) {
                                Text("加入列表", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    } else null,
                    modifier = Modifier.fillMaxWidth().testTag("aiModel"),
                    shape = RoundedCornerShape(14.dp),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp)
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        enabled = !testing,
                        onClick = withFeedback {
                            val current = draft.sanitized()
                            testing = true
                            testMessage = null
                            testSuccess = null
                            scope.launch {
                                try {
                                    val reply = ChatWritingApi.from(current).testConnection()
                                    if (draft.sanitized() != current) return@launch
                                    testSuccess = true
                                    testMessage = if (current.enabled) reply else "$reply（别忘了打开上方开关启用）"
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    if (draft.sanitized() != current) return@launch
                                    testSuccess = false
                                    testMessage = when (e) {
                                        is WritingFailure -> e.messageForUser
                                        is IOException -> "网络连接失败，请检查网络或代理设置。"
                                        else -> "接口返回格式异常，请核对 Base URL 与模型 ID。"
                                    }
                                } finally {
                                    testing = false
                                }
                            }
                        },
                        modifier = Modifier.testTag("aiTestButton"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (testing) {
                            CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(if (testing) "测试中…" else "测试连接", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        enabled = !fetchingModels,
                        onClick = withFeedback {
                            fetchQuery = ""
                            fetchOnlyFree = false
                            launchFetchModels(force = false)
                        },
                        modifier = Modifier.testTag("aiFetchModelsBottom"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(if (fetchingModels) "拉取中…" else "拉取模型", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "自动兼容 OpenAI 协议（含 OpenRouter / 中转站）与 Anthropic 原生协议",
                    color = Muted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
                testMessage?.let { msg ->
                    val ok = testSuccess == true
                    Spacer(Modifier.height(10.dp))
                    Text(
                        msg,
                        Modifier
                            .fillMaxWidth()
                            .background(if (ok) aiOkBg else aiErrBg, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        color = if (ok) aiOkInk else aiErrInk,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
            }

            Panel {
                var editPerModel by remember { mutableStateOf(true) }
                var overrideResetTick by remember { mutableIntStateOf(0) }
                val activeModelId = draft.model.trim()
                val overrideProviderId = remember(draft.baseUrl, activeModelId, draft.customProviders) {
                    providerIdForEndpoint(draft.baseUrl, activeModelId, draft.customProviders)
                }
                val activeModelOv = remember(draft.modelOverrides, overrideProviderId, activeModelId) {
                    draft.modelOverrideFor(overrideProviderId, activeModelId)
                }
                val hasActiveOverride = !activeModelOv.isEmpty
                val effectiveNow = requestPlan.preferred
                val canEditPerModel = editPerModel && activeModelId.isNotEmpty()
                fun updateActiveOverride(transform: (ModelParamOverride) -> ModelParamOverride) {
                    if (activeModelId.isBlank()) return
                    draft = draft.withModelOverride(overrideProviderId, activeModelId, transform(activeModelOv))
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Subheading("模型预设参数自定义", Modifier.weight(1f))
                    if (canEditPerModel && hasActiveOverride) {
                        TextButton(
                            onClick = withFeedback {
                                draft = draft.resetModelOverride(overrideProviderId, activeModelId)
                                overrideResetTick++
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("resetModelOverride")
                        ) { Text("恢复默认", fontSize = 12.sp) }
                    }
                }
                Text(
                    "单独设置优先于全局默认。切换模型时会保留偏好，自动跳过不支持的参数。",
                    color = Muted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = canEditPerModel,
                        enabled = activeModelId.isNotEmpty(),
                        onClick = withFeedback { editPerModel = true },
                        border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentColor,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            containerColor = Track,
                            labelColor = Muted
                        ),
                        modifier = Modifier.weight(1f).testTag("modelScope_MODEL"),
                        label = {
                            Text(
                                if (activeModelId.isNotEmpty()) "当前模型 · ${activeModelId.take(16)}" else "当前模型",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                    FilterChip(
                        selected = !canEditPerModel,
                        onClick = withFeedback { editPerModel = false },
                        border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentColor,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            containerColor = Track,
                            labelColor = Muted
                        ),
                        modifier = Modifier.testTag("modelScope_GLOBAL"),
                        label = { Text("全局默认", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                    )
                }
                val policy = requestPlan.policy
                if (activeModelId.isNotEmpty()) {
                    Column(
                        Modifier.fillMaxWidth().padding(top = 6.dp).background(SoftAccent, RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("当前模型实际参数", color = AccentColor, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        requestPlan.notice?.let { notice ->
                            Text(notice, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, lineHeight = 20.sp,
                                modifier = Modifier.testTag("modelAdjustmentNotice"))
                        }
                        Text(
                            policy.summary(effectiveNow.reasoningMode),
                            color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, lineHeight = 19.sp,
                            modifier = Modifier.testTag("modelEffectiveSettings")
                        )
                        Text(
                            "精讲 ${policy.limitTokens(effectiveNow.explainMaxTokens)} · 批改 ${policy.limitTokens(effectiveNow.gradeMaxTokens)} tokens" +
                                if (policy.textOnly) " · 仅文字" else "",
                            color = Muted, fontSize = 12.sp, lineHeight = 18.sp, modifier = Modifier.testTag("modelEffectiveTokens")
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("思考模式", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (canEditPerModel) {
                        val inheritSelected = activeModelOv.reasoningMode == null
                        FilterChip(
                            selected = inheritSelected,
                            onClick = withFeedback { updateActiveOverride { it.copy(reasoningMode = null) } },
                            border = null,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SoftAccent,
                                selectedLabelColor = AccentColor,
                                containerColor = Track,
                                labelColor = Muted
                            ),
                            label = { Text("沿用全局(${draft.reasoningMode.label})", fontSize = 12.sp) }
                        )
                    }
                    AiReasoningMode.entries.forEach { mode ->
                        val selected = if (canEditPerModel) activeModelOv.reasoningMode == mode else draft.reasoningMode == mode
                        FilterChip(
                            selected = selected,
                            onClick = withFeedback {
                                if (canEditPerModel) updateActiveOverride { it.copy(reasoningMode = mode) }
                                else draft = draft.copy(reasoningMode = mode)
                            },
                            border = null,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentColor,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                containerColor = Track,
                                labelColor = Muted
                            ),
                            modifier = Modifier.testTag("aiReasoning_${mode.name}"),
                            label = { Text(mode.label, fontSize = 12.sp, fontWeight = FontWeight.Medium) }
                        )
                    }
                }
                Text(
                    (if (canEditPerModel) effectiveNow.reasoningMode else draft.reasoningMode).note,
                    color = Muted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
                key(overrideProviderId, activeModelId, canEditPerModel) {
                    if (!canEditPerModel || !policy.temperatureLocked) {
                        SamplingField(
                            "采样温度", "modelTempInput", temperaturePresetOptions, 0.0..2.0, canEditPerModel,
                            if (canEditPerModel) activeModelOv.temperature else draft.defaultTemperature
                        ) { value ->
                            if (canEditPerModel) updateActiveOverride { it.copy(temperature = value) }
                            else draft = draft.copy(defaultTemperature = value)
                        }
                    }
                    if (!canEditPerModel || !policy.topPLocked) {
                        SamplingField(
                            "核采样 Top P", "modelTopPInput", topPPresetOptions, 0.05..1.0, canEditPerModel,
                            if (canEditPerModel) activeModelOv.topP else draft.defaultTopP
                        ) { value ->
                            if (canEditPerModel) updateActiveOverride { it.copy(topP = value) }
                            else draft = draft.copy(defaultTopP = value)
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = Line)
                Text("学习助手 / AI 精讲最大输出（tokens）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                val currentExplainTokens = if (canEditPerModel) activeModelOv.explainMaxTokens else draft.explainMaxTokens
                var explainTokenInput by remember(canEditPerModel, overrideProviderId, activeModelId, overrideResetTick) {
                    mutableStateOf(currentExplainTokens?.toString().orEmpty())
                }
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (canEditPerModel) {
                        FilterChip(
                            selected = activeModelOv.explainMaxTokens == null,
                            onClick = withFeedback {
                                explainTokenInput = ""
                                updateActiveOverride { it.copy(explainMaxTokens = null) }
                            },
                            border = null,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SoftAccent,
                                selectedLabelColor = AccentColor,
                                containerColor = Track,
                                labelColor = Muted
                            ),
                            label = { Text("沿用全局(${draft.explainMaxTokens})", fontSize = 12.sp) }
                        )
                    }
                    explainMaxTokenOptions.forEach { limit ->
                        val selected = currentExplainTokens == limit
                        FilterChip(
                            selected = selected,
                            onClick = withFeedback {
                                explainTokenInput = limit.toString()
                                if (canEditPerModel) updateActiveOverride { it.copy(explainMaxTokens = limit) }
                                else draft = draft.copy(explainMaxTokens = limit)
                            },
                            border = null,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SoftAccent,
                                selectedLabelColor = AccentColor,
                                containerColor = Track,
                                labelColor = Muted
                            ),
                            modifier = Modifier.testTag("aiExplainTokens_$limit"),
                            label = {
                                Text(
                                    limit.toString(),
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("作文 / 翻译批改最大输出（tokens）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                val currentGradeTokens = if (canEditPerModel) activeModelOv.gradeMaxTokens else draft.gradeMaxTokens
                var gradeTokenInput by remember(canEditPerModel, overrideProviderId, activeModelId, overrideResetTick) {
                    mutableStateOf(currentGradeTokens?.toString().orEmpty())
                }
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (canEditPerModel) {
                        FilterChip(
                            selected = activeModelOv.gradeMaxTokens == null,
                            onClick = withFeedback {
                                gradeTokenInput = ""
                                updateActiveOverride { it.copy(gradeMaxTokens = null) }
                            },
                            border = null,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SoftAccent,
                                selectedLabelColor = AccentColor,
                                containerColor = Track,
                                labelColor = Muted
                            ),
                            label = { Text("沿用全局(${draft.gradeMaxTokens})", fontSize = 12.sp) }
                        )
                    }
                    gradeMaxTokenOptions.forEach { limit ->
                        val selected = currentGradeTokens == limit
                        FilterChip(
                            selected = selected,
                            onClick = withFeedback {
                                gradeTokenInput = limit.toString()
                                if (canEditPerModel) updateActiveOverride { it.copy(gradeMaxTokens = limit) }
                                else draft = draft.copy(gradeMaxTokens = limit)
                            },
                            border = null,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SoftAccent,
                                selectedLabelColor = AccentColor,
                                containerColor = Track,
                                labelColor = Muted
                            ),
                            modifier = Modifier.testTag("aiGradeTokens_$limit"),
                            label = {
                                Text(
                                    limit.toString(),
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("手动填写上限：精讲 512–16384 · 批改 1024–32768", color = Muted, fontSize = 11.5.sp)
                Spacer(Modifier.height(4.dp))
                // A partial number such as "3" must stay editable while the user enters "32768".
                val explainInvalid = explainTokenInput.isNotBlank() && explainTokenInput.trim().toIntOrNull()?.let { it in 512..16384 } != true
                val gradeInvalid = gradeTokenInput.isNotBlank() && gradeTokenInput.trim().toIntOrNull()?.let { it in 1024..32768 } != true
                val stackTokenFields = LocalConfiguration.current.screenWidthDp < 360 || LocalDensity.current.fontScale > 1.15f
                if (stackTokenFields) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = explainTokenInput,
                            isError = explainInvalid,
                            onValueChange = { raw ->
                                explainTokenInput = raw
                                val parsed = raw.trim().toIntOrNull()?.takeIf { it in 512..16384 }
                                if (canEditPerModel) {
                                    if (raw.isBlank() || parsed != null) updateActiveOverride { it.copy(explainMaxTokens = parsed) }
                                } else if (parsed != null) {
                                    draft = draft.copy(explainMaxTokens = parsed)
                                }
                            },
                            label = { Text("精讲上限", maxLines = 1) },
                            placeholder = { Text(draft.explainMaxTokens.toString(), color = Muted) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth().testTag("explainTokenInput"),
                            shape = RoundedCornerShape(12.dp),
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp)
                        )
                        OutlinedTextField(
                            value = gradeTokenInput,
                            isError = gradeInvalid,
                            onValueChange = { raw ->
                                gradeTokenInput = raw
                                val parsed = raw.trim().toIntOrNull()?.takeIf { it in 1024..32768 }
                                if (canEditPerModel) {
                                    if (raw.isBlank() || parsed != null) updateActiveOverride { it.copy(gradeMaxTokens = parsed) }
                                } else if (parsed != null) {
                                    draft = draft.copy(gradeMaxTokens = parsed)
                                }
                            },
                            label = { Text("批改上限", maxLines = 1) },
                            placeholder = { Text(draft.gradeMaxTokens.toString(), color = Muted) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth().testTag("gradeTokenInput"),
                            shape = RoundedCornerShape(12.dp),
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp)
                        )
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = explainTokenInput,
                            isError = explainInvalid,
                            onValueChange = { raw ->
                                explainTokenInput = raw
                                val parsed = raw.trim().toIntOrNull()?.takeIf { it in 512..16384 }
                                if (canEditPerModel) {
                                    if (raw.isBlank() || parsed != null) updateActiveOverride { it.copy(explainMaxTokens = parsed) }
                                } else if (parsed != null) {
                                    draft = draft.copy(explainMaxTokens = parsed)
                                }
                            },
                            label = { Text("精讲上限", maxLines = 1) },
                            placeholder = { Text(draft.explainMaxTokens.toString(), color = Muted) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f).testTag("explainTokenInput"),
                            shape = RoundedCornerShape(12.dp),
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp)
                        )
                        OutlinedTextField(
                            value = gradeTokenInput,
                            isError = gradeInvalid,
                            onValueChange = { raw ->
                                gradeTokenInput = raw
                                val parsed = raw.trim().toIntOrNull()?.takeIf { it in 1024..32768 }
                                if (canEditPerModel) {
                                    if (raw.isBlank() || parsed != null) updateActiveOverride { it.copy(gradeMaxTokens = parsed) }
                                } else if (parsed != null) {
                                    draft = draft.copy(gradeMaxTokens = parsed)
                                }
                            },
                            label = { Text("批改上限", maxLines = 1) },
                            placeholder = { Text(draft.gradeMaxTokens.toString(), color = Muted) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f).testTag("gradeTokenInput"),
                            shape = RoundedCornerShape(12.dp),
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp)
                        )
                    }
                }
                if (explainInvalid || gradeInvalid) {
                    Text("请输入标注范围内的整数。当前仍使用上次的有效设置。", color = DangerInk, fontSize = 12.sp)
                }
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = Line)
                if (canEditPerModel) {
                    Text("输出截断时自动续写", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(null to "沿用全局", true to "开启", false to "关闭").forEach { (choice, label) ->
                            val selected = activeModelOv.autoContinueOnTruncate == choice
                            FilterChip(
                                selected = selected,
                                onClick = withFeedback { updateActiveOverride { it.copy(autoContinueOnTruncate = choice) } },
                                border = null,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SoftAccent,
                                    selectedLabelColor = AccentColor,
                                    containerColor = Track,
                                    labelColor = Muted
                                ),
                                label = { Text(label, fontSize = 12.sp) }
                            )
                        }
                    }
                } else {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("输出截断时自动续写", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "当助手或精讲触达上限被截断时自动补全一次（最多续写 1 次）",
                                color = Muted,
                                fontSize = 12.sp,
                                lineHeight = 17.sp
                            )
                        }
                        Switch(
                            checked = draft.autoContinueOnTruncate,
                            onCheckedChange = { draft = draft.copy(autoContinueOnTruncate = it) },
                            modifier = Modifier.testTag("aiAutoContinueSwitch")
                        )
                    }
                }
            }

            Panel {
                Subheading("作文 / 翻译批改上传内容（默认开启）")
                Spacer(Modifier.height(4.dp))
                Text(
                    "请求在线 AI 批改作文和翻译时，可控制是否附带评分标准、参考范文，并填写自定义附加批改要求。",
                    color = Muted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Text("上传本题评分标准", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "附带四六级官方五档 15 分制细则、词数要求与写作思路要点",
                            color = Muted,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                    Switch(
                        checked = draft.includeRubric,
                        onCheckedChange = { draft = draft.copy(includeRubric = it) },
                        modifier = Modifier.testTag("aiIncludeRubricSwitch")
                    )
                }
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = Line)
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Text("上传本题参考范文 / 译文", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "附带试卷参考范文或译文作为评分与信息完整度对照锚点（关闭可减少 Token 消耗）",
                            color = Muted,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                    Switch(
                        checked = draft.includeReference,
                        onCheckedChange = { draft = draft.copy(includeReference = it) },
                        modifier = Modifier.testTag("aiIncludeReferenceSwitch")
                    )
                }
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = Line)
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("自定义批改附加要求（可选）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    if (draft.customGradeInstruction.isNotBlank()) {
                        TextButton(
                            onClick = withFeedback { draft = draft.copy(customGradeInstruction = "") },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 28.dp)
                        ) {
                            Text("清空", fontSize = 12.sp)
                        }
                    }
                }
                OutlinedTextField(
                    value = draft.customGradeInstruction,
                    onValueChange = { draft = draft.copy(customGradeInstruction = it.take(AI_PROMPT_LIMIT)) },
                    supportingText = { Text("${draft.customGradeInstruction.length} / $AI_PROMPT_LIMIT") },
                    placeholder = { Text("例如：请重点指出中式英语与时态错误，并用更温和的语气点评", color = Muted, fontSize = 12.sp) },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("aiCustomGradePrompt"),
                    shape = RoundedCornerShape(14.dp),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 19.sp)
                )
            }

            Panel {
                Subheading("客观题 AI 精讲上传内容（默认开启）")
                Spacer(Modifier.height(4.dp))
                Text(
                    "单题触发 AI 精讲时，可自由开关发送给模型的各个信息区块，也可在发题前点「调整发送」手动修改正文。",
                    color = Muted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Text("上传阅读原文 / 对应段落", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "选词填空、长篇匹配与仔细阅读附带原文上下文；关闭可大幅减少 Token 消耗",
                            color = Muted,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                    Switch(
                        checked = draft.includeExplainPassage,
                        onCheckedChange = { draft = draft.copy(includeExplainPassage = it) },
                        modifier = Modifier.testTag("aiExplainPassageSwitch")
                    )
                }
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = Line)
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Text("上传我的作答选项", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "附带本题作答情况，便于 AI 针对错选干扰项定向纠错",
                            color = Muted,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                    Switch(
                        checked = draft.includeExplainUserAnswer,
                        onCheckedChange = { draft = draft.copy(includeExplainUserAnswer = it) },
                        modifier = Modifier.testTag("aiExplainUserAnsSwitch")
                    )
                }
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = Line)
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            "长篇匹配附带误选段落对比",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (draft.includeExplainUserAnswer) MaterialTheme.colorScheme.onSurface else Muted
                        )
                        Text(
                            if (draft.includeExplainUserAnswer) "长篇匹配答错时一并上传所选段落原文，让 AI 对比正误段落差异"
                            else "需先开启「上传我的作答选项」才会生效",
                            color = Muted,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                    Switch(
                        checked = draft.includeExplainWrongParagraph && draft.includeExplainUserAnswer,
                        enabled = draft.includeExplainUserAnswer,
                        onCheckedChange = { draft = draft.copy(includeExplainWrongParagraph = it) },
                        modifier = Modifier.testTag("aiExplainWrongParaSwitch")
                    )
                }
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = Line)
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Text("上传本题内置参考要点", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "附带题库中文解析要点作为参考锚点（听力无音频时建议开启）；关闭则由 AI 独立分析",
                            color = Muted,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                    Switch(
                        checked = draft.includeExplainHint,
                        onCheckedChange = { draft = draft.copy(includeExplainHint = it) },
                        modifier = Modifier.testTag("aiExplainHintSwitch")
                    )
                }
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = Line)
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("自定义精讲指令（留空用默认）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (draft.customExplainInstruction.isBlank()) {
                            TextButton(
                                onClick = withFeedback { draft = draft.copy(customExplainInstruction = defaultExplainSystemPrompt()) },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                modifier = Modifier.heightIn(min = 28.dp)
                            ) {
                                Text("载入默认模板", fontSize = 12.sp)
                            }
                        } else {
                            TextButton(
                                onClick = withFeedback { draft = draft.copy(customExplainInstruction = "") },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                modifier = Modifier.heightIn(min = 28.dp)
                            ) {
                                Text("恢复默认", fontSize = 12.sp)
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = draft.customExplainInstruction,
                    onValueChange = { draft = draft.copy(customExplainInstruction = it.take(AI_PROMPT_LIMIT)) },
                    supportingText = { Text("${draft.customExplainInstruction.length} / $AI_PROMPT_LIMIT") },
                    placeholder = { Text("留空则使用内置精讲模板；可点右上角「载入默认模板」直接修改", color = Muted, fontSize = 12.sp) },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("aiCustomExplainPrompt"),
                    shape = RoundedCornerShape(14.dp),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 19.sp)
                )
            }

            Text(
                "密钥保存在本机应用私有存储中。测试连接、在线批改和 AI 精讲会把密钥发送至你设置的接口。请仅使用可信服务。",
                color = Muted,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
            )
        }

        HorizontalDivider(color = Line)
        Surface(color = CardSurface, shadowElevation = if (LocalDark.current) 0.dp else 4.dp) {
            Row(
                Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = withFeedback(back),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("取消", fontWeight = FontWeight.Medium)
                }
                Button(
                    onClick = withFeedback {
                        onSave(draft.sanitized().let { it.copy(openRouterModels = it.routerModelsToSave()) })
                        back()
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("saveAiConfig")
                ) {
                    Text("保存配置", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (showAddProviderDialog) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("https://") }
        var modelId by remember { mutableStateOf("") }
        val parsedUrl = url.trim().toHttpUrlOrNull()
        val urlValid = parsedUrl != null && parsedUrl.isHttps &&
            parsedUrl.username.isEmpty() && parsedUrl.password.isEmpty() &&
            parsedUrl.query == null && parsedUrl.fragment == null
        val urlErrorText = if (url.trim().length > 8 && !urlValid) {
            "请填写合法的 HTTPS 地址，不要包含账号密码、查询参数或 # 片段。"
        } else null
        AlertDialog(
            onDismissRequest = { showAddProviderDialog = false },
            title = { Text("添加自定义 API 接口") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("添加后会出现在上方服务商预设中，并支持独立本地保存密钥与模型列表。", color = Muted, fontSize = 12.sp)
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(24) },
                        label = { Text("接口名称") },
                        placeholder = { Text("例如：OpenRouter / 我的中转站") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("customProviderName")
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it.take(240) },
                        label = { Text("Base URL（必须 https://）") },
                        placeholder = { Text("https://api.example.com/v1/") },
                        isError = urlErrorText != null,
                        supportingText = urlErrorText?.let { msg -> { Text(msg, color = DangerInk, fontSize = 11.sp) } },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("customProviderUrl")
                    )
                    OutlinedTextField(
                        value = modelId,
                        onValueChange = { modelId = it.take(120) },
                        label = { Text("常用模型 ID（选填）") },
                        placeholder = { Text("例如：glm-5.4 / deepseek-v3") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("customProviderModel")
                    )
                    if (draft.customProviders.size >= CUSTOM_PROVIDER_LIMIT) {
                        Text("最多保存 $CUSTOM_PROVIDER_LIMIT 个自定义供应商，删除一个后可继续添加。", color = DangerInk)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank() && urlValid && draft.customProviders.size < CUSTOM_PROVIDER_LIMIT,
                    onClick = withFeedback {
                        val next = draft.addCustomProvider(name, url, modelId)
                        draft = next
                        activeProviderId = next.matchedProviderPreset().id
                        tierFilter = ModelTierFilter.ALL
                        testMessage = null
                        showAddProviderDialog = false
                    },
                    modifier = Modifier.testTag("confirmAddProvider")
                ) { Text("添加") }
            },
            dismissButton = {
                TextButton(onClick = withFeedback { showAddProviderDialog = false }) { Text("取消") }
            }
        )
    }

    if (showFetchModelsDialog) {
        val targetUrl = effectiveBaseUrlForActive()
        val hasFreeRemote = remember(fetchedModels) { fetchedModels.any { it.isFree } }
        val filteredRemote = remember(fetchedModels, fetchQuery, fetchOnlyFree) {
            val q = fetchQuery.trim().lowercase()
            fetchedModels.filter { item ->
                (!fetchOnlyFree || item.isFree) && (
                    q.isEmpty() ||
                        item.id.lowercase().contains(q) ||
                        item.name.lowercase().contains(q) ||
                        item.description.lowercase().contains(q)
                    )
            }
        }
        AlertDialog(
            onDismissRequest = { closeCatalogue() },
            title = {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("${activeProvider.name} 在线模型列表", fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(
                        enabled = !fetchingModels,
                        onClick = withFeedback { launchFetchModels(force = true) },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        modifier = Modifier.heightIn(min = 28.dp).testTag("aiRefreshRemoteModels")
                    ) { Text("刷新", fontSize = 12.sp) }
                }
            },
            text = {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        targetUrl,
                        color = Muted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    when {
                        fetchingModels -> {
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 24.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text("正在联网拉取模型列表…", fontSize = 13.sp, color = Muted)
                            }
                        }
                        fetchModelsError != null -> {
                            Column(
                                Modifier.fillMaxWidth()
                                    .background(aiErrBg, RoundedCornerShape(12.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(fetchModelsError.orEmpty(), color = aiErrInk, fontSize = 12.5.sp, lineHeight = 18.sp)
                                OutlinedButton(
                                    onClick = withFeedback { launchFetchModels(force = true) },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                ) { Text("重新拉取", fontSize = 12.sp) }
                            }
                        }
                        else -> {
                            val freeCount = remember(fetchedModels) { fetchedModels.count { it.isFree } }
                            Text(
                                if (freeCount > 0) "共拉取 ${fetchedModels.size} 个模型（含 $freeCount 个免费），点击即切换，点「收藏」可加到常用并自定义备注"
                                else "共拉取 ${fetchedModels.size} 个模型，点击即可切换，点「收藏」可加到常用并自定义备注",
                                color = Muted,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp
                            )
                            OutlinedTextField(
                                value = fetchQuery,
                                onValueChange = { fetchQuery = it },
                                placeholder = { Text("搜索模型 ID 或名称，如 gemini / claude / free", color = Muted, fontSize = 12.sp) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("aiRemoteModelSearch"),
                                shape = RoundedCornerShape(12.dp),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp)
                            )
                            if (hasFreeRemote) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilterChip(
                                        selected = !fetchOnlyFree,
                                        onClick = withFeedback { fetchOnlyFree = false },
                                        border = null,
                                        label = { Text("全部 (${fetchedModels.size})", fontSize = 11.5.sp) }
                                    )
                                    FilterChip(
                                        selected = fetchOnlyFree,
                                        onClick = withFeedback { fetchOnlyFree = true },
                                        border = null,
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = aiOkBg,
                                            selectedLabelColor = aiOkInk,
                                            containerColor = Track,
                                            labelColor = Muted
                                        ),
                                        modifier = Modifier.testTag("aiRemoteOnlyFree"),
                                        label = { Text("仅免费 ($freeCount)", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) }
                                    )
                                }
                            }
                            if (filteredRemote.isEmpty()) {
                                Text("没有匹配「$fetchQuery」的模型，请换个关键词试试。", color = Muted, fontSize = 12.5.sp, modifier = Modifier.padding(vertical = 12.dp))
                            } else {
                                LazyColumn(
                                    Modifier.fillMaxWidth().heightIn(max = 330.dp).testTag("aiRemoteModelList"),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    items(filteredRemote, key = { it.id }) { item ->
                                        val isCurrent = draft.model.trim().equals(item.id, ignoreCase = true)
                                        val isSavedCustom = draft.isCustomModel(activeProvider.id, item.id)
                                        Row(
                                            Modifier.fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(if (isCurrent) SoftAccent else CardSubtle)
                                                .border(
                                                    1.dp,
                                                    if (isCurrent) AccentColor else Line,
                                                    RoundedCornerShape(12.dp)
                                                )
                                                .clickable(onClick = withFeedback {
                                                    testMessage = null
                                                    draft = applyEndpointPreservingBlankDefault(targetUrl).copy(model = item.id)
                                                    closeCatalogue()
                                                })
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(Modifier.weight(1f).padding(end = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                    Text(
                                                        item.name.ifBlank { item.id },
                                                        fontSize = 13.sp,
                                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                                                        color = if (isCurrent) AccentColor else MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false)
                                                    )
                                                    if (item.isFree) {
                                                        Text(
                                                            "免费",
                                                            Modifier.background(aiOkBg, CircleShape).padding(horizontal = 5.dp, vertical = 1.dp),
                                                            color = aiOkInk,
                                                            fontSize = 9.5.sp,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                }
                                                Text(
                                                    item.id,
                                                    fontSize = 11.sp,
                                                    color = Muted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (item.description.isNotBlank()) {
                                                    Text(
                                                        item.description,
                                                        fontSize = 10.5.sp,
                                                        color = Muted.copy(alpha = 0.85f),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                            TextButton(
                                                onClick = withFeedback {
                                                    val existing = activeProvider.models.firstOrNull { it.id.equals(item.id, true) }
                                                    modelEditor = if (existing != null) {
                                                        ModelEditorRequest(
                                                            originalModelId = existing.id,
                                                            initialModelId = existing.id,
                                                            initialLabel = existing.label,
                                                            initialNote = existing.note,
                                                            initialFree = existing.badge.isNotBlank()
                                                        )
                                                    } else {
                                                        ModelEditorRequest(
                                                            originalModelId = null,
                                                            initialModelId = item.id,
                                                            initialLabel = item.name.take(32),
                                                            initialNote = item.description.take(36),
                                                            initialFree = item.isFree
                                                        )
                                                    }
                                                },
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                                modifier = Modifier.heightIn(min = 28.dp)
                                            ) {
                                                Text(if (isSavedCustom) "改备注" else "+ 收藏", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = withFeedback { closeCatalogue() }) { Text("关闭") }
            }
        )
    }

    if (resetList || removing != null) {
        val item = removing
        fun closeConfirmation() { resetList = false; removing = null }
        AlertDialog(
            onDismissRequest = { closeConfirmation() },
            title = { Text(if (item == null) "恢复默认模型列表？" else "移除模型？") },
            text = {
                Text(if (item == null)
                    "将恢复「${activeProvider.name}」的初始模型和免费标签，移除本接口新增的模型和备注。保留 API Key、参数和其他接口。"
                else "从「${activeProvider.name}」移除 ${item.label} 和该模型的参数。若正在使用，请重新选择模型。")
            },
            confirmButton = {
                TextButton(onClick = withFeedback {
                    draft = if (item == null) draft.resetModelList(activeProvider.id)
                        else draft.removeCustomModel(activeProvider.id, item.id)
                    tierFilter = ModelTierFilter.ALL
                    testMessage = null
                    closeConfirmation()
                }, modifier = Modifier.testTag("confirmModelChange")) { Text(if (item == null) "恢复默认" else "移除") }
            },
            dismissButton = { TextButton(onClick = { closeConfirmation() }) { Text("取消") } }
        )
    }

    modelEditor?.let { req ->
        val isEditing = req.originalModelId != null
        var modelId by remember(req) { mutableStateOf(req.initialModelId) }
        var label by remember(req) { mutableStateOf(req.initialLabel) }
        var note by remember(req) { mutableStateOf(req.initialNote) }
        var markFree by remember(req) { mutableStateOf(req.initialFree) }
        val collision = activeProvider.models.any {
            it.id.equals(modelId.trim(), true) && !it.id.equals(req.originalModelId, true)
        }
        AlertDialog(
            onDismissRequest = { modelEditor = null },
            title = {
                Text(if (isEditing) "编辑模型名称与备注" else "添加模型到「${activeProvider.name}」")
            },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        if (isEditing) "可随时修改显示名称、备注、免费标记或模型 ID，已调参数会自动保留。"
                        else "添加后可在「${activeProvider.name}」的预设卡片中一键点选，并可随时修改名称和备注。",
                        color = Muted,
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = modelId,
                        isError = collision,
                        supportingText = { if (collision) Text("该模型已在列表中，请点铅笔编辑") },
                        onValueChange = { modelId = it.take(120) },
                        label = { Text("模型 ID（必填）") },
                        placeholder = { Text("例如：google/gemini-2.5-flash / glm-5.4") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("customModelId")
                    )
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it.take(32) },
                        label = { Text("显示名称（选填）") },
                        placeholder = { Text("例如：主力写作 / 免费快译（留空显示模型 ID）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("customModelLabel")
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it.take(36) },
                        label = { Text("备注说明（选填）") },
                        placeholder = { Text("例如：OpenRouter 免费 / 适合作文精批") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("customModelNote")
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("标记为免费模型", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Switch(
                            checked = markFree,
                            onCheckedChange = { markFree = it },
                            modifier = Modifier.testTag("customModelFreeSwitch")
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = modelId.isNotBlank() && !collision,
                    onClick = withFeedback {
                        val badge = if (markFree) "免费" else ""
                        draft = if (isEditing) {
                            draft.updateCustomModel(
                                providerId = activeProvider.id,
                                originalModelId = req.originalModelId!!,
                                newModelId = modelId,
                                label = label,
                                note = note,
                                badge = badge
                            )
                        } else {
                            draft.addCustomModel(
                                providerId = activeProvider.id,
                                modelId = modelId,
                                label = label,
                                note = note,
                                badge = badge
                            )
                        }
                        tierFilter = ModelTierFilter.ALL
                        testMessage = null
                        modelEditor = null
                    },
                    modifier = Modifier.testTag("confirmAddModel")
                ) { Text(if (isEditing) "保存修改" else "添加到列表") }
            },
            dismissButton = {
                TextButton(onClick = withFeedback { modelEditor = null }) { Text("取消") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SamplingField(
    label: String,
    tag: String,
    presets: List<Double?>,
    range: ClosedFloatingPointRange<Double>,
    perModel: Boolean,
    current: Double?,
    update: (Double?) -> Unit
) {
    var raw by remember { mutableStateOf(current?.toString().orEmpty()) }
    // Keep the decimal separator and cursor intact while typing. A reset can still replace the value.
    LaunchedEffect(current) {
        if (raw.toDoubleOrNull() != current) raw = current?.toString().orEmpty()
    }
    val invalid = raw.isNotBlank() && raw.toDoubleOrNull()?.let { it in range } != true
    val fallback = if (perModel) "沿用全局" else "服务商默认"
    val limits = "${range.start}–${range.endInclusive}"
    HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Line)
    OutlinedTextField(
        value = raw,
        onValueChange = { value ->
            raw = value.trim().replace(',', '.')
            if (raw.isBlank()) update(null) else raw.toDoubleOrNull()?.takeIf { it in range }?.let(update)
        },
        modifier = Modifier.fillMaxWidth().testTag(tag),
        singleLine = true,
        label = { Text("$label  ·  $limits") },
        placeholder = { Text(fallback) },
        isError = invalid,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        shape = RoundedCornerShape(12.dp)
    )
    if (invalid) Text("请输入 $limits 内的值。当前仍使用上次的有效设置。", color = DangerInk, fontSize = 12.sp)
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        presets.forEach { option ->
            FilterChip(
                selected = current == option,
                onClick = withFeedback {
                    raw = option?.toString().orEmpty()
                    update(option)
                },
                label = { Text(option?.toString() ?: fallback, fontSize = 12.sp) },
                border = null,
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = SoftAccent, selectedLabelColor = AccentColor,
                    containerColor = Track, labelColor = Muted
                )
            )
        }
    }
}
