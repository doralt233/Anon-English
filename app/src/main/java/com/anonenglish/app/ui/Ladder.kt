package com.anonenglish.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import com.anonenglish.app.viewmodel.StudyState
import kotlin.random.Random

internal data class Cue(val word:String,val meaning:String,val clue:String,val sentence:String)
internal val pictures = listOf(
    Cue("bridge","桥梁","🌉","The train crossed a long ___ over the river."),
    Cue("camera","照相机","📷","I used my ___ to take a photo."),
    Cue("bicycle","自行车","🚲","She rides her ___ to school on two wheels."),
    Cue("umbrella","雨伞","☂️","It started raining, so I opened my ___."),
    Cue("mountain","山","⛰️","We climbed to the top of the ___."),
    Cue("hospital","医院","🏥","The ambulance took him to the ___."),
    Cue("airplane","飞机","✈️","The ___ took off from the airport."),
    Cue("battery","电池","🔋","My phone needs a new ___ to hold a charge."),
    Cue("key","钥匙","🔑","I turned the ___ in the lock."),
    Cue("globe","地球仪","🌍","The teacher spun a ___ to show us Africa."),
    Cue("guitar","吉他","🎸","She played a song on her electric ___."),
    Cue("microscope","显微镜","🔬","We examined cells under a ___."),
    Cue("apple","苹果","🍎","She picked a red ___ from the tree."),
    Cue("clock","时钟","🕒","The wall ___ shows three o’clock."),
    Cue("envelope","信封","✉️","He put the letter in an ___."),
    Cue("rainbow","彩虹","🌈","After the rain, a colorful ___ appeared in the sky."),
    Cue("satellite","人造卫星","🛰️","The ___ sends pictures of Earth from space."),
    Cue("anchor","锚","⚓","The ship dropped its ___ to stay in place."),
    Cue("telescope","望远镜","🔭","We looked at the moon through a ___."),
    Cue("magnet","磁铁","🧲","A ___ attracts iron."),
    Cue("violin","小提琴","🎻","She held the ___ under her chin and drew the bow."),
    Cue("diamond","钻石","💎","A single ___ sparkled on the ring."),
    Cue("basket","篮子","🧺","She carried a woven ___ full of fruit."),
    Cue("rocket","火箭","🚀","The ___ carried a spacecraft into orbit.")
)
internal val senses = listOf(
    Cue("address","着手解决","地址","We need to address the problem of food waste."),
    Cue("present","展示","礼物","Students will present their findings tomorrow."),
    Cue("figure","认为","数字","I figure we can finish before noon."),
    Cue("issue","签发","问题","Only this office can issue a passport."),
    Cue("subject","使遭受","科目","Do not subject the samples to heat."),
    Cue("account","解释","账户","How do you account for this difference?"),
    Cue("book","预订","书","Please book a room for two nights."),
    Cue("fine","罚款","很好的","Drivers who park here must pay a fine."),
    Cue("charge","收费","充电","How much do you charge for delivery?"),
    Cue("plant","工厂","植物","The car plant employs 500 workers."),
    Cue("capital","资金","首都","They need capital to start a business."),
    Cue("bear","忍受","熊","I cannot bear the noise any longer."),
    Cue("cover","足够支付","封面","The grant will cover all travel costs."),
    Cue("sound","合理可靠的","声音","The advice is based on sound evidence."),
    Cue("spring","泉水源头","春天","The stream begins at a mountain spring."),
    Cue("last","持续","最后的","The meeting may last two hours."),
    Cue("match","相配","比赛","These shoes match your coat."),
    Cue("stage","举办","舞台","The students plan to stage a concert."),
    Cue("novel","新颖的","小说","The team proposed a novel solution."),
    Cue("sentence","判刑","句子","The judge will sentence him on Friday."),
    Cue("practice","惯例","练习","It is common practice to check the figures twice."),
    Cue("mean","吝啬的","意思是","He is mean with money and never leaves a tip."),
    Cue("interest","利息","兴趣","The bank pays interest on savings."),
    Cue("class","等级","班级","We traveled in first class.")
)
private val translations = listOf(
    "我们需要解决食物浪费问题。","学生明天将展示研究结果。","我想我们能在中午前完成。","只有这个办事处可以签发护照。",
    "不要让样品受热。","你怎么解释这个差异？注意 account for 要连起来理解。","请预订两晚的房间。","在这里停车的司机必须缴纳罚款。",
    "送货收多少钱？","这家汽车厂雇用了 500 名工人。","他们需要资金来创业。","我再也受不了这噪声了。",
    "这笔补助足够支付全部差旅费。","这项建议有可靠的证据支持。","这条溪流发源于山泉。","会议可能持续两个小时。",
    "这双鞋跟你的外套很搭。","学生们计划举办音乐会。","团队提出了一个新颖的解决方案。","法官将在周五对他判刑。",
    "反复核对数字是惯例。","他在钱上很小气，从不给小费。","银行为存款支付利息。","我们乘坐头等舱出行。"
)
internal val steps = listOf("看图选词","英选中","听音选义","中选英","组合拼写","补全字母","语境选词","独立默写","听写")
internal fun adjust(stage:Int,correct:Boolean) = (stage + if(correct) 1 else -1).coerceIn(0,8)

@Composable
internal fun Ladder(
    state: StudyState,
    special: Boolean,
    speak: (String) -> Unit,
    miss: (Long) -> Unit,
    focusedLimit: Int? = null,
    onFocusedFinished: () -> Unit = {}
) {
    var course by rememberSaveable { mutableStateOf(false) }
    var vocabulary by remember { mutableStateOf<List<Cue>?>(null) }
    LaunchedEffect(special, state.level, state.activeWordCount, state.skippedWordCount) {
        if (special) return@LaunchedEffect
        vocabulary = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val single = Regex("[a-zA-Z]{3,18}")
            state.round.practiceDeck.sortedBy { it.id }.mapNotNull { w ->
                if (!w.english.matches(single)) return@mapNotNull null
                val gap = Regex("(?i)\\b"+Regex.escape(w.english)+"\\b")
                if (!gap.containsMatchIn(w.example)) return@mapNotNull null
                Cue(w.english,w.meaning,"",w.example.replace(gap,"___"))
            }
        }
    }
    if (course && vocabulary==null) { CircularProgressIndicator(); return }
    if (!special && vocabulary.orEmpty().size >= 4) Row {
        FilterChip(!course,{course=false},{Text("图解入门")})
        FilterChip(course,{course=true},{Text(state.level.title+"词库")})
    }
    var group by rememberSaveable { mutableIntStateOf(0) }
    val groups = remember(vocabulary) { vocabulary.orEmpty().chunked(10).toMutableList().apply {
        if(size > 1 && last().size < 4) {
            val rest = removeAt(lastIndex)
            this[lastIndex] = last() + rest
        }
    } }
    if (course && groups.isNotEmpty()) Row {
        TextButton(onClick={group=(group-1).coerceAtLeast(0)},enabled=group>0) { Text("上一组") }
        TextButton(onClick={group=(group+1)%groups.size}) { Text("第 ${group+1} / ${groups.size} 组 · 换组") }
    }
    val focusedSenses = remember(special, focusedLimit) {
        if (special && focusedLimit != null) senses.shuffled().take(focusedLimit.coerceIn(1, senses.size)) else null
    }
    val deck = when {
        focusedSenses != null -> focusedSenses
        special -> senses
        course && groups.isNotEmpty() -> groups[group % groups.size]
        else -> pictures
    }
    val senseTranslationMap = remember { senses.mapIndexed { idx, c -> c.word to translations[idx] }.toMap() }
    var focusedDoneCount by rememberSaveable(focusedLimit) { mutableIntStateOf(0) }
    var focusedWrongCount by rememberSaveable(focusedLimit) { mutableIntStateOf(0) }
    if (focusedSenses != null && focusedDoneCount >= focusedSenses.size) {
        LaunchedEffect(focusedWrongCount) {
            if (focusedWrongCount == 0) onFocusedFinished()
        }
        Panel {
            Subheading(if (focusedWrongCount == 0) "熟词僻义针对练全部答对！" else "本轮完成 · 答对 ${focusedSenses.size - focusedWrongCount} / ${focusedSenses.size} 题")
            Spacer(Modifier.height(8.dp))
            Text(
                if (focusedWrongCount == 0) "已更新「熟词僻义」错因状态，主线背词熟练度保持不变。"
                else "可以再练一组巩固常见词的考场熟词僻义。",
                color = Muted
            )
            Spacer(Modifier.height(10.dp))
            MainAction("再来一组") { focusedDoneCount = 0; focusedWrongCount = 0 }
        }
        return
    }
    key(course,group) {
        val first = if (course) 1 else 0
        val prefs = LocalContext.current.getSharedPreferences("ladder",0)
        val offset = if(special) "sense" else if(course) state.level.name+group else "picture"
        var turn by rememberSaveable { mutableIntStateOf(prefs.getInt(offset,0)) }
        val cue = deck[turn % deck.size]
        val name = cue.word
        var manual by rememberSaveable { mutableIntStateOf(-1) }
        val level = if (special) -2 else if(manual>=0) manual else prefs.getInt("stage:$name",first).coerceAtLeast(first)
        val stage = rememberSaveable(turn,manual) { level }
        if (!special) {
            Text("${deck.size} 词 · 自动模式按每个词的上次表现升降一级",color=Muted)
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                (listOf("自动")+steps).forEachIndexed { i,label ->
                    if(i!=1 || !course) FilterChip(manual==i-1,{manual=i-1},{ Text(label) })
                }
            }
        }
        key(turn,stage,manual) {
            var input by rememberSaveable { mutableStateOf("") }
            var checked by rememberSaveable { mutableStateOf(false) }
            var chosen by rememberSaveable { mutableStateOf("") }
            val seed = rememberSaveable { Random.nextInt() }
            val random = Random(seed)
            val goal = if(special || stage in 1..2) cue.meaning else name
            val choices = remember(seed) {
                val others = if (special || stage in 1..2) deck.map { it.meaning } else deck.map { it.word }
                val extras = if(special) listOf(cue.clue) else emptyList()
                ((others.distinct() - goal - extras).shuffled(random).take(3-extras.size)+extras+goal).shuffled(random)
            }
            val chunks = remember(seed) {
                val parts = name.chunked(if(name.length < 5) 1 else 2)
                parts.shuffled(random).let { if(it==parts) parts.reversed() else it }
            }
            val right = input.trim().equals(goal,true)
            fun submit(value:String) {
                if(checked || value.isBlank()) return
                input=value
                checked=true
                val ok = goal.equals(value.trim(),true)
                if (!special) prefs.edit().putInt("stage:$name",adjust(stage,ok)).apply()
                if(!ok) state.words.firstOrNull { it.word.english.equals(name,true) }?.let { miss(it.word.id) }
            }
            LaunchedEffect(stage,turn) { if(!checked && (stage==2 || stage==8)) speak(name) }
            Panel {
                Text("${turn%deck.size+1} / ${deck.size}   ·   "+if(special) "选择目标单词在句中的含义" else "第 ${stage+1} 级 · "+steps[stage],color=AccentColor)
                Spacer(Modifier.height(12.dp))
                when(stage) {
                    -2 -> { Subheading(name); Text(cue.sentence,lineHeight=26.sp) }
                    0 -> Text(cue.clue,fontSize=52.sp,lineHeight=66.sp)
                    1 -> Subheading(name)
                    2,8 -> OutlinedButton(onClick={speak(name)}) { Text("再听一次") }
                    6 -> { Text(cue.sentence,lineHeight=26.sp); if(course) Text(cue.meaning,color=Muted) }
                    else -> Subheading(cue.meaning)
                }
                Spacer(Modifier.height(10.dp))
                if(checked) {
                    Subheading(if(right) "答对了！" else "再记一次 · 你的答案是 $input")
                    Text("$name  ·  ${cue.meaning}")
                    if(special) {
                        Text("常见义是「${cue.clue}」，这里表示「${cue.meaning}」。")
                        Text(senseTranslationMap[name].orEmpty(), color = Muted)
                    }
                    val line=cue.sentence.replace("___",name)
                    if(!special) Text(line)
                    Coach(com.anonenglish.app.model.CoachFeature.PRACTICE,"$name · ${cue.meaning} · $line")
                    TextButton(onClick={speak(line)}) { Text("朗读例句") }
                    MainAction(
                        if (focusedSenses != null && focusedDoneCount + 1 >= focusedSenses.size) "查看结果"
                        else if (turn % deck.size == deck.lastIndex) "完成一轮，继续练"
                        else "下一题"
                    ) {
                        if (focusedSenses != null) {
                            if (!right) focusedWrongCount++
                            focusedDoneCount++
                        }
                        turn++
                        if (focusedSenses == null) prefs.edit().putInt(offset, turn).apply()
                    }
                } else if(stage==4) {
                    Text(input.ifBlank { "依次点击字母块" })
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        chunks.forEachIndexed { i,s ->
                            OutlinedButton(onClick={chosen+=i.toString(); input+=s}, enabled=i.toString() !in chosen,contentPadding=PaddingValues(6.dp)) {Text(s)}
                        }
                    }
                    TextButton(onClick={input="";chosen=""}) { Text("重新组合") }
                    MainAction("核对",input.length==goal.length) { submit(input) }
                } else if(stage in listOf(5,7,8)) {
                    if(stage==5) Subheading(name.mapIndexed { i,c -> if(i%2==0) c else '_' }.joinToString(" "))
                    OutlinedTextField(input,{input=it.take(60)},label={Text("输入完整单词")},singleLine=true)
                    MainAction("核对",input.isNotBlank()) {submit(input)}
                } else choices.forEach { value ->
                    OutlinedButton(modifier=Modifier.fillMaxWidth(),onClick=withFeedback { submit(value) }) { Text(value) }
                }
                if (!checked) TextButton(onClick={ submit("不会") }) { Text("不会，查看答案") }
            }
        }
    }
}
