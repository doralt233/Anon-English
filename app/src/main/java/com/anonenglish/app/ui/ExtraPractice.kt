package com.anonenglish.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.anonenglish.app.data.local.MistakeReason
import com.anonenglish.app.data.local.MistakeReasonEntity
import com.anonenglish.app.data.local.WordStatus
import com.anonenglish.app.model.*
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import com.anonenglish.app.viewmodel.StudyState
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.random.Random

internal data class MiniExercise(
    val id: String,
    val answer: String,
    val sentence: String,
    val other: String,
    val note: String
)

internal val pairs = listOf(
    MiniExercise("pair_affect", "affect", "Noise can ___ your sleep.", "effect", "affect 作动词表示影响。effect 常作名词，指结果或影响。"),
    MiniExercise("pair_accept", "accept", "Will you ___ the invitation?", "except", "accept 是接受。except 指除了……之外。"),
    MiniExercise("pair_advice", "advice", "She gave me some practical ___.", "advise", "这里需要名词 advice，表示建议。advise 是动词。"),
    MiniExercise("pair_economic", "economic", "The report predicts steady ___ growth.", "economical", "economic 指经济方面的。economical 指节约的。"),
    MiniExercise("pair_personal", "personal", "Do not share your ___ password.", "personnel", "personal 表示个人的。personnel 指全体员工或人事部门。"),
    MiniExercise("pair_lose", "lose", "Be careful not to ___ your keys.", "loose", "lose 表示丢失。loose 通常表示松的。"),
    MiniExercise("pair_quiet", "quiet", "Please keep ___ in the library.", "quite", "quiet 表示安静的。quite 作副词，表示相当。"),
    MiniExercise("pair_principal", "principal", "The school ___ spoke to the students.", "principle", "principal 可指校长。principle 是原则。"),
    MiniExercise("pair_adapt", "adapt", "It takes time to ___ to a new environment.", "adopt", "adapt to 表示适应。adopt 可表示采用、收养。"),
    MiniExercise("pair_stationery", "stationery", "I bought pens at the ___ shop.", "stationary", "stationery 是文具。stationary 表示静止的。"),
    MiniExercise("pair_desert", "desert", "Few plants survive in this dry ___.", "dessert", "desert 是沙漠。dessert 是餐后甜点。"),
    MiniExercise("pair_ensure", "ensure", "Please ___ that the door is locked.", "assure", "ensure that 表示确保。assure 通常接人，表示向某人保证。")
)

internal val phrases = listOf(
    MiniExercise("phrase_pay_attention_to", "pay attention to", "Please ___ the spelling of each word.", "take care of", "pay attention to 表示注意，to 后接名词或动名词。"),
    MiniExercise("phrase_in_spite_of", "in spite of", "We finished the race ___ the heavy rain.", "because", "in spite of 加名词表示尽管。because 后接从句。"),
    MiniExercise("phrase_look_forward_to", "look forward to", "I ___ hearing from you.", "would like to", "look forward to 表示期待，后面用 hearing。"),
    MiniExercise("phrase_be_responsible_for", "be responsible for", "Who will ___ keeping the room clean?", "be aware that", "be responsible for 指负责，后面可以接动名词。"),
    MiniExercise("phrase_make_progress", "make progress", "With regular practice, you can ___ in English.", "make a progress", "progress 表示进步时不可数，前面不用 a。"),
    MiniExercise("phrase_depend_on", "depend on", "Children often ___ their parents for support.", "depend of", "depend on 表示依靠，也可以表示取决于。"),
    MiniExercise("phrase_take_part_in", "take part in", "Hundreds of students will ___ the competition.", "take part of", "take part in 表示参加活动。"),
    MiniExercise("phrase_in_order_to", "in order to", "She left early ___ catch the first bus.", "so that", "in order to 后接动词原形。so that 后面需要完整从句。"),
    MiniExercise("phrase_keep_up_with", "keep up with", "I walk fast to ___ my friends.", "keep up to", "keep up with 表示跟上某人的速度或进度。"),
    MiniExercise("phrase_as_a_result_of", "as a result of", "The flight was delayed ___ thick fog.", "as a result", "as a result of 表示由于，后接名词。as a result 可单独引出结果。"),
    MiniExercise("phrase_make_use_of", "make use of", "We should ___ every opportunity to practice.", "make use for", "make use of 表示利用，注意介词 of。"),
    MiniExercise("phrase_be_familiar_with", "be familiar with", "A guide should ___ the area.", "be familiar to", "人熟悉某事用 be familiar with。事物为某人所熟悉用 be familiar to。")
)

/** Migrates legacy index-based SharedPreferences queues to stable exercise IDs. */
internal fun parseExerciseIds(raw: String?, deck: List<MiniExercise>): List<String> {
    if (raw == null) return deck.map { it.id }
    if (raw.isBlank()) return emptyList()
    val validIds = deck.map { it.id }.toSet()
    return raw.split(',').mapNotNull { token ->
        val t = token.trim()
        when {
            t in validIds -> t
            else -> t.toIntOrNull()?.let { idx -> deck.getOrNull(idx)?.id }
        }
    }.distinct()
}

@Composable
internal fun ExtraPractice(
    title: String,
    speak: (String) -> Unit,
    level: Level = Level.CET4,
    focusedLimit: Int? = null,
    targetReason: MistakeReason? = null
) {
    val deck = if (title == "易混词") pairs else phrases
    val byId = remember(deck) { deck.associateBy { it.id } }
    val pref = LocalContext.current.getSharedPreferences("extra", 0)
    val library = LocalLibrary.current
    val storageKey = if (title == "易混词") "ids_pairs" else "ids_phrases"
    val retryKey = "${storageKey}_retry"
    val legacyKey = title
    val legacyRetry = title + "retry"

    var remaining by rememberSaveable(title, focusedLimit) {
        mutableStateOf(
            if (focusedLimit != null) {
                deck.shuffled().take(focusedLimit.coerceIn(1, deck.size)).joinToString(",") { it.id }
            } else {
                val stored = pref.getString(storageKey, null) ?: pref.getString(legacyKey, null)
                parseExerciseIds(stored, deck).joinToString(",")
            }
        )
    }
    var retry by rememberSaveable(title, focusedLimit) {
        mutableStateOf(
            if (focusedLimit != null) ""
            else parseExerciseIds(pref.getString(retryKey, null) ?: pref.getString(legacyRetry, ""), deck).joinToString(",")
        )
    }
    var resolvedMarked by rememberSaveable(title, focusedLimit) { mutableStateOf(false) }

    val queue = remaining.split(',').filter { it in byId }
    val misses = retry.split(',').filter { it in byId }
    fun save(next: List<String>, wrong: List<String>) {
        remaining = next.joinToString(",")
        retry = wrong.joinToString(",")
        if (focusedLimit == null) {
            pref.edit()
                .putString(storageKey, remaining)
                .putString(retryKey, retry)
                .apply()
        }
    }

    val currentId = queue.firstOrNull()
    if (currentId == null) {
        LaunchedEffect(misses.isEmpty(), targetReason) {
            if (targetReason != null && misses.isEmpty() && !resolvedMarked) {
                resolvedMarked = true
                library.resolveExtraMistakeReasons(level, targetReason)
            }
        }
        Panel {
            Subheading(if (misses.isEmpty()) "本轮全部答对！" else "还有 ${misses.size} 题值得再练")
            if (targetReason != null && misses.isEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text("已更新「${targetReason.label}」专项练习状态，主线背词熟练度保持不变。", color = Muted, fontSize = 13.sp)
            }
            Spacer(Modifier.height(12.dp))
            if (misses.isNotEmpty()) MainAction("只练错题") { save(misses, emptyList()) }
            TextButton(onClick = {
                val pool = deck.map { it.id }.shuffled()
                save(if (focusedLimit != null) pool.take(focusedLimit) else pool, emptyList())
            }) { Text("打乱顺序再练") }
        }
        return
    }
    key(currentId) {
        val q = byId.getValue(currentId)
        val line = q.sentence.replace("___", q.answer)
        val reverse = rememberSaveable { Random.nextBoolean() }
        var selected by rememberSaveable { mutableStateOf("") }
        var taggedReason by rememberSaveable { mutableStateOf<MistakeReason?>(null) }
        val defaultSuggest = if (title == "易混词") MistakeReason.CONFUSABLE else MistakeReason.COLLOCATION
        Text(
            if (focusedLimit != null) "针对性专项 · 剩余 ${queue.size} 题" else "自编专项 · 剩余 ${queue.size} 题",
            color = Muted
        )
        Panel {
            Subheading(q.sentence)
            Spacer(Modifier.height(14.dp))
            val choices = listOf(q.answer, q.other)
            (if (reverse) choices.reversed() else choices).forEach { option ->
                OutlinedButton(
                    onClick = withFeedback { selected = option },
                    enabled = selected.isEmpty(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text(option) }
            }
            if (selected.isNotEmpty()) {
                val isRight = selected == q.answer
                Text(if (isRight) "答对了" else "你选了 $selected，正确答案是 ${q.answer}", color = AccentColor)
                Text(line, lineHeight = 24.sp)
                Text(q.note, color = Muted, lineHeight = 23.sp)
                TextButton(onClick = withFeedback { speak(line) }) { Text("朗读完整例句") }
                if (!isRight) {
                    val recKey = extraMistakeKey(q.id, LocalDate.now().toEpochDay())
                    MistakeReasonPicker(
                        selected = taggedReason,
                        suggested = defaultSuggest,
                        onSelect = { reason ->
                            if (taggedReason == reason) {
                                taggedReason = null
                                library.removeMistakeReason(recKey)
                            } else {
                                taggedReason = reason
                                library.recordMistakeReason(
                                    MistakeReasonEntity(
                                        recordKey = recKey,
                                        sourceType = "EXTRA",
                                        level = level,
                                        mode = title,
                                        reason = reason,
                                        createdAt = System.currentTimeMillis()
                                    )
                                )
                            }
                        }
                    )
                }
                Coach(CoachFeature.PRACTICE, "$line · ${q.note}")
                MainAction(if (queue.size == 1) "查看结果" else "下一题") {
                    save(queue.drop(1), if (!isRight) misses + currentId else misses)
                }
            }
        }
    }
}

private data class MapTile(val id: Long, val english: String, val category: Int)

private fun wordMapCategory(w: WordStatus): Int = when {
    w.skipped -> 5
    w.missed != null -> 4
    w.last == null -> 1
    w.last.rating == Rating.KNOWN -> 3
    else -> 2
}

@Composable
internal fun WordMap(
    state: StudyState,
    speak: (String) -> Unit,
    bookmark: (Long) -> Unit,
    skipWord: (Long) -> Unit = {},
    unskipWord: (Long) -> Unit = {},
    skipWords: (List<Long>) -> Unit = {},
    unskipWords: (List<Long>) -> Unit = {},
    back: () -> Unit
) {
    val labels = listOf("全部", "未学", "待巩固", "已掌握", "生词", "已跳过")
    val dark = LocalDark.current
    val shades = if (dark) listOf(
        SoftAccent,
        Color(0xFF283036),
        Color(0xFF42341F),
        Color(0xFF1D3B31),
        Color(0xFF42222B),
        Color(0xFF2E2A36)
    ) else listOf(
        SoftAccent,
        Color(0xFFE9EEF2),
        Color(0xFFFFE9BC),
        Color(0xFFBBEAD8),
        Color(0xFFFFCED6),
        Color(0xFFE3E0EA)
    )
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var chosen by rememberSaveable { mutableStateOf<Long?>(null) }
    var confirmSkip by remember { mutableStateOf<WordStatus?>(null) }
    var batchMode by rememberSaveable { mutableStateOf(false) }
    var pickedIds by remember { mutableStateOf(emptySet<Long>()) }

    var prepared by remember { mutableStateOf(Triple(emptyList<MapTile>(), emptyMap<Long, WordStatus>(), IntArray(6))) }
    LaunchedEffect(state.words) {
        prepared = withContext(Dispatchers.Default) {
            val active = state.words.filter { it.word.active }
            val tiles = ArrayList<MapTile>(active.size)
            val byId = HashMap<Long, WordStatus>(active.size)
            val counts = IntArray(6)
            counts[0] = active.size
            for (w in active) {
                val cat = wordMapCategory(w)
                tiles.add(MapTile(w.word.id, w.word.english, cat))
                byId[w.word.id] = w
                counts[cat]++
            }
            Triple(tiles, byId, counts)
        }
    }
    val (allTiles, byId, counts) = prepared
    val visible by remember(allTiles, selected) {
        derivedStateOf {
            if (selected == 0) allTiles else allTiles.filter { it.category == selected }
        }
    }
    val detail = chosen?.let { byId[it] }
    val tileShape = RoundedCornerShape(12.dp)
    val tileInk = if (dark) Color(0xFFEDE8F0) else Color(0xFF22363E)

    Column(Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 16.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = back) { Text("返回") }
                Subheading(state.level.title + "单词地图")
            }
            TextButton(
                onClick = withFeedback {
                    batchMode = !batchMode
                    pickedIds = emptySet()
                },
                modifier = Modifier.testTag("mapBatchToggle")
            ) {
                Text(if (batchMode) "完成选择" else "批量管理")
            }
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            labels.forEachIndexed { i, label ->
                val countText = if (counts[i] > 0 && i > 0) " ${counts[i]}" else ""
                FilterChip(
                    selected = selected == i,
                    onClick = { selected = i; pickedIds = emptySet() },
                    modifier = Modifier.testTag("mapFilter_$i"),
                    label = { Text(label + countText, maxLines = 1) },
                    colors = FilterChipDefaults.filterChipColors(containerColor = shades[i])
                )
            }
        }
        Text(
            if (batchMode) "已选 ${pickedIds.size} 词 · 点击色块勾选后批量跳过或恢复"
            else "共 ${visible.size} 词 · 点击色块查词，已跳过词可随时恢复",
            color = Muted,
            fontSize = 13.sp
        )
        key(selected) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(106.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                items(visible, key = { it.id }, contentType = { "tile" }) { tile ->
                    val isPicked = batchMode && tile.id in pickedIds
                    Box(
                        modifier = Modifier
                            .heightIn(min = 50.dp)
                            .clip(tileShape)
                            .background(shades[tile.category])
                            .then(if (isPicked) Modifier.border(2.dp, AccentColor, tileShape) else Modifier)
                            .clickable(onClick = withFeedback {
                                if (batchMode) {
                                    pickedIds = if (tile.id in pickedIds) pickedIds - tile.id else pickedIds + tile.id
                                } else {
                                    chosen = tile.id
                                }
                            })
                            .padding(horizontal = 4.dp, vertical = 3.dp)
                            .testTag("mapTile_${tile.english}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            tile.english,
                            color = tileInk,
                            fontSize = 14.sp,
                            fontWeight = if (isPicked) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        if (batchMode && pickedIds.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (selected == 5) {
                    Button(
                        onClick = withFeedback {
                            unskipWords(pickedIds.toList())
                            pickedIds = emptySet()
                            batchMode = false
                        },
                        modifier = Modifier.fillMaxWidth().testTag("mapBatchUnskip")
                    ) { Text("批量恢复复习（${pickedIds.size} 词）") }
                } else {
                    Button(
                        onClick = withFeedback {
                            skipWords(pickedIds.toList())
                            pickedIds = emptySet()
                            batchMode = false
                        },
                        modifier = Modifier.fillMaxWidth().testTag("mapBatchSkip")
                    ) { Text("批量暂停复习（${pickedIds.size} 词）") }
                }
            }
        }
    }

    if (detail != null) {
        val w = detail.word
        val cat = wordMapCategory(detail)
        AlertDialog(
            onDismissRequest = { chosen = null },
            title = { Text(w.english) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(labels[cat], color = AccentColor, fontWeight = FontWeight.SemiBold)
                    Text(w.definition)
                    Text(w.example)
                    Text(w.translation, color = Muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { speak(w.english) }) { Text("朗读单词") }
                        TextButton(
                            onClick = withFeedback {
                                if (detail.skipped) {
                                    unskipWord(w.id)
                                    chosen = null
                                } else {
                                    confirmSkip = detail
                                }
                            },
                            modifier = Modifier.testTag("mapDetailSkipToggle")
                        ) {
                            Text(if (detail.skipped) "恢复复习" else "已熟悉，暂停复习")
                        }
                    }
                    Coach(CoachFeature.WORD, w.english + " · " + w.example)
                }
            },
            confirmButton = { TextButton(onClick = { chosen = null }) { Text("关闭") } },
            dismissButton = { if (detail.missed == null) TextButton(onClick = { bookmark(w.id) }) { Text("加入生词本") } }
        )
    }

    confirmSkip?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmSkip = null },
            title = { Text("暂停复习「${target.word.english}」？") },
            text = { Text("暂停后该词不再加入每日背词和随身听今日组，不会删除已有学习历史和生词本记录，随时可在「已跳过」中恢复。") },
            confirmButton = {
                TextButton(
                    onClick = withFeedback {
                        skipWord(target.word.id)
                        confirmSkip = null
                        chosen = null
                    },
                    modifier = Modifier.testTag("mapConfirmSkip")
                ) { Text("确认暂停复习") }
            },
            dismissButton = {
                TextButton(onClick = withFeedback { confirmSkip = null }) { Text("取消") }
            }
        )
    }
}
