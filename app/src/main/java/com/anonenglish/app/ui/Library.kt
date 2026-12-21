package com.anonenglish.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anonenglish.app.data.local.*
import com.anonenglish.app.model.*
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import com.anonenglish.app.viewmodel.*
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt

val LocalLibrary = staticCompositionLocalOf<LibraryViewModel> { error("Library owner missing") }

@Composable
internal fun StudyPage(title: String, back: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = withFeedback(back)) { Icon(Glyphs.Arrow, "返回", Modifier.rotate(180f)) }
            Text(title, fontWeight = FontWeight.Bold, fontSize = 21.sp)
        }
        Page(content)
    }
}

@Composable
fun LibrarySettings(back: () -> Unit) {
    val vm = LocalLibrary.current
    val style by vm.style.collectAsStateWithLifecycle()
    val pending by vm.pending.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    val save = rememberLauncherForActivityResult(CreateDocument("application/json")) { it?.let(vm::export) }
    val load = rememberLauncherForActivityResult(OpenDocument()) { it?.let(vm::read) }
    StudyPage("显示与备份", back) {
        Panel {
            Subheading("文字预览")
            Spacer(Modifier.height(12.dp))
            Text("A little practice every day.", fontSize = 19.sp, lineHeight = 28.sp)
            Text("每天练一点，日积月累就有收获。", lineHeight = 24.sp)
        }
        Panel {
            Subheading("字体")
            faceOptions.forEachIndexed { index, label ->
                Row(Modifier.fillMaxWidth().clickable(onClick = withFeedback {
                    vm.appearance(style.copy(face = index, customCountdownFace = true))
                }).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = style.face == index, onClick = null)
                    Text(label, Modifier.padding(start = 12.dp))
                }
            }
            Text("两款 Noto 字体均随应用提供，采用 SIL OFL 1.1 许可。", fontSize = 12.sp, color = Muted)
            Spacer(Modifier.height(16.dp))
            Subheading("正文字色")
            inkOptions.indices.toList().chunked(3).forEach { ids ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ids.forEach { i ->
                        val (label, rgb) = inkOptions[i]
                        val color = if (i == 0) { if (LocalPink.current) Color(0xFF40263A) else Color(0xFF152F2B) } else Color(rgb)
                        Column(Modifier.weight(1f).background(if (style.ink == i) SoftAccent else Color.Transparent,
                            MaterialTheme.shapes.medium).clickable(onClick = withFeedback { vm.appearance(style.copy(ink = i)) })
                            .padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(23.dp).background(color, CircleShape))
                            Text(label, color = color, fontSize = 13.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Subheading("字号  ${style.size}%")
            Slider(value = style.size.toFloat(), valueRange = 85f..130f, steps = 8,
                onValueChange = { vm.appearance(style.copy(size = (it / 5).roundToInt() * 5)) })
            Text("在系统字号基础上调整。按钮、提示和正误颜色保留原有对比度。", color = Muted, fontSize = 13.sp)
            TextButton(onClick = withFeedback { vm.appearance(ReadingStyle()) }) { Text("恢复默认显示") }
        }
        Panel {
            Subheading("学习数据备份")
            Text("导出两级进度、生词、熟词跳过、错因记录、打卡、答卷、暂存和重练记录。JSON 文件包含作文原文，未加密，请妥善保存。不会导出各家 API 密钥或设备设置。",
                fontSize = 14.sp, lineHeight = 22.sp, color = Muted)
            Spacer(Modifier.height(14.dp))
            MainAction("导出备份", !busy) { save.launch("AnonEnglish-${LocalDate.now()}.json") }
            OutlinedButton(onClick = withFeedback { load.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
                enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("从文件恢复") }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
    pending?.let { a ->
        AlertDialog(onDismissRequest = { vm.pending.value = null }, title = { Text("替换本机学习记录？") },
            text = { Text("备份包含 ${a.progress.size} 条学习进度、${a.mistakes.size} 个生词、${a.skippedWords.size} 个已跳过熟词和 ${a.attempts.size} 份答卷。恢复会覆盖当前记录，建议先导出本机备份。") },
            confirmButton = { TextButton(onClick = vm::restore) { Text("确认替换") } },
            dismissButton = { TextButton(onClick = { vm.pending.value = null }) { Text("取消") } })
    }
    notice?.let { message ->
        AlertDialog(onDismissRequest = { vm.notice.value = null }, text = { Text(message) },
            confirmButton = { TextButton(onClick = { vm.notice.value = null }) { Text("知道了") } })
    }
}

@Composable
internal fun ResumeCard(draft: ExamDraft, paper: ExamPaper, start: (String, ExamMode) -> Unit) {
    val library = LocalLibrary.current
    var confirm by remember { mutableStateOf(false) }
    val mode = ExamMode.fromName(draft.mode)
    Panel {
        Text("上次练到这里 · ${mode.title}", color = AccentColor, fontWeight = FontWeight.Bold)
        Text(paper.title)
        Text("剩余 ${formatDuration(mode.durationSec - draft.elapsed)}", color = Muted)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { confirm = true }) { Text("丢弃暂存") }
            FilledTonalButton(onClick = withFeedback { start(paper.id, mode) }) { Text("继续作答") }
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("丢弃这次未交卷的作答？") },
        confirmButton = { TextButton(onClick = { library.discard(paper.id, draft.mode); confirm = false }) { Text("丢弃") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("保留") } })
}

@Composable
fun CalendarScreen(state: StudyState, back: () -> Unit) {
    val vm = LocalLibrary.current
    val days by remember(state.level) { vm.days(state.level) }.collectAsStateWithLifecycle(emptyList())
    val stats = remember(days) { days.associateBy { it.day } }
    val today = state.today
    var selected by remember { mutableStateOf(today) }
    val month = YearMonth.from(selected)
    val color = AccentColor
    StudyPage("学习日历", back) {
        Panel {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { selected = selected.minusMonths(1) }) { Text("上月") }
                Subheading("${month.year} 年 ${month.monthValue} 月")
                TextButton(enabled = month < YearMonth.from(today),
                    onClick = { selected = minOf(today, selected.plusMonths(1)) }) { Text("下月") }
            }
            Row { "一二三四五六日".forEach { Text("$it", Modifier.weight(1f), color = Muted,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center) } }
            val offset = month.atDay(1).dayOfWeek.value - 1
            repeat((offset + month.lengthOfMonth() + 6) / 7) { week ->
                Row {
                    repeat(7) { weekday ->
                        val number = week * 7 + weekday + 1 - offset
                        val date = month.atDay(1).plusDays(number - 1L)
                        val checked = date.toEpochDay() in state.checkIns
                        Box(Modifier.weight(1f).height(41.dp), contentAlignment = Alignment.Center) {
                            if (number in 1..month.lengthOfMonth()) {
                                Box(Modifier.fillMaxWidth().aspectRatio(1f).background(
                                    if (selected == date) color else if (checked) SoftAccent else Color.Transparent, CircleShape)
                                    .clickable(enabled = date <= today) { selected = date },
                                    contentAlignment = Alignment.Center) {
                                    Text("$number", color = when {
                                        selected == date -> Color.White
                                        date > today -> Muted.copy(alpha = .45f)
                                        checked -> color
                                        else -> MaterialTheme.colorScheme.onSurface
                                    }, fontSize = 14.sp)
                                }
                            }
                        }
                    }
                }
            }
            val row = stats[selected.toEpochDay()]
            Spacer(Modifier.height(8.dp))
            Text("${selected.dayOfMonth} 日 · " + if (selected.toEpochDay() in state.checkIns) "已打卡" else "未打卡",
                color = color, fontWeight = FontWeight.Bold)
            Text("${state.level.title}学习 ${row?.total ?: 0} 词，认识 ${row?.known ?: 0} 词")
            Text("浅色圆点表示当天四级或六级已打卡。", color = Muted, fontSize = 12.sp)
        }
        Panel {
            Subheading("${state.level.title}掌握度 · 近 14 天")
            val series = (13 downTo 0).map { stats[selected.minusDays(it.toLong()).toEpochDay()] }
            val points = series.map { it?.let { s -> s.known.toFloat() / s.total } }
            val grid = Track
            Text(stats[selected.toEpochDay()]?.let { "当天掌握度 ${it.known * 100 / it.total}%" } ?: "当天还没有学习记录", color = color)
            Canvas(Modifier.fillMaxWidth().height(145.dp).padding(10.dp)) {
                for (i in 0..4) drawLine(grid, Offset(0f, size.height * i / 4), Offset(size.width, size.height * i / 4), 2f)
                var last: Offset? = null
                points.forEachIndexed { i, p ->
                    if (p == null) { last = null; return@forEachIndexed }
                    val here = Offset(size.width * i / 13, size.height * (1f - p))
                    last?.let { drawLine(color, it, here, 2.dp.toPx()) }
                    drawCircle(color, 4.dp.toPx(), here)
                    last = here
                }
            }
            Text("${selected.minusDays(13)}  —  $selected", color = Muted, fontSize = 13.sp)
            Text("每天最终选「认识」的词数 ÷ 当天练过的词数。没学的日期留空。", color = Muted, fontSize = 13.sp)
        }
        Panel {
            val longest = remember(state.checkIns) {
                var last = -2L
                var run = 0
                state.checkIns.sorted().maxOfOrNull { date ->
                    run = if (last + 1 == date) run + 1 else 1
                    last = date
                    run
                } ?: 0
            }
            Subheading("爱音的练习室")
            Text(if (state.streakDays >= 3) "节奏保持得真好！今天也一起练一小节吧。" else "不用一遍就会，今天多记一个也值得庆祝！",
                color = color, lineHeight = 23.sp)
            listOf("初次登台" to (state.checkIns.size to 1), "三日合奏" to (longest to 3),
                "百词练习生" to (state.masteredWordCount to 100), "首次交卷" to (state.examAttempts.size to 1)).forEach { (label, progress) ->
                val (n, target) = progress
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Glyphs.Guitar, null, tint = if (n >= target) color else Muted)
                    Text("  $label", Modifier.weight(1f))
                    Text(if (n >= target) "已达成" else "$n / $target", color = color)
                }
                Progress((n.toFloat() / target).coerceAtMost(1f))
            }
        }
    }
}
