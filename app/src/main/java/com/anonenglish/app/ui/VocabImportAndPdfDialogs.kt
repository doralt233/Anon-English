package com.anonenglish.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.anonenglish.app.data.local.WordEntity
import com.anonenglish.app.data.local.WordStatus
import com.anonenglish.app.model.*
import com.anonenglish.app.ui.components.withFeedback
import com.anonenglish.app.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val defaultNotebookGroups = listOf("高频易错", "阅读生词", "写作核心", "考前冲刺")

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WordGroupEditorDialog(
    word: WordEntity,
    currentGroups: Set<String>,
    allGroups: List<String>,
    onToggleGroup: (String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var customName by remember { mutableStateOf("") }
    val choices = remember(allGroups, currentGroups) {
        (defaultNotebookGroups + allGroups + currentGroups).distinct()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("分组标签 · ${word.english}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("可为一个生词贴多个分组标签，方便按主题筛选复习与打印默写纸。", color = Muted, fontSize = 12.sp)
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    choices.forEach { group ->
                        val selected = group in currentGroups
                        FilterChip(
                            selected = selected,
                            onClick = withFeedback { onToggleGroup(group, !selected) },
                            border = null,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentColor,
                                selectedLabelColor = Color.White,
                                containerColor = Track,
                                labelColor = Muted
                            ),
                            label = { Text(group, fontSize = 12.sp) }
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = customName,
                        onValueChange = { customName = it.take(16) },
                        label = { Text("新建分组") },
                        placeholder = { Text("如：真题高频") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("newGroupInput")
                    )
                    TextButton(
                        enabled = customName.isNotBlank(),
                        onClick = withFeedback {
                            onToggleGroup(customName.trim(), true)
                            customName = ""
                        }
                    ) { Text("添加") }
                }
            }
        },
        confirmButton = { TextButton(onClick = withFeedback(onDismiss)) { Text("完成") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VocabBulkImportDialog(
    level: Level,
    catalog: List<WordStatus>,
    allGroups: List<String>,
    onConfirmImport: (entries: List<Pair<String, String>>, targetGroup: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var rawText by remember { mutableStateOf("") }
    var includeUnlisted by remember { mutableStateOf(true) }
    var targetGroup by remember { mutableStateOf("") }
    val preview = remember(rawText, catalog) { parseVocabImport(rawText, catalog) }
    val importable = remember(preview, includeUnlisted) {
        preview.candidates.filter { c ->
            when (c.status) {
                ImportMatchStatus.IN_CATALOG -> true
                ImportMatchStatus.UNLISTED -> includeUnlisted
                ImportMatchStatus.ALREADY_IN_NOTEBOOK -> false
            }
        }
    }
    val groupChoices = remember(allGroups) { (defaultNotebookGroups + allGroups).distinct() }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color.White,
            border = BorderStroke(1.dp, Line),
            modifier = Modifier.fillMaxWidth(0.92f).widthIn(max = 560.dp).heightIn(max = 660.dp).testTag("bulkImportDialog")
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("批量导入到${level.title}生词本", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    "粘贴英文单词列表或段落（支持每行一个词、逗号分隔或「单词 - 释义」格式），系统会自动统一大小写、去重并先预览确认。",
                    color = Muted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = rawText,
                        onValueChange = { rawText = it.take(12000) },
                        label = { Text("粘贴单词文本") },
                        placeholder = { Text("例如：\nimprove\nConsensus - 共识\nsustain, maintain, improve") },
                        minLines = 4,
                        maxLines = 7,
                        modifier = Modifier.fillMaxWidth().testTag("bulkImportInput")
                    )

                    if (preview.candidates.isNotEmpty()) {
                        val inCatalogCount = preview.candidates.count { it.status == ImportMatchStatus.IN_CATALOG }
                        val unlistedCount = preview.candidates.count { it.status == ImportMatchStatus.UNLISTED }
                        val alreadyCount = preview.candidates.count { it.status == ImportMatchStatus.ALREADY_IN_NOTEBOOK }
                        Surface(shape = RoundedCornerShape(12.dp), color = SoftAccent.copy(alpha = 0.45f), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    "识别 ${preview.candidates.size} 个去重词条（合并重复 ${preview.duplicateCount} 次）",
                                    fontWeight = FontWeight.Bold,
                                    color = AccentColor,
                                    fontSize = 13.sp
                                )
                                Text(
                                    "词库收录 $inCatalogCount · 未收录词 $unlistedCount · 已在生词本 $alreadyCount（自动跳过）",
                                    color = Muted,
                                    fontSize = 12.sp
                                )
                            }
                        }
                        if (unlistedCount > 0) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("同时导入未收录词（仅入生词本，不进主线队列）", fontSize = 12.5.sp, modifier = Modifier.weight(1f))
                                Switch(checked = includeUnlisted, onCheckedChange = { includeUnlisted = it })
                            }
                        }
                        Text("可选归入分组标签：", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            FilterChip(
                                selected = targetGroup.isEmpty(),
                                onClick = withFeedback { targetGroup = "" },
                                border = null,
                                label = { Text("不分组", fontSize = 11.sp) }
                            )
                            groupChoices.forEach { g ->
                                FilterChip(
                                    selected = targetGroup == g,
                                    onClick = withFeedback { targetGroup = g },
                                    border = null,
                                    label = { Text(g, fontSize = 11.sp) }
                                )
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            preview.candidates.take(40).forEach { c ->
                                val (tagText, tagBg, tagInk) = when (c.status) {
                                    ImportMatchStatus.IN_CATALOG -> Triple("词库", Color(0xFFE7F7EF), Color(0xFF1F7A54))
                                    ImportMatchStatus.ALREADY_IN_NOTEBOOK -> Triple("已有", Track, Muted)
                                    ImportMatchStatus.UNLISTED -> Triple("未收录", SoftAccent, AccentColor)
                                }
                                Row(
                                    Modifier.fillMaxWidth().background(Color(0xFFFAF9FB), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        tagText,
                                        Modifier.background(tagBg, CircleShape).padding(horizontal = 6.dp, vertical = 2.dp),
                                        color = tagInk,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(c.displayEnglish, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                        Text(c.meaning, color = Muted, fontSize = 11.5.sp, maxLines = 1)
                                    }
                                }
                            }
                            if (preview.candidates.size > 40) {
                                Text("…其余 ${preview.candidates.size - 40} 词将在确认后一并导入", color = Muted, fontSize = 11.sp)
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = withFeedback(onDismiss)) { Text("取消") }
                    Button(
                        enabled = importable.isNotEmpty(),
                        onClick = withFeedback {
                            onConfirmImport(
                                importable.map { it.displayEnglish to it.meaning },
                                targetGroup.ifBlank { null }
                            )
                            onDismiss()
                        },
                        modifier = Modifier.testTag("confirmBulkImport")
                    ) { Text("确认导入 ${importable.size} 词") }
                }
            }
        }
    }
}

@Composable
internal fun DictationPdfDialog(
    title: String,
    words: List<WordEntity>,
    onDismiss: () -> Unit,
    onExported: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(DictationSheetMode.HIDE_ENGLISH) }
    var exporting by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        exporting = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val out = context.contentResolver.openOutputStream(uri, "wt")
                        ?: error("无法写入所选路径")
                    out.use { stream ->
                        DictationPdfExporter.exportToStream(context, title, words, mode, stream)
                    }
                }
            }
            exporting = false
            result.onSuccess { pages ->
                onExported("默写纸 PDF 已导出（共 ${words.size} 词，$pages 页 A4），可直接打印或分享。")
                onDismiss()
            }.onFailure {
                onExported("PDF 导出失败，请检查存储空间或重试。")
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!exporting) onDismiss() },
        title = { Text("导出可打印 PDF 默写纸") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("当前范围：$title（共 ${words.size} 词），使用内置 Noto 中文字体与 A4 自动分页排版。", color = Muted, fontSize = 12.5.sp)
                DictationSheetMode.entries.forEach { m ->
                    val selected = mode == m
                    Surface(
                        onClick = withFeedback { mode = m },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) SoftAccent else Color(0xFFF7F7FA),
                        border = BorderStroke(1.dp, if (selected) AccentColor else Line),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            Text(m.label, fontWeight = FontWeight.Bold, color = if (selected) AccentColor else MaterialTheme.colorScheme.onSurface, fontSize = 13.5.sp)
                            Text(m.subtitle, color = Muted, fontSize = 11.5.sp)
                        }
                    }
                }
                if (exporting) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                enabled = words.isNotEmpty() && !exporting,
                onClick = withFeedback {
                    launcher.launch("AnonEnglish-默写纸-${words.size}词.pdf")
                },
                modifier = Modifier.testTag("confirmExportPdf")
            ) { Text("选择位置并导出 PDF") }
        },
        dismissButton = {
            TextButton(enabled = !exporting, onClick = withFeedback(onDismiss)) { Text("取消") }
        }
    )
}
