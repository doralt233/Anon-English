package com.anonenglish.app.ui

import android.content.Context
import com.anonenglish.app.data.onWifi
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anonenglish.app.AnonApplication
import com.anonenglish.app.data.ListeningCacheOverview
import com.anonenglish.app.data.ListeningTrackItem
import com.anonenglish.app.data.TrackCacheStatus
import com.anonenglish.app.data.formatStorageBytes
import com.anonenglish.app.data.local.BackupOptions
import com.anonenglish.app.model.*
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import com.anonenglish.app.updater.UpdateUiState
import com.anonenglish.app.viewmodel.StudyState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * Shared scaffold for the modular settings hierarchy.
 * Uses a consistent 4dp spacing scale, centered max-600dp column for phones & tablets,
 * safe-area bottom inset padding, and an explicit top-level back action that pops one level.
 */
@Composable
internal fun SettingsScaffold(
    title: String,
    subtitle: String? = null,
    backLabel: String = "返回",
    back: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        Modifier.fillMaxSize().navigationBarsPadding().imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AppTopBar(
            title = title,
            subtitle = subtitle,
            backLabel = backLabel,
            backTag = "settingsBack",
            back = back
        )
        Column(
            Modifier.widthIn(max = 600.dp).fillMaxWidth().weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            content = content
        )
    }
}

@Composable
private fun SettingsSectionHeader(title: String) {
    Text(
        title,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        color = AccentColor,
        letterSpacing = 0.3.sp,
        modifier = Modifier.padding(start = 6.dp, bottom = 8.dp)
    )
}

@Composable
private fun SettingsGroupCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = CardSurface,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, Line),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
private fun SettingsRowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 66.dp, end = 16.dp),
        color = Line.copy(alpha = 0.75f)
    )
}

@Composable
private fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badge: String? = null,
    tag: String? = null,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .let { if (tag != null) it.testTag(tag) else it }
            .clickable(onClick = withFeedback(onClick))
            .heightIn(min = 66.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(SoftAccent),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, Modifier.size(20.dp), tint = AccentColor)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    title,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!badge.isNullOrBlank()) {
                    Text(
                        badge,
                        Modifier
                            .clip(CircleShape)
                            .background(SoftAccent)
                            .padding(horizontal = 7.dp, vertical = 1.dp),
                        color = AccentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
            Text(
                subtitle,
                fontSize = 12.5.sp,
                color = Muted,
                lineHeight = 17.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(Glyphs.ChevronRight, null, Modifier.size(18.dp), tint = Muted)
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    tag: String? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = withFeedback { onCheckedChange(!checked) })
            .heightIn(min = 60.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, fontSize = 12.sp, color = Muted, lineHeight = 17.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = if (tag != null) Modifier.testTag(tag) else Modifier
        )
    }
}

@Composable
fun SettingsHubScreen(
    state: StudyState,
    style: Style,
    themeMode: ThemeMode,
    accent: Accent,
    aiConfig: AiConfig,
    speech: EnglishSpeech,
    loadExamPapers: (Level) -> List<ExamPaper>,
    updateState: UpdateUiState?,
    openAppearance: () -> Unit,
    openAudio: () -> Unit,
    openListeningCache: () -> Unit,
    openStudyPlan: () -> Unit,
    openAiSettings: () -> Unit,
    openBackup: () -> Unit,
    openAbout: () -> Unit,
    back: () -> Unit
) {
    val context = LocalContext.current
    val library = LocalLibrary.current
    val readingStyle by library.style.collectAsStateWithLifecycle()
    val voiceDiag by speech.diagnostics.collectAsStateWithLifecycle()
    val listeningCache = remember(context) { (context.applicationContext as AnonApplication).listeningAudioCache }
    val cacheOverview by listeningCache.overview.collectAsStateWithLifecycle()

    LaunchedEffect(listeningCache) {
        withContext(Dispatchers.IO) {
            val cet4 = runCatching { loadExamPapers(Level.CET4) }.getOrDefault(emptyList())
            val cet6 = runCatching { loadExamPapers(Level.CET6) }.getOrDefault(emptyList())
            listeningCache.ensureCatalogLoaded(cet4, cet6)
        }
    }

    val reminderOn = remember {
        context.getSharedPreferences("study_daily", Context.MODE_PRIVATE).getBoolean("on", false)
    }

    SettingsScaffold(
        title = "设置",
        subtitle = "外观、语音、学习计划与数据",
        back = back
    ) {
        Column {
            SettingsSectionHeader("个性与体验")
            SettingsGroupCard {
                SettingsNavRow(
                    icon = if (style == Style.PINK) Glyphs.Ribbon else Glyphs.Guitar,
                    title = "外观与显示",
                    subtitle = "${style.title} · ${themeMode.title} · ${faceOptions.getOrElse(readingStyle.face) { "系统字体" }} · ${readingStyle.size}%",
                    tag = "settingsEntry_appearance",
                    onClick = openAppearance
                )
                SettingsRowDivider()
                SettingsNavRow(
                    icon = Glyphs.Sound,
                    title = "语音与发音源",
                    subtitle = if (voiceDiag.onlineEnabled) {
                        "${accent.label} · 首选 ${voiceDiag.selectedSourceName} · 已缓存 ${voiceDiag.onlineCacheCount} 条"
                    } else if (voiceDiag.onlineCacheCount > 0) {
                        "${accent.label} · 优先系统语音 · 已存 ${voiceDiag.onlineCacheCount} 条离线发音"
                    } else {
                        "${accent.label} · 优先系统 TTS 语音"
                    },
                    tag = "settingsEntry_audio",
                    onClick = openAudio
                )
                SettingsRowDivider()
                val cacheSubtitle = when {
                    cacheOverview.activeDownloads > 0 ->
                        "正在下载 ${cacheOverview.activeDownloads} 套 · 已缓存 ${cacheOverview.downloadedCount}/${cacheOverview.totalCount} 套"
                    cacheOverview.totalCount > 0 && cacheOverview.downloadedCount > 0 ->
                        "已离线 ${cacheOverview.downloadedCount} / ${cacheOverview.totalCount} 套 · 占用 ${formatStorageBytes(cacheOverview.totalBytes)}"
                    cacheOverview.totalCount > 0 ->
                        "共 ${cacheOverview.totalCount} 套真题原声可按套下载，地铁弱网免缓冲"
                    else -> "按套下载四六级真题听力原声，离线秒播"
                }
                SettingsNavRow(
                    icon = Glyphs.Download,
                    title = "真题听力离线缓存",
                    subtitle = cacheSubtitle,
                    badge = if (cacheOverview.downloadedCount > 0) "${cacheOverview.downloadedCount}/${cacheOverview.totalCount}" else null,
                    tag = "settingsEntry_listening_cache",
                    onClick = openListeningCache
                )
            }
        }

        Column {
            SettingsSectionHeader("学习与 AI")
            SettingsGroupCard {
                SettingsNavRow(
                    icon = Glyphs.Calendar,
                    title = "学习计划与提醒",
                    subtitle = "每日 ${state.dailyGoal} 词 · ${if (state.randomOrderEnabled) "每日随机抽取已开" else "顺序学习"} · 提醒${if (reminderOn) "已开" else "已关"}",
                    tag = "settingsEntry_study",
                    onClick = openStudyPlan
                )
                SettingsRowDivider()
                SettingsNavRow(
                    icon = Glyphs.SparkPick,
                    title = "AI 服务与学习助手",
                    subtitle = if (aiConfig.isOnlineReady) "已启用 · 模型 ${aiConfig.model}"
                    else "当前为离线规则模拟，可配置各家接口、模型与提示词",
                    badge = if (aiConfig.isOnlineReady) "已启用" else null,
                    tag = "settingsEntry_ai",
                    onClick = openAiSettings
                )
            }
        }

        Column {
            SettingsSectionHeader("数据与系统")
            SettingsGroupCard {
                SettingsNavRow(
                    icon = Glyphs.Backup,
                    title = "数据备份与恢复",
                    subtitle = "导出或恢复学习进度、生词、草稿、显示偏好与非密钥模型备注",
                    tag = "settingsEntry_backup",
                    onClick = openBackup
                )
                SettingsRowDivider()
                val verText = updateState?.currentVersion?.let { "当前 $it" } ?: "版本信息"
                SettingsNavRow(
                    icon = Glyphs.Info,
                    title = "更新与使用帮助",
                    subtitle = "$verText · 在线检查新版本、发布页与新手教程",
                    badge = if (updateState?.promptRelease != null) "有新版" else null,
                    tag = "settingsEntry_about",
                    onClick = openAbout
                )
            }
        }
    }
}

@Composable
private fun StatusPill(text: String) {
    Surface(
        shape = CircleShape,
        color = SoftAccent,
        border = BorderStroke(1.dp, AccentColor.copy(alpha = 0.22f))
    ) {
        Text(
            text,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
fun AppearanceSettingsScreen(
    style: Style,
    changeStyle: (Style) -> Unit,
    themeMode: ThemeMode,
    changeThemeMode: (ThemeMode) -> Unit,
    back: () -> Unit
) {
    val context = LocalContext.current
    val library = LocalLibrary.current
    val reading by library.style.collectAsStateWithLifecycle()
    val planPrefs = remember { context.getSharedPreferences("plan", Context.MODE_PRIVATE) }
    var showCompanion by remember { mutableStateOf(planPrefs.getBoolean("anon_companion_enabled", true)) }
    val isDark = LocalDark.current

    SettingsScaffold(
        title = "外观与显示",
        subtitle = "主题配色、暗色模式、字体字色与首页卡片",
        back = back
    ) {
        Column {
            SettingsSectionHeader("主题与明暗")
            SettingsGroupCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("界面配色", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Row(
                        Modifier.fillMaxWidth().selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Style.entries.forEach { item ->
                            val selected = style == item
                            val borderColor by animateColorAsState(
                                if (selected) AccentColor else Line,
                                tween(180),
                                label = "styleBorder"
                            )
                            val containerBg by animateColorAsState(
                                if (selected) SoftAccent else CardSubtle,
                                tween(180),
                                label = "styleBg"
                            )
                            val swatchTint = if (item == Style.PINK) Color(0xFFE86699) else Color(0xFF2B9C7F)
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = containerBg,
                                border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(16.dp))
                                    .selectable(selected, role = Role.RadioButton, onClick = withFeedback { changeStyle(item) })
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        Modifier.size(30.dp).background(
                                            if (isDark) {
                                                if (item == Style.PINK) Color(0xFF3E2231) else Color(0xFF193530)
                                            } else {
                                                if (item == Style.PINK) Color(0xFFFFEAF2) else Color(0xFFE3F7F1)
                                            },
                                            CircleShape
                                        ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            if (item == Style.PINK) Glyphs.Ribbon else Glyphs.Guitar,
                                            null,
                                            Modifier.size(16.dp),
                                            tint = swatchTint
                                        )
                                    }
                                    Text(
                                        item.title,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 14.5.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (selected) {
                                        Icon(Glyphs.Check, null, Modifier.size(16.dp), tint = AccentColor)
                                    }
                                }
                            }
                        }
                    }

                    Text("显示模式", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Row(
                        Modifier.fillMaxWidth().selectableGroup().background(Track, CircleShape).padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            val selected = mode == themeMode
                            val bg by animateColorAsState(
                                if (selected) AccentColor else Color.Transparent,
                                tween(180),
                                label = "themeModeBg"
                            )
                            Box(
                                Modifier
                                    .weight(1f)
                                    .clip(CircleShape)
                                    .background(bg)
                                    .selectable(selected, role = Role.RadioButton, onClick = withFeedback { changeThemeMode(mode) })
                                    .heightIn(min = 40.dp)
                                    .testTag("themeMode_${mode.name}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    mode.title,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else Muted,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }

        Column {
            SettingsSectionHeader("阅读排版与字色")
            SettingsGroupCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(CardSubtle)
                            .border(1.dp, Line, RoundedCornerShape(14.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("实时文字预览", fontSize = 11.5.sp, color = AccentColor, fontWeight = FontWeight.Bold)
                        Text("A little practice every day.", fontSize = 19.sp, lineHeight = 27.sp)
                        Text("每天练一点，日积月累就有收获。", lineHeight = 23.sp)
                    }

                    Column {
                        Text("字体", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        faceOptions.forEachIndexed { index, label ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClick = withFeedback {
                                        library.appearance(reading.copy(face = index, customCountdownFace = true))
                                    })
                                    .heightIn(min = 46.dp)
                                    .padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = reading.face == index, onClick = null)
                                Text(label, Modifier.padding(start = 10.dp), fontSize = 14.5.sp)
                            }
                        }
                        Text("两款 Noto 字体均随应用提供，采用 SIL OFL 1.1 许可。", fontSize = 12.sp, color = Muted)
                    }

                    HorizontalDivider(color = Line.copy(alpha = 0.7f))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("正文字色", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (isDark) "已同步暗色实色预览" else "浅色实色预览",
                                fontSize = 11.5.sp,
                                color = Muted
                            )
                        }
                        inkOptions.indices.toList().chunked(3).forEach { ids ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ids.forEach { i ->
                                    val (label, _) = inkOptions[i]
                                    val color = resolveInkColor(i, isDark, MaterialTheme.colorScheme.onSurface)
                                    val selected = reading.ink == i
                                    Column(
                                        Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(if (selected) SoftAccent else CardSubtle)
                                            .border(
                                                if (selected) 1.5.dp else 1.dp,
                                                if (selected) AccentColor else Line,
                                                RoundedCornerShape(14.dp)
                                            )
                                            .clickable(onClick = withFeedback { library.appearance(reading.copy(ink = i)) })
                                            .padding(vertical = 10.dp)
                                            .testTag("inkOption_$i"),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Box(
                                            Modifier
                                                .size(24.dp)
                                                .background(color, CircleShape)
                                                .border(1.dp, Line, CircleShape)
                                        )
                                        Text(label, color = color, fontSize = 12.5.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = Line.copy(alpha = 0.7f))

                    Column {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("字号  ${reading.size}%", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            TextButton(
                                onClick = withFeedback { library.appearance(ReadingStyle()) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.heightIn(min = 32.dp)
                            ) { Text("恢复默认显示", fontSize = 12.5.sp) }
                        }
                        Slider(
                            value = reading.size.toFloat(),
                            valueRange = 85f..130f,
                            steps = 8,
                            onValueChange = { library.appearance(reading.copy(size = (it / 5).roundToInt() * 5)) }
                        )
                        Text("在系统字号基础上调整。按钮、提示和正误颜色保留原有对比度。", color = Muted, fontSize = 12.sp)
                    }
                }
            }
        }

        Column {
            SettingsSectionHeader("首页内容")
            SettingsGroupCard {
                SettingsSwitchRow(
                    title = "显示爱音每日陪学总结",
                    subtitle = "在首页底部展示今日总结与成就徽章（静态卡片，不影响倒计时与流畅度）",
                    checked = showCompanion,
                    tag = "toggleAnonCompanion",
                    onCheckedChange = { on ->
                        showCompanion = on
                        planPrefs.edit().putBoolean("anon_companion_enabled", on).apply()
                    }
                )
            }
        }
    }
}

@Composable
fun AudioSettingsScreen(
    state: StudyState,
    accent: Accent,
    changeAccent: (Accent) -> Unit,
    speech: EnglishSpeech,
    openListeningCache: () -> Unit,
    back: () -> Unit
) {
    val diag by speech.diagnostics.collectAsStateWithLifecycle()
    var showEnginePicker by remember { mutableStateOf(false) }
    var editingCustomSource by remember { mutableStateOf<CustomVoiceSource?>(null) }
    var showAddSourceDialog by remember { mutableStateOf(false) }
    var deletingSource by remember { mutableStateOf<VoiceSourceOption?>(null) }

    SettingsScaffold(
        title = "语音与发音源",
        subtitle = "系统语音优先，缺口音时按所选发音源联网缓存",
        back = back
    ) {
        Column {
            SettingsSectionHeader("默认口音与路由策略")
            SettingsGroupCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val stackAccent = LocalConfiguration.current.screenWidthDp < 360 || LocalDensity.current.fontScale > 1.15f
                    if (stackAccent) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("英语口音偏好", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text("可随时在背词页顶部快捷切换", fontSize = 12.sp, color = Muted)
                            AccentPicker(accent, changeAccent)
                        }
                    } else {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                Text("英语口音偏好", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                Text("可随时在背词页顶部快捷切换", fontSize = 12.sp, color = Muted)
                            }
                            AccentPicker(accent, changeAccent)
                        }
                    }
                }
                SettingsRowDivider()
                SettingsSwitchRow(
                    title = "系统缺失时使用联网缓存发音",
                    subtitle = "优先使用系统语音。缺少对应口音时，允许联网获取和预载词卡。关闭后仍可播放本机已缓存的发音。",
                    checked = diag.onlineEnabled,
                    tag = "toggleOnlinePronunciation",
                    onCheckedChange = speech::setOnlinePronunciationEnabled
                )
            }
        }

        Column {
            SettingsSectionHeader("离线单词发音")
            SettingsGroupCard {
                WordAudioPanel(state, accent, speech, diag)
            }
        }

        Column {
            SettingsSectionHeader("在线发音源选择与自定义")
            SettingsGroupCard {
                Column(Modifier.padding(vertical = 6.dp)) {
                    diag.availableSources.forEachIndexed { idx, src ->
                        val selected = diag.selectedSourceId == src.id
                        if (idx > 0) SettingsRowDivider()
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .testTag("voiceSource_${src.id}")
                                .clickable(onClick = withFeedback { speech.selectVoiceSource(src.id) })
                                .heightIn(min = 60.dp)
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = selected, onClick = null)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        src.name,
                                        fontSize = 14.5.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (!src.builtIn) {
                                        Text(
                                            "自定义",
                                            Modifier.clip(CircleShape).background(SoftAccent).padding(horizontal = 6.dp, vertical = 1.dp),
                                            color = AccentColor,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Text(
                                    src.note,
                                    fontSize = 12.sp,
                                    color = Muted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (!src.builtIn) {
                                IconButton(
                                    onClick = withFeedback {
                                        val existing = diag.customSources.firstOrNull { it.id == src.id }
                                        editingCustomSource = existing ?: CustomVoiceSource(
                                            id = src.id,
                                            name = src.name,
                                            usUrlTemplate = src.usUrlTemplate,
                                            ukUrlTemplate = src.ukUrlTemplate,
                                            note = src.note
                                        )
                                        showAddSourceDialog = true
                                    },
                                    modifier = Modifier.size(38.dp)
                                ) { Icon(Glyphs.Pencil, "编辑发音源", Modifier.size(17.dp), tint = Muted) }
                                IconButton(
                                    onClick = withFeedback { deletingSource = src },
                                    modifier = Modifier.size(38.dp)
                                ) { Icon(Glyphs.Trash, "删除发音源", Modifier.size(17.dp), tint = DangerInk) }
                            }
                        }
                    }
                    HorizontalDivider(color = Line.copy(alpha = 0.75f))
                    SettingsSwitchRow(
                        title = "首选源异常时自动切备选源兜底",
                        subtitle = "请求波动或超时自动尝试其余发音源；长例句会自动按意群切分连播。",
                        checked = diag.autoFallbackSources,
                        tag = "toggleVoiceAutoFallback",
                        onCheckedChange = speech::setAutoFallbackSources
                    )
                    HorizontalDivider(color = Line.copy(alpha = 0.75f))
                    if (!showAddSourceDialog) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = withFeedback {
                                    editingCustomSource = null
                                    showAddSourceDialog = true
                                },
                                shape = RoundedCornerShape(12.dp),
                                enabled = diag.customSources.size < MAX_CUSTOM_VOICE_SOURCES,
                                modifier = Modifier.weight(1f).testTag("addCustomVoiceSource")
                            ) {
                                Icon(Glyphs.Plus, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (diag.customSources.size >= MAX_CUSTOM_VOICE_SOURCES) "已达 12 个上限，可编辑或删除" else "添加自定义发音源", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                        }
                    }
                    AnimatedVisibility(
                        visible = showAddSourceDialog,
                        enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                        exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
                    ) {
                        CustomVoiceSourceEditorCard(
                            initial = editingCustomSource,
                            onDismiss = {
                                showAddSourceDialog = false
                                editingCustomSource = null
                            },
                            onSave = { src ->
                                val ok = speech.saveCustomVoiceSource(src)
                                if (ok) {
                                    showAddSourceDialog = false
                                    editingCustomSource = null
                                }
                                ok
                            }
                        )
                    }
                }
            }
        }

        Column {
            SettingsSectionHeader("系统语音诊断与试听")
            SettingsGroupCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val sysDesc = when {
                        diag.ttsFailed -> "系统语音不可用"
                        !diag.ttsReady -> "系统语音待检测"
                        diag.usAvailable && diag.ukAvailable -> "系统美音 / 英音均可用（优先系统）"
                        diag.usAvailable -> "系统有美音 · 缺英音（英音走联网缓存）"
                        diag.ukAvailable -> "系统有英音 · 缺美音（美音走联网缓存）"
                        diag.genericEnAvailable -> "系统仅通用英语（未分英美）"
                        else -> "系统无英语包（走联网缓存）"
                    }
                    val engineLabel = if (diag.selectedEngine.isBlank()) "跟随系统默认"
                    else diag.availableEngines.firstOrNull { it.packageName == diag.selectedEngine }?.label ?: diag.selectedEngine
                    Text("系统 TTS：$sysDesc", fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                    Text("当前系统引擎：$engineLabel", fontSize = 12.5.sp, color = Muted)
                    Text(
                        "单词联网缓存：${diag.onlineCacheCount} 条 · ${formatStorageBytes(diag.onlineCacheBytes)}",
                        fontSize = 12.5.sp,
                        color = Muted
                    )
                    if (diag.lastSource.isNotBlank()) {
                        Text("最近发音来源：${diag.lastSource}", fontSize = 12.sp, color = AccentColor)
                    }
                    if (diag.lastErrorCategory.isNotBlank()) {
                        Text("提示：${diag.lastErrorCategory}", fontSize = 12.sp, color = DangerInk)
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = withFeedback { speech.speak("improve") },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f).testTag("voiceTestImprove")
                        ) { Text("试听单词", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                        OutlinedButton(
                            onClick = withFeedback {
                                speech.speak("Consistent daily practice builds lasting fluency, even when each session takes only ten minutes.")
                            },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f)
                        ) { Text("试听长句", fontSize = 13.sp) }
                    }
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        TextButton(
                            onClick = withFeedback { speech.recheckSystemVoice() },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) { Text("重新检测", fontSize = 12.5.sp, maxLines = 1) }
                        TextButton(
                            onClick = withFeedback {
                                if (!diag.ttsReady) speech.recheckSystemVoice()
                                showEnginePicker = true
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("voiceSelectEngine")
                        ) { Text("切换引擎", fontSize = 12.5.sp, maxLines = 1) }
                        if (diag.onlineCacheCount > 0) {
                            TextButton(
                                onClick = withFeedback { speech.clearOnlineCache() },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) { Text("清理缓存", fontSize = 12.5.sp, color = DangerInk, maxLines = 1) }
                        }
                    }
                }
            }
        }

        Column {
            SettingsSectionHeader("真题听力原声")
            SettingsGroupCard {
                SettingsNavRow(
                    icon = Glyphs.Download,
                    title = "管理真题听力离线缓存",
                    subtitle = "前往按套下载或清理四六级真题 MP3 原声",
                    onClick = openListeningCache
                )
            }
        }
    }

    if (showEnginePicker) {
        AlertDialog(
            onDismissRequest = { showEnginePicker = false },
            title = { Text("手动选择系统 TTS 引擎") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "切换后会重新检测所选系统引擎的英音与美音支持情况，缺失的口音自动使用所选发音源联网缓存。",
                        color = Muted,
                        fontSize = 12.5.sp
                    )
                    val options = listOf("" to "跟随系统默认引擎") +
                        diag.availableEngines.map { it.packageName to "${it.label}（${it.packageName}）" }
                    options.forEach { (pkg, title) ->
                        Row(
                            Modifier.fillMaxWidth().clickable(onClick = withFeedback {
                                speech.selectTtsEngine(pkg)
                                showEnginePicker = false
                            }).padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = diag.selectedEngine == pkg, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(title, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = withFeedback { showEnginePicker = false }) { Text("关闭") } }
        )
    }

    deletingSource?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingSource = null },
            title = { Text("删除发音源「${target.name}」？") },
            text = { Text("删除后若该源正在使用，将自动切回默认有道词典语音。") },
            confirmButton = {
                TextButton(onClick = withFeedback {
                    speech.deleteCustomVoiceSource(target.id)
                    deletingSource = null
                }) { Text("删除", color = DangerInk) }
            },
            dismissButton = {
                TextButton(onClick = withFeedback { deletingSource = null }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun CustomVoiceSourceEditorCard(
    initial: CustomVoiceSource?,
    onDismiss: () -> Unit,
    onSave: (CustomVoiceSource) -> Boolean
) {
    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var usUrl by remember(initial) { mutableStateOf(initial?.usUrlTemplate.orEmpty()) }
    var ukUrl by remember(initial) { mutableStateOf(initial?.ukUrlTemplate.orEmpty()) }
    var note by remember(initial) { mutableStateOf(initial?.note.orEmpty()) }
    var error by remember(initial) { mutableStateOf<String?>(null) }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(CardSubtle)
            .border(1.dp, Line, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                if (initial == null) "添加自定义发音源" else "编辑自定义发音源",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = AccentColor
            )
            TextButton(
                onClick = withFeedback(onDismiss),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.heightIn(min = 30.dp)
            ) { Text("取消", fontSize = 12.5.sp) }
        }
        Text(
            "使用 HTTPS 音频地址，包含 {text} 或 {word}。可用 {accent}、{locale}、{youdao_type} 指定口音。最多保存 12 个。",
            fontSize = 12.sp,
            color = Muted,
            lineHeight = 17.sp
        )
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(32); error = null },
            label = { Text("发音源名称") },
            placeholder = { Text("例如：自建 TTS 代理") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("customVoiceName")
        )
        OutlinedTextField(
            value = usUrl,
            onValueChange = { usUrl = it.take(500); error = null },
            label = { Text("美音 / 通用 URL 模板（必填）") },
            placeholder = { Text("https://example.com/tts?lang={locale}&q={text}") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("customVoiceUsUrl")
        )
        OutlinedTextField(
            value = ukUrl,
            onValueChange = { ukUrl = it.take(500); error = null },
            label = { Text("英音 URL 模板（选填）") },
            placeholder = { Text("留空则复用上方模板") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("customVoiceUkUrl")
        )
        OutlinedTextField(
            value = note,
            onValueChange = { note = it.take(60) },
            label = { Text("备注说明（选填）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (!error.isNullOrBlank()) {
            Text(error.orEmpty(), color = DangerInk, fontSize = 12.sp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = withFeedback(onDismiss),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) { Text("取消") }
            Button(
                onClick = withFeedback {
                    if (!validateVoiceUrlTemplate(usUrl)) {
                        error = "请填写包含 {text} 或 {word} 的 HTTPS 地址。"
                        return@withFeedback
                    }
                    if (ukUrl.isNotBlank() && !validateVoiceUrlTemplate(ukUrl)) {
                        error = "英音请留空或填写包含 {text} 或 {word} 的 HTTPS 地址。"
                        return@withFeedback
                    }
                    val ok = onSave(
                        CustomVoiceSource(
                            id = initial?.id.orEmpty(),
                            name = name.trim().ifBlank { "自定义发音源" },
                            usUrlTemplate = usUrl.trim(),
                            ukUrlTemplate = ukUrl.trim(),
                            note = note.trim()
                        )
                    )
                    if (!ok) error = "保存失败，请检查模板格式。"
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).testTag("saveCustomVoiceSource")
            ) { Text("保存并使用", fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
fun ListeningCacheSettingsScreen(
    initialLevel: Level,
    loadExamPapers: (Level) -> List<ExamPaper>,
    back: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val manager = remember(context) { (context.applicationContext as AnonApplication).listeningAudioCache }
    val overview by manager.overview.collectAsStateWithLifecycle()
    var tab by rememberSaveable(initialLevel) { mutableIntStateOf(if (initialLevel == Level.CET6) 1 else 0) }
    var loadingCatalog by remember { mutableStateOf(overview.tracks.isEmpty()) }
    var confirmClearAll by remember { mutableStateOf(false) }
    var confirmBatch by remember { mutableStateOf(false) }
    var onlyWifi by rememberSaveable { mutableStateOf(true) }

    LaunchedEffect(manager) {
        withContext(Dispatchers.IO) {
            val cet4 = runCatching { loadExamPapers(Level.CET4) }.getOrDefault(emptyList())
            val cet6 = runCatching { loadExamPapers(Level.CET6) }.getOrDefault(emptyList())
            manager.ensureCatalogLoaded(cet4, cet6)
        }
        loadingCatalog = false
    }

    val activeLevel = if (tab == 1) Level.CET6 else Level.CET4
    val cet4Tracks = remember(overview.tracks) { overview.tracks.filter { it.level == Level.CET4 } }
    val cet6Tracks = remember(overview.tracks) { overview.tracks.filter { it.level == Level.CET6 } }
    val visibleTracks = if (activeLevel == Level.CET6) cet6Tracks else cet4Tracks
    val levelPendingCount = visibleTracks.count { it.status == TrackCacheStatus.NOT_DOWNLOADED || it.status == TrackCacheStatus.FAILED }

    Column(
        Modifier.fillMaxSize().navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AppTopBar(
            title = "真题听力离线缓存",
            subtitle = "按套下载至本机，离线也能秒开播放",
            backTag = "settingsBack",
            back = back
        )

        if (loadingCatalog) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                Modifier.widthIn(max = 600.dp).fillMaxWidth().weight(1f).testTag("listeningCacheList"),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "overview") {
                    ListeningCacheOverviewCard(
                        overview = overview,
                        activeLevel = activeLevel,
                        levelPendingCount = levelPendingCount,
                        onDownloadLevelAll = {
                            if (activeLevel in overview.batchLevels) manager.cancelBatch(activeLevel)
                            else confirmBatch = true
                        },
                        onRequestClearAll = { confirmClearAll = true }
                    )
                }
                item(key = "tabs", contentType = "tabs") {
                    Segment(
                        labels = listOf("四级 (${cet4Tracks.size}套)", "六级 (${cet6Tracks.size}套)"),
                        selected = tab,
                        select = { tab = it }
                    )
                }
                if (visibleTracks.isEmpty()) {
                    item(key = "empty", contentType = "empty") {
                        Panel {
                            Text("暂未读取到该级别的真题听力目录。", color = Muted)
                        }
                    }
                } else {
                    itemsIndexed(visibleTracks, key = { _, t -> t.url }, contentType = { _, _ -> "track" }) { index, track ->
                        ListeningTrackCacheRow(
                            track = track,
                            index = index,
                            onDownload = { scope.launch(Dispatchers.IO) { manager.download(track.url) } },
                            onCancel = { scope.launch(Dispatchers.IO) { manager.cancel(track.url) } },
                            onDelete = { scope.launch(Dispatchers.IO) { manager.delete(track.url) } }
                        )
                    }
                }
            }
        }
    }

    if (confirmBatch) {
        val pending = visibleTracks.filter {
            it.status == TrackCacheStatus.NOT_DOWNLOADED || it.status == TrackCacheStatus.FAILED
        }
        val estimate = pending.sumOf { it.estimateBytes }
        var free by remember(confirmBatch) { mutableStateOf<Long?>(null) }
        LaunchedEffect(confirmBatch) {
            free = withContext(Dispatchers.IO) { context.filesDir.usableSpace }
        }
        val freeBytes = free
        var wifiMissing by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { confirmBatch = false },
            title = { Text("下载${activeLevel.title}听力") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("${pending.size} 条录音，预计需要 ${formatStorageBytes(estimate)}。共享录音只下载一次。")
                    Text(
                        if (freeBytes == null) "正在检查本机可用空间…" else "本机可用 ${formatStorageBytes(freeBytes)}",
                        color = Muted
                    )
                    Row(
                        Modifier.fillMaxWidth().toggleable(
                            value = onlyWifi,
                            role = Role.Checkbox,
                            onValueChange = { onlyWifi = it; wifiMissing = false }
                        ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = onlyWifi, onCheckedChange = null, modifier = Modifier.size(48.dp))
                        Text("仅在 Wi-Fi 下下载")
                    }
                    if (freeBytes != null && freeBytes < estimate) Text("可用空间不足，请先清理存储。", color = DangerInk)
                    if (wifiMissing) Text("未连接 Wi-Fi，请连接后重试。", color = DangerInk)
                    if (!onlyWifi) Text("可能使用移动数据。", color = Muted)
                }
            },
            confirmButton = {
                TextButton(enabled = freeBytes != null && freeBytes >= estimate && pending.isNotEmpty(), onClick = withFeedback {
                    wifiMissing = onlyWifi && !context.onWifi()
                    if (!wifiMissing) {
                        manager.downloadAllForLevel(activeLevel, onlyWifi)
                        confirmBatch = false
                    }
                }) { Text("开始下载") }
            },
            dismissButton = { TextButton(onClick = { confirmBatch = false }) { Text("取消") } }
        )
    }
    if (confirmClearAll) {
        val clearMsg = buildString {
            if (overview.downloadedCount > 0) {
                append("将删除已下载的 ${overview.downloadedCount} 套离线原声（释放 ${formatStorageBytes(overview.totalBytes)}）")
                if (overview.activeDownloads > 0) append("，并同时取消正在进行的 ${overview.activeDownloads} 项下载")
                append("。")
            } else {
                append("将取消正在进行的 ${overview.activeDownloads} 项下载。")
            }
            append("不影响做题记录和错题本，随时可重新下载。")
        }
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            title = { Text("清空全部真题听力缓存？") },
            text = { Text(clearMsg) },
            confirmButton = {
                TextButton(onClick = withFeedback {
                    scope.launch(Dispatchers.IO) { manager.clearAll() }
                    confirmClearAll = false
                }) { Text("确认清空", color = DangerInk) }
            },
            dismissButton = {
                TextButton(onClick = withFeedback { confirmClearAll = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun ListeningCacheOverviewCard(
    overview: ListeningCacheOverview,
    activeLevel: Level,
    levelPendingCount: Int,
    onDownloadLevelAll: () -> Unit,
    onRequestClearAll: () -> Unit
) {
    SettingsGroupCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "已缓存 ${overview.downloadedCount} / ${overview.totalCount} 套原声",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "占用空间 ${formatStorageBytes(overview.totalBytes)}" +
                            if (overview.activeDownloads > 0) " · 正在下载 ${overview.activeDownloads} 套" else "",
                        fontSize = 12.5.sp,
                        color = Muted
                    )
                }
            }
            Text(
                "同一录音只保存一次。下载后可在精听和模考中离线播放。",
                fontSize = 12.sp,
                color = Muted,
                lineHeight = 17.sp
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    enabled = levelPendingCount > 0 || activeLevel in overview.batchLevels,
                    onClick = withFeedback(onDownloadLevelAll),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).testTag("downloadAllListening")
                ) {
                    Icon(Glyphs.Download, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        when {
                            activeLevel in overview.batchLevels -> "停止批量下载"
                            levelPendingCount > 0 -> "下载${activeLevel.title}全部($levelPendingCount)"
                            else -> "${activeLevel.title}已缓存"
                        },
                        fontSize = 13.sp, lineHeight = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                val canClear = overview.downloadedCount > 0 || overview.activeDownloads > 0
                OutlinedButton(
                    enabled = canClear,
                    onClick = withFeedback(onRequestClearAll),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("clearAllListening")
                ) {
                    Text("清空", fontSize = 13.sp, color = if (canClear) DangerInk else Muted)
                }
            }
        }
    }
}

@Composable
private fun ListeningTrackCacheRow(
    track: ListeningTrackItem,
    index: Int,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit
) {
    SettingsGroupCard {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (track.status == TrackCacheStatus.DOWNLOADED) SuccessBg else SoftAccent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (track.status == TrackCacheStatus.DOWNLOADED) Glyphs.Check else Glyphs.Audio,
                        null,
                        Modifier.size(18.dp),
                        tint = if (track.status == TrackCacheStatus.DOWNLOADED) SuccessInk else AccentColor
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(track.title, fontSize = 14.5.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        when (track.status) {
                            TrackCacheStatus.DOWNLOADED -> "已离线缓存 · ${formatStorageBytes(track.fileSizeBytes)}"
                            TrackCacheStatus.DOWNLOADING -> {
                                if (track.totalBytes > 0) {
                                    "正在下载 ${(track.progress * 100).roundToInt()}% · ${formatStorageBytes(track.downloadedBytes)} / ${formatStorageBytes(track.totalBytes)}"
                                } else {
                                    "正在下载 · ${formatStorageBytes(track.downloadedBytes)}"
                                }
                            }
                            TrackCacheStatus.FAILED -> track.errorMessage ?: "下载失败，点击重试"
                            TrackCacheStatus.NOT_DOWNLOADED -> if (track.estimateBytes > 0L) "约 ${formatStorageBytes(track.estimateBytes)} · 25 题" else track.subtitle
                        },
                        fontSize = 12.sp,
                        color = when (track.status) {
                            TrackCacheStatus.DOWNLOADED -> SuccessInk
                            TrackCacheStatus.FAILED -> DangerInk
                            TrackCacheStatus.DOWNLOADING -> AccentColor
                            TrackCacheStatus.NOT_DOWNLOADED -> Muted
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                when (track.status) {
                    TrackCacheStatus.NOT_DOWNLOADED, TrackCacheStatus.FAILED -> {
                        FilledTonalButton(
                            onClick = withFeedback(onDownload),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.heightIn(min = 34.dp).testTag("downloadTrack_$index")
                        ) {
                            Text(if (track.status == TrackCacheStatus.FAILED) "重试" else "下载", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    TrackCacheStatus.DOWNLOADING -> {
                        OutlinedButton(
                            onClick = withFeedback(onCancel),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.heightIn(min = 34.dp)
                        ) {
                            Text("取消", fontSize = 12.5.sp)
                        }
                    }
                    TrackCacheStatus.DOWNLOADED -> {
                        TextButton(
                            onClick = withFeedback(onDelete),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.heightIn(min = 34.dp).testTag("deleteTrack_$index")
                        ) {
                            Text("删除", fontSize = 12.5.sp, color = DangerInk)
                        }
                    }
                }
            }
            if (track.status == TrackCacheStatus.DOWNLOADING) {
                val animatedProgress by animateFloatAsState(track.progress, label = "trackDownloadProgress")
                if (track.totalBytes > 0L) {
                    LinearProgressIndicator(
                        progress = { animatedProgress },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                        color = AccentColor,
                        trackColor = Track,
                        gapSize = 0.dp,
                        drawStopIndicator = {}
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                        color = AccentColor,
                        trackColor = Track
                    )
                }
            }
        }
    }
}

@Composable
fun StudyPlanSettingsScreen(
    state: StudyState,
    dailyGoal: Int,
    changeDailyGoal: (Int) -> Unit,
    setRandomOrderEnabled: (Boolean) -> Unit,
    resetRandomPool: (RandomPoolKind) -> Unit,
    resetAllRandomPools: () -> Unit,
    back: () -> Unit
) {
    SettingsScaffold(
        title = "学习计划与提醒",
        subtitle = "每日目标、定时提醒与随机学习池",
        back = back
    ) {
        Column {
            SettingsSectionHeader("每日目标")
            SettingsGroupCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("每日练词数", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    DailyGoalStepper(goal = dailyGoal, onChange = changeDailyGoal)
                }
            }
        }

        Column {
            SettingsSectionHeader("定时学习提醒")
            SettingsGroupCard {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    ReminderControl()
                }
            }
        }

        Column {
            SettingsSectionHeader("学习顺序与每日随机抽取")
            SettingsGroupCard {
                SettingsSwitchRow(
                    title = "单词、句子与真题每日随机抽取",
                    subtitle = "每日随机抽取并在当天固定，仅将实际背过或提交作答的内容计入已完成；当天未学习不会算作完成。",
                    checked = state.randomOrderEnabled,
                    tag = "toggleRandomOrder",
                    onCheckedChange = setRandomOrderEnabled
                )
                AnimatedVisibility(
                    visible = state.randomOrderEnabled,
                    enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                    exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
                ) {
                    val poolRows = listOfNotNull(
                        state.dailyWordsSummary,
                        state.dailySentenceSummary,
                        state.dailyReadingSummary,
                        state.dailyListeningSummary,
                        state.dailyLessonSummary
                    )
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(SoftAccent.copy(alpha = 0.45f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        poolRows.forEach { sum ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "${sum.kind.label} · 第${sum.cycle}轮（已完成 ${sum.drawnCount}/${sum.totalCount}）",
                                    Modifier.weight(1f),
                                    fontSize = 12.5.sp,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                TextButton(
                                    onClick = withFeedback { resetRandomPool(sum.kind) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    modifier = Modifier.heightIn(min = 30.dp).testTag("resetPool_${sum.kind.name}")
                                ) { Text("重新开始", fontSize = 12.sp) }
                            }
                        }
                        OutlinedButton(
                            onClick = withFeedback(resetAllRandomPools),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("resetAllRandomPools")
                        ) { Text("全部重新开始新一轮随机", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }
    }
}

@Composable
fun BackupSettingsScreen(
    onRestored: () -> Unit,
    back: () -> Unit
) {
    val vm = LocalLibrary.current
    val pending by vm.pending.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    val exportOpts by vm.exportOptions.collectAsStateWithLifecycle()
    val restoreOpts by vm.restoreOptions.collectAsStateWithLifecycle()
    val skipped by vm.skippedSections.collectAsStateWithLifecycle()

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { vm.export(it, exportOpts) }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::read)
    }

    SettingsScaffold(
        title = "数据备份与恢复",
        subtitle = "本地 JSON 迁移，默认不导出服务地址",
        back = back
    ) {
        Column {
            SettingsSectionHeader("导出包含内容")
            SettingsGroupCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "核心学习记录（必选）：四六级背词进度、生词本、熟词跳过、错因分析、打卡、模考答卷与暂存、错题重练记录。",
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp
                    )
                    Text(
                        "备份未加密，可能包含作文、备注和提示词。密钥字段不参与导出，请先检查自行填写的内容。",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = Muted
                    )
                }
                SettingsRowDivider()
                BackupCheckRow(
                    title = "听说读写答题草稿",
                    subtitle = "保留阅读精读与听力精听尚未提交的临时选项",
                    checked = exportOpts.includeSkillDrafts,
                    tag = "backupOpt_skillDrafts",
                    onToggle = { vm.setExportOptions(exportOpts.copy(includeSkillDrafts = it)) }
                )
                SettingsRowDivider()
                BackupCheckRow(
                    title = "界面与发音偏好",
                    subtitle = "主题、字体、每日练词数、口音和发音偏好",
                    checked = exportOpts.includePreferences,
                    tag = "backupOpt_preferences",
                    onToggle = { vm.setExportOptions(exportOpts.copy(includePreferences = it)) }
                )
                SettingsRowDivider()
                BackupCheckRow(
                    title = "AI 自定义模型备注与参数（不含密钥）",
                    subtitle = "模型备注、隐藏列表、参数与自定义提示词",
                    checked = exportOpts.includeAiNonSecret,
                    tag = "backupOpt_aiNonSecret",
                    onToggle = { vm.setExportOptions(exportOpts.copy(includeAiNonSecret = it)) }
                )
                if (exportOpts.includePreferences || exportOpts.includeAiNonSecret) {
                    SettingsRowDivider()
                    BackupCheckRow(
                        title = "额外导出自定义服务地址",
                        subtitle = "仅导出常规 HTTPS 路径。含凭据或非常规参数的地址会跳过，导出前请检查域名。",
                        checked = exportOpts.includeServiceAddresses,
                        tag = "backupOpt_endpoints",
                        onToggle = { vm.setExportOptions(exportOpts.copy(includeServiceAddresses = it)) }
                    )
                }
            }
        }

        Column {
            SettingsSectionHeader("执行操作")
            SettingsGroupCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MainAction("导出备份", !busy) { save.launch("AnonEnglish-${LocalDate.now()}.json") }
                    OutlinedButton(
                        onClick = withFeedback {
                            load.launch(arrayOf("application/json", "application/octet-stream", "text/plain"))
                        },
                        enabled = !busy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)
                    ) { Text("从文件恢复", fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        }
    }

    pending?.let { archive ->
        val hasDrafts = archive.hasSkillDrafts
        val hasPrefs = archive.preferencesBackup != null
        val hasAi = archive.aiNonSecretBackup != null
        AlertDialog(
            onDismissRequest = { vm.pending.value = null },
            title = { Text("替换本机学习记录？") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (skipped.isNotEmpty()) {
                        Text("已跳过无法恢复的${skipped.joinToString("、")}。其余记录可正常恢复。", color = DangerInk)
                    }
                    Text(
                        "备份包含 ${archive.progress.size} 条学习进度、${archive.mistakes.size} 个生词、${archive.skippedWords.size} 个已跳过熟词和 ${archive.attempts.size} 份答卷。恢复会覆盖当前记录，建议先导出本机备份。",
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp
                    )
                    if (archive.hasServiceAddresses && (restoreOpts.includePreferences || restoreOpts.includeAiNonSecret)) {
                        BackupCheckRow(
                            title = "导入自定义服务地址",
                            subtitle = "只导入可信来源，保留本机同名配置和密钥。",
                            checked = restoreOpts.includeServiceAddresses,
                            tag = "restoreOpt_endpoints",
                            onToggle = { vm.setRestoreOptions(restoreOpts.copy(includeServiceAddresses = it)) }
                        )
                    }
                    if (hasDrafts || hasPrefs || hasAi) {
                        HorizontalDivider(color = Line)
                        Text("同时恢复备份内的可选状态：", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = AccentColor)
                        if (hasDrafts) {
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    vm.setRestoreOptions(restoreOpts.copy(includeSkillDrafts = !restoreOpts.includeSkillDrafts))
                                },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = restoreOpts.includeSkillDrafts,
                                    onCheckedChange = { vm.setRestoreOptions(restoreOpts.copy(includeSkillDrafts = it)) }
                                )
                                Text(if (archive.skillDrafts.isEmpty()) "清空本机听说读写草稿（备份为空）" else "听说读写答题草稿", fontSize = 13.sp)
                            }
                        }
                        if (hasPrefs) {
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    vm.setRestoreOptions(restoreOpts.copy(includePreferences = !restoreOpts.includePreferences))
                                },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = restoreOpts.includePreferences,
                                    onCheckedChange = { vm.setRestoreOptions(restoreOpts.copy(includePreferences = it)) }
                                )
                                Text("界面主题、字色与发音源偏好", fontSize = 13.sp)
                            }
                        }
                        if (hasAi) {
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    vm.setRestoreOptions(restoreOpts.copy(includeAiNonSecret = !restoreOpts.includeAiNonSecret))
                                },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = restoreOpts.includeAiNonSecret,
                                    onCheckedChange = { vm.setRestoreOptions(restoreOpts.copy(includeAiNonSecret = it)) }
                                )
                                Text("AI 模型备注与参数（保留本机已有 API Key）", fontSize = 13.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { vm.restore(onRestored) }) { Text("确认替换", fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { vm.pending.value = null }) { Text("取消") } }
        )
    }

    notice?.let { message ->
        AlertDialog(
            onDismissRequest = { vm.notice.value = null },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { vm.notice.value = null }) { Text("知道了") } }
        )
    }
}

@Composable
private fun BackupCheckRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    tag: String,
    onToggle: (Boolean) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = withFeedback { onToggle(!checked) })
            .heightIn(min = 58.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onToggle,
            modifier = Modifier.testTag(tag)
        )
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, fontSize = 12.sp, color = Muted, lineHeight = 17.sp)
        }
    }
}

@Composable
fun AboutSettingsScreen(
    updateState: UpdateUiState?,
    onCheckUpdate: () -> Unit,
    onToggleAutoCheckUpdate: (Boolean) -> Unit,
    replayTutorial: () -> Unit,
    back: () -> Unit
) {
    val context = LocalContext.current
    SettingsScaffold(
        title = "更新与使用帮助",
        subtitle = "版本检查、GitHub 发布页与新手引导",
        back = back
    ) {
        if (updateState != null) {
            Column {
                SettingsSectionHeader("应用更新")
                SettingsGroupCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Anon English ${updateState.currentVersion}", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "自动通过多线路加速源检查 GitHub Releases 新版本，支持应用内校验并安全升级。",
                            fontSize = 12.5.sp,
                            color = Muted,
                            lineHeight = 18.sp
                        )
                    }
                    SettingsRowDivider()
                    SettingsSwitchRow(
                        title = "启动时自动检查更新",
                        subtitle = "每 6 小时最多静默检查一次，离线或无新版本时不打扰",
                        checked = updateState.autoCheckEnabled,
                        tag = "toggleAutoUpdateCheck",
                        onCheckedChange = onToggleAutoCheckUpdate
                    )
                    Column(
                        Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!updateState.statusText.isNullOrBlank()) {
                            Text(
                                updateState.statusText,
                                color = if (updateState.statusIsError) DangerInk else AccentColor,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                enabled = !updateState.checking,
                                onClick = withFeedback(onCheckUpdate),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).testTag("checkAppUpdate")
                            ) {
                                if (updateState.checking) {
                                    CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text(if (updateState.checking) "检查中…" else "检查更新", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = withFeedback { openExternalUrl(context, updateState.releasesPageUrl) },
                                shape = RoundedCornerShape(12.dp)
                            ) { Text("发布页", fontSize = 13.sp) }
                        }
                    }
                }
            }
        }

        Column {
            SettingsSectionHeader("使用帮助")
            SettingsGroupCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("新手功能引导", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "快速回顾背词、真题模考、AI 精讲批改、离线听力缓存与备份迁移的核心用法。",
                        fontSize = 12.5.sp,
                        color = Muted,
                        lineHeight = 18.sp
                    )
                    OutlinedButton(
                        onClick = withFeedback(replayTutorial),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("replayTutorial")
                    ) {
                        Icon(Glyphs.Guitar, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("重新观看使用教程", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
