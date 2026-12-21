package com.anonenglish.app.model

enum class PlacementSection(val label: String) {
    READING("阅读词义测"),
    LISTENING("听力辨音测")
}

data class PlacementQuestion(
    val id: String,
    val section: PlacementSection,
    val tier: Int, // 1=基础, 2=核心, 3=进阶
    val prompt: String,
    val spokenText: String = "",
    val options: List<String>,
    val answerIndex: Int,
    val explanation: String
)

data class PlacementSummary(
    val readingAnswered: Int,
    val readingCorrect: Int,
    val readingUnsure: Int,
    val listeningSkipped: Boolean,
    val listeningAnswered: Int,
    val listeningCorrect: Int,
    val listeningUnsure: Int,
    val readingAccuracy: Int?,
    val listeningAccuracy: Int?,
    val suggestedDailyGoal: Int,
    val focusHint: String
)

const val PLACEMENT_UNSURE = -1

/**
 * Separate Reading & Listening placement samples at matched difficulty tiers (different items).
 * Every listening word/phrase is covered by starter/catalog offline voice assets.
 */
val readingPlacementQuestions: List<PlacementQuestion> = listOf(
    PlacementQuestion(
        id = "pr_1", section = PlacementSection.READING, tier = 1,
        prompt = "The new campus bus route will greatly ___ daily commuting for students.",
        options = listOf("improve（改善）", "ignore（忽视）", "prevent（阻止）", "borrow（借入）"),
        answerIndex = 0, explanation = "improve 表示“改善，提高”，符合新公交线路改善日常通勤的语境。"
    ),
    PlacementQuestion(
        id = "pr_2", section = PlacementSection.READING, tier = 1,
        prompt = "Choose the closest meaning of “avoid” in: One way to avoid this trap is to pause and think.",
        options = listOf("避免，避开", "接受，承认", "寻找，探索", "比较，对照"),
        answerIndex = 0, explanation = "avoid 意为“避免，避开”，常见搭配 avoid doing sth。"
    ),
    PlacementQuestion(
        id = "pr_3", section = PlacementSection.READING, tier = 2,
        prompt = "Recent studies ___ that regular sleep plays a central role in memory consolidation.",
        options = listOf("suggest（表明）", "reject（拒绝）", "afford（负担得起）", "hesitate（犹豫）"),
        answerIndex = 0, explanation = "研究类主语常搭配 suggest 表示“表明，暗示”，而非“建议”。"
    ),
    PlacementQuestion(
        id = "pr_4", section = PlacementSection.READING, tier = 2,
        prompt = "Managers were reminded to explicitly ___ their staff during the transition.",
        options = listOf("support（支持）", "replace（替换）", "postpone（推迟）", "complain（抱怨）"),
        answerIndex = 0, explanation = "explicitly support 表示“明确支持”，四级阅读高频搭配。"
    ),
    PlacementQuestion(
        id = "pr_5", section = PlacementSection.READING, tier = 2,
        prompt = "Choose the best meaning of “acquire” in: Learners acquire vocabulary through wide reading.",
        options = listOf("习得，获得", "询问，打听", "要求，需要", "放弃，中止"),
        answerIndex = 0, explanation = "acquire 表示通过努力或长期积累“获得、习得”，注意与 require/inquire 区分。"
    ),
    PlacementQuestion(
        id = "pr_6", section = PlacementSection.READING, tier = 3,
        prompt = "The committee reached a broad ___ after three hours of open debate.",
        options = listOf("consensus（共识）", "consequence（后果）", "constraint（限制）", "contrast（对比）"),
        answerIndex = 0, explanation = "reach a consensus 为四六级高频固定搭配，意为“达成共识”。"
    ),
    PlacementQuestion(
        id = "pr_7", section = PlacementSection.READING, tier = 3,
        prompt = "In academic reading, “address an issue” most commonly means:",
        options = listOf("着手解决某个问题", "寄送一封信件", "抄写一个地址", "回避敏感话题"),
        answerIndex = 0, explanation = "address 熟词僻义：作动词常表示“设法解决、处理（问题）”。"
    ),
    PlacementQuestion(
        id = "pr_8", section = PlacementSection.READING, tier = 3,
        prompt = "Long-term investment is required to ___ clean energy infrastructure.",
        options = listOf("sustain（维持，支撑）", "suspend（暂停）", "suspect（怀疑）", "surrender（放弃）"),
        answerIndex = 0, explanation = "sustain 表示“维持、使持续”，与 sustainable（可持续的）同根。"
    )
)

val listeningPlacementQuestions: List<PlacementQuestion> = listOf(
    PlacementQuestion(
        id = "pl_1", section = PlacementSection.LISTENING, tier = 1,
        prompt = "点击播放音频，选出你听到的单词中文含义：",
        spokenText = "choice",
        options = listOf("选择，选项", "机会，运气", "改变，零钱", "检查，核对"),
        answerIndex = 0, explanation = "所播单词为 choice /tʃɔɪs/，意为“选择，选项”。"
    ),
    PlacementQuestion(
        id = "pl_2", section = PlacementSection.LISTENING, tier = 1,
        prompt = "点击播放音频，选出你听到的单词中文含义：",
        spokenText = "local",
        options = listOf("当地的，本地的", "合法的，法律的", "忠诚的，忠实的", "合乎逻辑的"),
        answerIndex = 0, explanation = "所播单词为 local /ˈloʊkəl/，注意与 legal / loyal 区分读音。"
    ),
    PlacementQuestion(
        id = "pl_3", section = PlacementSection.LISTENING, tier = 2,
        prompt = "点击播放音频，选出你听到的单词中文含义：",
        spokenText = "provide",
        options = listOf("提供，供应", "保护，防护", "证明，证实", "预防，阻止"),
        answerIndex = 0, explanation = "所播单词为 provide /prəˈvaɪd/，意为“提供，供应”。"
    ),
    PlacementQuestion(
        id = "pl_4", section = PlacementSection.LISTENING, tier = 2,
        prompt = "点击播放音频，选出你听到的句子大意：",
        spokenText = "They are a good choice for many people.",
        options = listOf("对许多人来说，它们是不错的选择。", "许多人不愿意做出这样的改变。", "他们每天都会检查所有选项。", "对大家而言，机会来得并不容易。"),
        answerIndex = 0, explanation = "原句：They are a good choice for many people."
    ),
    PlacementQuestion(
        id = "pl_5", section = PlacementSection.LISTENING, tier = 2,
        prompt = "点击播放音频，选出你听到的单词中文含义：",
        spokenText = "effect",
        options = listOf("影响，效果", "努力，尝试", "效率，效能", "缺陷，缺点"),
        answerIndex = 0, explanation = "所播单词为 effect /ɪˈfekt/，注意与 effort / defect 区分元音与辅音。"
    ),
    PlacementQuestion(
        id = "pl_6", section = PlacementSection.LISTENING, tier = 3,
        prompt = "点击播放音频，选出你听到的单词中文含义：",
        spokenText = "promote",
        options = listOf("促进，推广，晋升", "承诺，答应", "保护，维护", "抗议，反对"),
        answerIndex = 0, explanation = "所播单词为 promote /prəˈmoʊt/，意为“促进，推广”。"
    ),
    PlacementQuestion(
        id = "pl_7", section = PlacementSection.LISTENING, tier = 3,
        prompt = "点击播放音频，选出你听到的单词中文含义：",
        spokenText = "maintain",
        options = listOf("维持，保持，保养", "包含，容纳", "获得，取得", "解释，说明"),
        answerIndex = 0, explanation = "所播单词为 maintain /meɪnˈteɪn/，注意与 contain / obtain 区分前缀读音。"
    ),
    PlacementQuestion(
        id = "pl_8", section = PlacementSection.LISTENING, tier = 3,
        prompt = "点击播放音频，选出你听到的句子大意：",
        spokenText = "Brains can refresh and improve with learning.",
        options = listOf("学习能让大脑焕发活力、得到提升。", "缺乏休息会让大脑难以集中精力。", "大脑只需要记忆新单词就能提升。", "阅读速度越快，学习效果就越好。"),
        answerIndex = 0, explanation = "原句：Brains can refresh and improve with learning."
    )
)

fun evaluatePlacement(
    readingAnswers: Map<String, Int>,
    listeningAnswers: Map<String, Int>,
    listeningSkipped: Boolean
): PlacementSummary {
    val rTotal = readingPlacementQuestions.size
    val rCorrect = readingPlacementQuestions.count { readingAnswers[it.id] == it.answerIndex }
    val rUnsure = readingPlacementQuestions.count { readingAnswers[it.id] == PLACEMENT_UNSURE }
    val rAcc = if (rTotal > 0) (rCorrect * 100 / rTotal) else null

    val lTotal = if (listeningSkipped) 0 else listeningPlacementQuestions.size
    val lCorrect = if (listeningSkipped) 0 else listeningPlacementQuestions.count { listeningAnswers[it.id] == it.answerIndex }
    val lUnsure = if (listeningSkipped) 0 else listeningPlacementQuestions.count { listeningAnswers[it.id] == PLACEMENT_UNSURE }
    val lAcc = if (lTotal > 0) (lCorrect * 100 / lTotal) else null

    val overall = if (lAcc != null && rAcc != null) (rAcc + lAcc) / 2 else (rAcc ?: lAcc ?: 50)
    val suggestedGoal = when {
        overall >= 85 -> 25
        overall >= 65 -> 15
        overall >= 45 -> 12
        else -> 10
    }
    val focusHint = when {
        listeningSkipped -> "本次已跳过听力样本，建议先按每日 $suggestedGoal 词推进阅读词汇，待有声环境时再补测听力辨音。"
        lAcc != null && rAcc != null && rAcc - lAcc >= 20 ->
            "阅读样本表现明显高于听力辨音，建议在每日 $suggestedGoal 词基础上多练「选词默写 → 听写」和「随身听」。"
        lAcc != null && rAcc != null && lAcc - rAcc >= 20 ->
            "听力辨音表现较稳，阅读词义与熟词僻义有提升空间，建议结合「熟词僻义」与「词根词缀」巩固。"
        overall >= 80 ->
            "本次小样本基础较稳，可以把每日目标调至 $suggestedGoal 词并搭配真题专项保持手感。"
        else ->
            "建议先从每日 $suggestedGoal 词稳步建立高频核心词基础，配合错因记录定期复盘。"
    }
    return PlacementSummary(
        readingAnswered = readingAnswers.size,
        readingCorrect = rCorrect,
        readingUnsure = rUnsure,
        listeningSkipped = listeningSkipped,
        listeningAnswered = if (listeningSkipped) 0 else listeningAnswers.size,
        listeningCorrect = lCorrect,
        listeningUnsure = lUnsure,
        readingAccuracy = rAcc,
        listeningAccuracy = lAcc,
        suggestedDailyGoal = suggestedGoal,
        focusHint = focusHint
    )
}
