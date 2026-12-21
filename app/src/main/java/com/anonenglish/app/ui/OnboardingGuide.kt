package com.anonenglish.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anonenglish.app.ui.components.Glyphs
import com.anonenglish.app.ui.components.withFeedback
import com.anonenglish.app.ui.theme.*

private data class TutorialStep(
    val badge: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val secondaryIcon: ImageVector,
    val highlights: List<String>
)

private val tutorialSteps = listOf(
    TutorialStep(
        badge = "STEP 1 · 欢迎启程",
        title = "欢迎来到 Anon English",
        subtitle = "以千早爱音的粉色应援与海沫绿电吉他为灵感，陪你把四六级词汇、真题与听说读写一步步练扎实。",
        icon = Glyphs.Guitar,
        secondaryIcon = Glyphs.Ribbon,
        highlights = listOf(
            "离线词库含四级 4,547 条、六级 3,992 条",
            "底部四大板块：今日学习、背单词、听说读写、我的",
            "支持「爱音粉」与「薄荷青」双主题及美音 / 英音切换"
        )
    ),
    TutorialStep(
        badge = "STEP 2 · 词库与打卡",
        title = "自定义每日词数，轻松打卡",
        subtitle = "记不住的词会在本轮再出现。熟悉的词会按 1、3、7、15 天的间隔复习。",
        icon = Glyphs.Book,
        secondaryIcon = Glyphs.SparkPick,
        highlights = listOf(
            "首页点击「修改目标」或进设置，5–100 词随时调整",
            "背词页支持「认识 / 模糊 / 不认识」与选词默写抽测",
            "随时点「词库」检索全部大纲词条并收藏进生词本"
        )
    ),
    TutorialStep(
        badge = "STEP 3 · 真题模考",
        title = "20 套近年真题 + 同屏对照",
        subtitle = "涵盖 2023.12–2025.12 近年四六级完整真题，全真模拟与六大专项自由切换。",
        icon = Glyphs.Home,
        secondaryIcon = Glyphs.Audio,
        highlights = listOf(
            "听力需联网，部分试卷共用录音。阅读可以离线练习",
            "长篇阅读匹配可一键开启「同屏对照」，上下同屏速查",
            "交卷后在本机保存估分和答案，可在练习记录中复盘"
        )
    ),
    TutorialStep(
        badge = "STEP 4 · 解析与 AI 精讲",
        title = "交卷即看解析，AI 精讲可自定义",
        subtitle = "1,100 道客观题全部自带中文解析，还可一键呼叫 AI 精讲并自由定制发给模型的内容。",
        icon = Glyphs.Flame,
        secondaryIcon = Glyphs.Hairpin,
        highlights = listOf(
            "长篇匹配答错时自动附带误选段落，让 AI 对比正误差异",
            "AI 设置中可独立开关原文、参考要点、作答与误选段落",
            "单题点击「调整发送」还能发送前直接手动编辑正文与指令"
        )
    ),
    TutorialStep(
        badge = "STEP 5 · 在线 AI 批改",
        title = "按需开启在线批改",
        subtitle = "作文与翻译默认支持离线估分，接入你自己的 API 后即可升级为逐句精批与评分标准定档。",
        icon = Glyphs.Pencil,
        secondaryIcon = Glyphs.Pick,
        highlights = listOf(
            "选择服务商或填写自定义接口，先测试连接再使用",
            "批改作文与翻译前同样支持「调整发送」，手动微调评分标准与要求",
            "后续随时在「我的 → 设置 → 重新观看使用教程」再次查看本引导"
        )
    )
)

@Composable
fun OnboardingGuideOverlay(onFinish: () -> Unit) {
    var stepIndex by rememberSaveable { mutableIntStateOf(0) }
    val step = tutorialSteps[stepIndex]
    val isLast = stepIndex == tutorialSteps.lastIndex
    BackHandler {
        if (stepIndex > 0) stepIndex-- else onFinish()
    }

    Surface(
        modifier = Modifier.fillMaxSize().testTag("onboardingGuide"),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier.fillMaxSize().safeDrawingPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Glyphs.Pick, null, Modifier.size(18.dp), tint = AccentColor)
                    Text("新手引导", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AccentColor)
                }
                TextButton(
                    onClick = withFeedback(onFinish),
                    modifier = Modifier.testTag("tutorialSkip")
                ) {
                    Text("跳过", color = Muted, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
            }

            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(104.dp)
                        .clip(RoundedCornerShape(30.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(SoftAccent, AccentColor.copy(alpha = 0.22f))
                            )
                        )
                        .border(1.5.dp, AccentColor.copy(alpha = 0.3f), RoundedCornerShape(30.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(step.icon, null, Modifier.size(48.dp), tint = AccentColor)
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .border(1.dp, AccentColor.copy(alpha = 0.25f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(step.secondaryIcon, null, Modifier.size(15.dp), tint = AccentColor)
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    step.badge,
                    Modifier
                        .background(SoftAccent, CircleShape)
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    color = AccentColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    step.title,
                    fontSize = 23.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    step.subtitle,
                    color = Muted,
                    fontSize = 14.sp,
                    lineHeight = 22.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(18.dp))

                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White)
                        .border(1.dp, Line, RoundedCornerShape(20.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    step.highlights.forEach { item ->
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                Modifier
                                    .padding(top = 3.dp)
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(SoftAccent),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Glyphs.SparkPick, null, Modifier.size(10.dp), tint = AccentColor)
                            }
                            Text(item, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            Column(
                Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    tutorialSteps.indices.forEach { i ->
                        val active = i == stepIndex
                        Box(
                            Modifier
                                .height(8.dp)
                                .width(if (active) 24.dp else 8.dp)
                                .clip(CircleShape)
                                .background(if (active) AccentColor else AccentColor.copy(alpha = 0.25f))
                                .clickable(onClick = withFeedback { stepIndex = i })
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (stepIndex > 0) {
                        OutlinedButton(
                            onClick = withFeedback { stepIndex-- },
                            shape = RoundedCornerShape(15.dp),
                            modifier = Modifier.heightIn(min = 50.dp)
                        ) {
                            Text("上一步", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Button(
                        onClick = withFeedback {
                            if (isLast) onFinish() else stepIndex++
                        },
                        shape = RoundedCornerShape(15.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 50.dp).testTag("tutorialNext")
                    ) {
                        Text(
                            if (isLast) "开始学习" else "下一步（${stepIndex + 1}/${tutorialSteps.size}）",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
