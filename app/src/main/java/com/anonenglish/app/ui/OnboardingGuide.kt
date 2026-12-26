package com.anonenglish.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anonenglish.app.ui.components.AppTokens
import com.anonenglish.app.ui.components.Glyphs
import com.anonenglish.app.ui.components.pressScale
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
        subtitle = "本地优先的四六级英语备考助手，融合「爱音粉 / 薄荷青」双主题与浅暗色模式，陪你稳步推进词汇、真题与听说读写。",
        icon = Glyphs.Guitar,
        secondaryIcon = Glyphs.Ribbon,
        highlights = listOf(
            "离线大纲词库覆盖四级 4,547 词、六级 3,992 词",
            "底部四大板块：今日学习、背单词、听说读写、我的",
            "支持「跟随系统 / 浅色 / 暗色」显示模式与自定义字体字色"
        )
    ),
    TutorialStep(
        badge = "STEP 2 · 打卡与智能发音",
        title = "每日目标自定，发音随心选源",
        subtitle = "每日随机抽取并锁定当天内容，仅将实际学过或提交作答的项目计入已完成；发音优先使用系统语音，缺口音自动联网缓存。",
        icon = Glyphs.Sound,
        secondaryIcon = Glyphs.Book,
        highlights = listOf(
            "首页支持一键「继续上次练习」，单篇阅读、听力与限时模考独立保存进度",
            "中译英默写优先匹配拼写相近干扰项，答错后可对照逐字差异并标记错因",
            "可在「设置 → 语音与发音源」挑选发音源，或通过 Wi-Fi 提前缓存词单发音"
        )
    ),
    TutorialStep(
        badge = "STEP 3 · 真题与离线听力",
        title = "20 套近年真题 + 按套离线听力",
        subtitle = "收录 2023.12–2025.12 四六级公开整理卷，支持全真模考、六大专项与同屏长篇匹配，听说读写错题直通错题本。",
        icon = Glyphs.Audio,
        secondaryIcon = Glyphs.Download,
        highlights = listOf(
            "真题听力支持 A–B 区间复读、快跳 10 秒、倍速与三档实时降噪",
            "可在设置仅 Wi-Fi 按套下载 14 套去重原声，落盘前自动校验可解码性",
            "「听说读写」提交的阅读与听力答错题自动汇总至全局「错题本」"
        )
    ),
    TutorialStep(
        badge = "STEP 4 · 解析与按需 AI 助手",
        title = "离线解析全覆盖，在线 AI 自由配置",
        subtitle = "1,100 道客观题自带离线中文解析；配置自己的 API 后可解锁作文翻译逐句精批、真题一键精讲与错题举一反三。",
        icon = Glyphs.SparkPick,
        secondaryIcon = Glyphs.Pencil,
        highlights = listOf(
            "内置 9 家服务商预设，支持联网拉取模型目录、增删模型与自定义备注",
            "按服务商与模型能力自动适配采样和思考参数，设置页透明显示实际请求值",
            "密钥仅保存在手机本地，绝不写入任何导出备份文件"
        )
    ),
    TutorialStep(
        badge = "STEP 5 · 分块设置与数据迁移",
        title = "清晰分块设置，安全备份迁移",
        subtitle = "设置中心按「个性与体验」「学习与 AI」「数据与系统」分组呈现，每级子页返回都回到上一级，查找与调节更顺手。",
        icon = Glyphs.Backup,
        secondaryIcon = Glyphs.Sliders,
        highlights = listOf(
            "本地 JSON 备份支持按需勾选答题草稿、外观发音偏好与非密钥模型备注",
            "内置多线路 GitHub 版本更新检查，下载时自动校验完整性",
            "随时可在「我的 → 设置 → 更新与使用帮助」重新观看本引导"
        )
    )
)

@Composable
fun OnboardingGuideOverlay(onFinish: () -> Unit) {
    var stepIndex by rememberSaveable { mutableIntStateOf(0) }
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

            AnimatedContent(
                targetState = stepIndex,
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().weight(1f),
                transitionSpec = {
                    val forward = targetState >= initialState
                    val enter = slideInHorizontally(tween(220)) { if (forward) it / 5 else -it / 5 } + fadeIn(tween(200))
                    val exit = slideOutHorizontally(tween(180)) { if (forward) -it / 6 else it / 6 } + fadeOut(tween(140))
                    enter togetherWith exit
                },
                label = "onboardingStep"
            ) { currentIdx ->
                val step = tutorialSteps[currentIdx]
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(100.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(SoftAccent, AccentColor.copy(alpha = 0.22f))
                                )
                            )
                            .border(1.5.dp, AccentColor.copy(alpha = 0.28f), RoundedCornerShape(28.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(step.icon, null, Modifier.size(44.dp), tint = AccentColor)
                        Box(
                            Modifier
                                .align(Alignment.BottomEnd)
                                .padding(8.dp)
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(CardSurface)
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
                            .clip(CircleShape)
                            .background(SoftAccent)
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

                    Surface(
                        shape = RoundedCornerShape(AppTokens.CardRadius),
                        color = CardSurface,
                        border = BorderStroke(1.dp, Line),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            step.highlights.forEach { item ->
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        Modifier
                                            .padding(top = 2.dp)
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(SoftAccent),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Glyphs.SparkPick, null, Modifier.size(11.dp), tint = AccentColor)
                                    }
                                    Text(item, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.weight(1f))
                                }
                            }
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
                        val dotWidth by animateDpAsState(
                            targetValue = if (active) 24.dp else 8.dp,
                            animationSpec = tween(200),
                            label = "tutorialDotWidth"
                        )
                        Box(
                            Modifier
                                .height(8.dp)
                                .width(dotWidth)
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
                            shape = RoundedCornerShape(AppTokens.ButtonRadius),
                            modifier = Modifier.heightIn(min = 52.dp)
                        ) {
                            Text("上一步", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    val nextInteraction = remember { MutableInteractionSource() }
                    Button(
                        onClick = withFeedback {
                            if (isLast) onFinish() else stepIndex++
                        },
                        interactionSource = nextInteraction,
                        shape = RoundedCornerShape(AppTokens.ButtonRadius),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .pressScale(nextInteraction, 0.98f)
                            .testTag("tutorialNext")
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
