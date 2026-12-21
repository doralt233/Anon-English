package com.anonenglish.app.ui

import android.content.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import com.anonenglish.app.model.*
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import com.anonenglish.app.viewmodel.StudyState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun PracticeTools(title:String, state:StudyState, accent:Accent, speak:(String)->Unit,
                           miss:(Long)->Unit, papers:(Level)->List<ExamPaper>, open:(String,ExamMode)->Unit, back:()->Unit) {
    StudyPage(title,back) {
        when(title) {
            "易混词","固定搭配" -> ExtraPractice(title, speak, state.level)
            "随身听" -> RadioControls(state,accent)
            "真题词频" -> Frequency(state,speak,papers,open)
            else -> Ladder(state,title == "熟词僻义",speak,miss)
        }
    }
}

@Composable
private fun RadioControls(state:StudyState,accent:Accent) {
    val c = LocalContext.current
    val status by VocabRadio.state.collectAsStateWithLifecycle()
    var source by rememberSaveable { mutableIntStateOf(0) }
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var gap by rememberSaveable { mutableIntStateOf(1) }
    var loop by rememberSaveable { mutableStateOf(false) }
    var minutes by rememberSaveable { mutableIntStateOf(15) }
    var uk by rememberSaveable { mutableStateOf(accent == Accent.UK) }
    val words = when(source) {
        1 -> state.mistakes.map { it.word }
        2 -> state.studied
        else -> state.round.practiceDeck.take(state.dailyGoal)
    }
    fun send(action:String) { c.startService(Intent(c,VocabRadio::class.java).setAction(action)) }
    Panel {
        Subheading(status.text)
        if (status.running) Row {
            TextButton(onClick={ send("toggle") }) { Text(if(status.paused) "继续" else "暂停") }
            TextButton(onClick={ send("next") }) { Text("下一词") }
            TextButton(onClick={ send("stop") }) { Text("停止") }
        }
        Text("支持锁屏播放 · 切换设置后重新开始生效",color=Muted)
        if (status.running && !c.getSystemService(android.app.NotificationManager::class.java)!!.areNotificationsEnabled()) {
            TextButton(onClick={
                c.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,c.packageName))
            }) { Text("允许通知后可用通知栏控制播放") }
        }
    }
    Panel {
        Subheading("${state.level.title} · ${words.size} 词")
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            listOf("今日组","生词本","今日已学").forEachIndexed { i,label ->
                FilterChip(source==i,{source=i},{Text(label)})
            }
        }
        listOf("英文 → 释义 → 英文","英文 → 例句 → 译文","仅英文盲听").forEachIndexed { i,label ->
            TextButton(onClick={ mode=i }) { Text((if(i==mode) "●  " else "○  ")+label) }
        }
        Row {
            FilterChip(uk,{uk=!uk},{Text(if(uk) "英音" else "美音")})
            FilterChip(loop,{loop=!loop},{Text("循环播放")})
        }
        Text("朗读间隔  ${gap} 秒")
        Slider(gap.toFloat(),{gap=it.toInt()},valueRange=0f..5f,steps=4)
        Text("定时停止")
        Row(Modifier.horizontalScroll(rememberScrollState())) { listOf(5,15,30,60).forEach { n ->
            FilterChip(minutes==n,{minutes=n},{ Text("${n}分") })
        } }
        MainAction(if(words.isEmpty()) "此列表暂无单词" else if(status.running) "重新播放" else "开始播放",words.isNotEmpty()) {
            VocabRadio.start(c,Playlist(words,if(uk) Accent.UK else Accent.US,mode,gap,loop,minutes))
        }
    }
}

internal data class Hit(val id:String,val mode:ExamMode,val title:String,val text:String,val count:Int)
internal fun frequency(papers:List<ExamPaper>,word:String):List<Hit> {
    val key = word.trim()
    if (key.isEmpty()) return emptyList()
    val pattern = Regex("(?<![A-Za-z])"+Regex.escape(key)+"(?![A-Za-z])",RegexOption.IGNORE_CASE)
    val seen = hashSetOf<String>()
    val hits = mutableListOf<Hit>()
    val split = Regex("(?<=[.!?])\\s+")
    val spaces = Regex("\\s+")
    for(p in papers) {
        if (p.id=="cet6-202506-3" && papers.any { it.id=="cet6-202506-2" }) continue
        val parts = listOf("选词填空" to p.banked.passage) +
            p.matching.paragraphs.map { "长篇匹配 "+it.key to it.text } +
            p.careful.mapIndexed { i,v -> "仔细阅读 "+(i+1) to v.passage }
        for ((section,raw) in parts) {
            val passage = raw.replace(spaces," ").trim()
            if (!seen.add(passage.lowercase())) continue
            for(sentence in passage.split(split)) {
                val n = pattern.findAll(sentence).count()
                if (n>0) hits.add(Hit(p.id,when {
                    section.startsWith("选词") -> ExamMode.BANKED
                    section.startsWith("长篇") -> ExamMode.MATCHING
                    else -> ExamMode.CAREFUL
                },p.title+" · "+section,sentence,n))
            }
        }
    }
    return hits
}

@Composable
private fun Frequency(state:StudyState,speak:(String)->Unit,papers:(Level)->List<ExamPaper>,open:(String,ExamMode)->Unit) {

    var query by rememberSaveable { mutableStateOf(state.round.current?.word?.english ?: "study") }
    var level by rememberSaveable { mutableStateOf(state.level) }
    var count by remember(query,level) { mutableIntStateOf(5) }
    var hits by remember { mutableStateOf<List<Hit>?>(null) }
    LaunchedEffect(query, level) {
        hits = null
        delay(200)
        hits = withContext(Dispatchers.Default) { frequency(papers(level),query) }
    }
    Panel {
        Row { Level.entries.forEach { item ->
            FilterChip(item==level,{level=item},{Text(item.title)})
        } }
        OutlinedTextField(query,{query=it.take(60)},singleLine=true,label={Text("输入英文单词或短语")},modifier=Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        Text("收录 10 套 · 只统计阅读正文，按原词形匹配，重复材料去重。未补填空缺词。",color=Muted)
        Subheading(hits?.let { "共 ${it.sumOf { h -> h.count }} 次 · ${it.size} 条片段" } ?: "查询中…")
    }
    hits.orEmpty().take(count).forEach { hit ->
        Panel {
            Text(hit.title,color=AccentColor)
            val ink = AccentColor
            Text(buildAnnotatedString {
                append(hit.text)
                if(query.isNotBlank()) Regex("(?<![A-Za-z])"+Regex.escape(query.trim())+"(?![A-Za-z])",RegexOption.IGNORE_CASE)
                    .findAll(hit.text).forEach { addStyle(SpanStyle(color=ink,fontWeight=FontWeight.Bold),it.range.first,it.range.last+1) }
            },lineHeight=26.sp)
            Row {
            TextButton(onClick={open(hit.id,hit.mode)}) { Text("练本卷此题型") }
            TextButton(onClick={speak(hit.text)}) { Text("朗读片段") }
            }
            Coach(CoachFeature.EXAM,query+" · "+hit.text)
        }
    }
    if (count < hits.orEmpty().size) MainAction("再看 5 条") { count+=5 }
}
