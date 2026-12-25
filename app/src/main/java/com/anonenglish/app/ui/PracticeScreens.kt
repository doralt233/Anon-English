package com.anonenglish.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anonenglish.app.data.local.WordEntity
import com.anonenglish.app.model.*
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import com.anonenglish.app.viewmodel.StudyState

@Composable
fun ProfileScreen(
    state: StudyState,
    speak: (String) -> Unit,
    remove: (Long) -> Unit,
    openSettings: () -> Unit = {},
    calendar: () -> Unit = {},
    review: () -> Unit = {},
    openExam: () -> Unit = {},
    openAdaptivePlan: () -> Unit = {},
    openPlacement: () -> Unit = {},
    openPhotoLookup: () -> Unit = {},
    onBulkImport: (List<Pair<String, String>>, String?) -> Unit = { _, _ -> }
) {
    val lib = LocalLibrary.current
    val groupTags by remember(state.level) { lib.wordGroupTags(state.level) }.collectAsStateWithLifecycle(emptyList())
    val groupsByWord = remember(groupTags) {
        groupTags.groupBy({ it.wordId }, { it.groupName }).mapValues { it.value.toSet() }
    }
    val allGroups = remember(groupTags) {
        groupTags.map { it.groupName }.distinct().sorted()
    }

    var selectedGroup by rememberSaveable { mutableStateOf("全部") }
    var editingGroupWord by remember { mutableStateOf<WordEntity?>(null) }
    var showBulkImport by remember { mutableStateOf(false) }
    var showPdfExport by remember { mutableStateOf(false) }

    val filteredMistakes = remember(state.mistakes, groupsByWord, selectedGroup) {
        when (selectedGroup) {
            "全部" -> state.mistakes
            "未分组" -> state.mistakes.filter { groupsByWord[it.word.id].isNullOrEmpty() }
            else -> state.mistakes.filter { selectedGroup in groupsByWord[it.word.id].orEmpty() }
        }
    }

    var removing by remember { mutableStateOf<WordEntity?>(null) }
    LazyColumn(
        Modifier.fillMaxSize().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = 600.dp),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "profile-header", contentType = "header") {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Heading("我的")
                FilledTonalButton(
                    onClick = withFeedback(openSettings),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Icon(Glyphs.Sliders, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("设置", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
            Spacer(Modifier.height(16.dp))
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(36.dp).background(SoftAccent, RoundedCornerShape(11.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Glyphs.Calendar, null, Modifier.size(19.dp), tint = AccentColor)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Subheading(if (state.checkedIn) "今日已打卡" else "今日还未打卡")
                        Text("完成任一级的当日词组，每天记一次。", color = Muted, fontSize = 12.5.sp)
                    }
                }
                Spacer(Modifier.height(14.dp))
                SubCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
                    Text(
                        "连续 ${state.streakDays} 天　累计 ${state.checkIns.size} 天",
                        fontSize = 17.5.sp,
                        color = AccentColor,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = withFeedback(calendar),
                        shape = RoundedCornerShape(AppTokens.InnerRadius),
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                    ) { Text("学习日历", fontWeight = FontWeight.SemiBold) }
                    FilledTonalButton(
                        onClick = withFeedback(review),
                        shape = RoundedCornerShape(AppTokens.InnerRadius),
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                    ) { Text("错题本", fontWeight = FontWeight.SemiBold) }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = withFeedback(openAdaptivePlan),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("openAdaptivePlan"),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) { Text("备考计划", fontSize = 13.sp) }
                    OutlinedButton(
                        onClick = withFeedback(openPlacement),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("openPlacement"),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) { Text("摸底自测", fontSize = 13.sp) }
                    OutlinedButton(
                        onClick = withFeedback(openPhotoLookup),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("openPhotoLookup"),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) { Text("选图取词", fontSize = 13.sp) }
                }
            }
            Spacer(Modifier.height(14.dp))
            Panel {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Subheading("${state.level.title}词库与模考")
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "词库已学 ${state.learnedWordCount} / ${state.activeWordCount} 词 · 真题已完成 ${state.examAttempts.size} 次",
                            color = Muted,
                            fontSize = 13.sp
                        )
                    }
                    TextButton(onClick = withFeedback(openExam)) {
                        Text("真题中心", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item(key = "notebook-header", contentType = "sectionHeader") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Subheading("${state.level.title}生词本 · ${state.mistakes.size} 词", Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        TextButton(
                            onClick = withFeedback { showBulkImport = true },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 30.dp).testTag("openBulkImport")
                        ) { Text("批量导入", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                        TextButton(
                            enabled = filteredMistakes.isNotEmpty(),
                            onClick = withFeedback { showPdfExport = true },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 30.dp).testTag("openPdfExport")
                        ) { Text("默写 PDF", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }
                if (state.mistakes.isNotEmpty() || allGroups.isNotEmpty()) {
                    val chips = listOf("全部", "未分组") + allGroups
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        chips.forEach { g ->
                            val selected = selectedGroup == g
                            FilterChip(
                                selected = selected,
                                onClick = withFeedback { selectedGroup = g },
                                border = null,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AccentColor,
                                    selectedLabelColor = Color.White,
                                    containerColor = Track,
                                    labelColor = Muted
                                ),
                                label = { Text(g, fontSize = 12.sp) }
                            )
                        }
                    }
                }
            }
        }

        if (filteredMistakes.isEmpty()) {
            item(key = "notebook-empty", contentType = "empty") {
                Panel {
                    Text(
                        if (state.mistakes.isEmpty()) "精读收藏的词、写作词组、批量导入和没记住的单词都会出现在这里。"
                        else "「$selectedGroup」分组下暂时还没有生词，点单词卡片的「分组」即可归类。",
                        color = Muted
                    )
                }
            }
        }

        items(filteredMistakes, key = { it.word.id }, contentType = { "word" }) { item ->
            val tags = groupsByWord[item.word.id].orEmpty()
            ReviewRow(
                word = item.word,
                speak = speak,
                misses = item.missed,
                groups = tags,
                onEditGroups = { editingGroupWord = item.word },
                remove = { removing = item.word }
            )
        }
    }

    removing?.let { word ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("移出「${word.english}」？") },
            text = { Text("学习进度和打卡记录会保留。") },
            confirmButton = {
                TextButton(onClick = withFeedback { remove(word.id); removing = null }) { Text("移出") }
            },
            dismissButton = { TextButton(onClick = withFeedback { removing = null }) { Text("取消") } }
        )
    }

    editingGroupWord?.let { word ->
        val current = groupsByWord[word.id].orEmpty()
        WordGroupEditorDialog(
            word = word,
            currentGroups = current,
            allGroups = allGroups,
            onToggleGroup = { group, add ->
                if (add) lib.addWordGroupTag(word.id, state.level, group)
                else lib.removeWordGroupTag(word.id, group)
            },
            onDismiss = { editingGroupWord = null }
        )
    }

    if (showBulkImport) {
        VocabBulkImportDialog(
            level = state.level,
            catalog = state.words,
            allGroups = allGroups,
            onConfirmImport = { entries, group -> onBulkImport(entries, group) },
            onDismiss = { showBulkImport = false }
        )
    }

    if (showPdfExport) {
        val label = if (selectedGroup == "全部") "${state.level.title}生词本" else "${state.level.title}生词本 · $selectedGroup"
        DictationPdfDialog(
            title = label,
            words = filteredMistakes.map { it.word },
            onDismiss = { showPdfExport = false },
            onExported = { msg -> lib.notice.value = msg }
        )
    }
}

@Composable
fun ReviewRow(
    word: WordEntity,
    speak: (String) -> Unit,
    misses: Int? = null,
    groups: Set<String> = emptySet(),
    onEditGroups: (() -> Unit)? = null,
    remove: (() -> Unit)? = null
) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Subheading(word.english)
                Text(word.definition, color = Muted)
            }
            SpeakButton("朗读 ${word.english}") { speak(word.english) }
        }
        if (groups.isNotEmpty()) {
            Row(
                Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                groups.sorted().forEach { g ->
                    Text(
                        g,
                        Modifier.background(SoftAccent, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
                        color = AccentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
        if (misses != null && remove != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        misses > 0 -> "未记住 $misses 次"
                        word.source == "写作练手" -> "写作收藏"
                        word.source == "批量导入" -> "批量导入"
                        word.source == "选图取词" -> "选图取词"
                        else -> "手动收藏"
                    },
                    Modifier.weight(1f),
                    color = Muted,
                    fontSize = 14.sp
                )
                if (onEditGroups != null) {
                    TextButton(onClick = withFeedback(onEditGroups)) { Text("分组") }
                }
                TextButton(onClick = withFeedback(remove)) { Text("移出生词本") }
            }
        }
    }
}
