package com.anonenglish.app.data

data class RootDerivative(
    val word: String,
    val pos: String,
    val breakdown: String,
    val meaning: String
)

data class WordRootFamily(
    val id: String,
    val root: String,
    val coreMeaning: String,
    val etymology: String,
    val source: String,
    val derivatives: List<RootDerivative>,
    val collocations: List<String>,
    val mnemonicNote: String
)

private const val ETYM_SOURCE = "词源依据：Oxford English Dictionary / Online Etymology Dictionary 公开拉丁与希腊词根条目"

/**
 * 30 verifiable high-frequency CET-4/6 word root families.
 * Strictly separates documented etymology from optional learner mnemonics.
 */
val wordRootFamilies: List<WordRootFamily> = listOf(
    WordRootFamily(
        id = "root_spect",
        root = "spect / spic",
        coreMeaning = "看，观察",
        etymology = "源自拉丁语 specere（看、观察），过去分词词干 spect-。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("respect", "v./n.", "re-(回头) + spect(看)", "尊重，敬重；方面"),
            RootDerivative("inspect", "v.", "in-(向内) + spect(看)", "检查，视察"),
            RootDerivative("aspect", "n.", "a-(向) + spect(看)", "方面，外观"),
            RootDerivative("perspective", "n.", "per-(穿透) + spect(看) + -ive", "视角，观点")
        ),
        collocations = listOf("in this respect（在这方面）", "from a new perspective（从新视角）"),
        mnemonicNote = "助记联想（非词源）：把 spect 记成“眼镜（spectacles）”，戴上眼镜仔细看。"
    ),
    WordRootFamily(
        id = "root_port",
        root = "port",
        coreMeaning = "搬运，承载",
        etymology = "源自拉丁语 portare（携带、运送）。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("support", "v./n.", "sup-(在下方) + port(承载)", "支持，支撑"),
            RootDerivative("transport", "v./n.", "trans-(跨越) + port(运送)", "运输，交通"),
            RootDerivative("import", "v./n.", "im-(向内) + port(运送)", "进口，输入"),
            RootDerivative("portable", "adj.", "port(携带) + -able(可…的)", "便携的，轻便的")
        ),
        collocations = listOf("public transport（公共交通）", "support a family（养家糊口）"),
        mnemonicNote = "助记联想（非词源）：港口（port）就是货船来回搬运货物的地方。"
    ),
    WordRootFamily(
        id = "root_duc",
        root = "duc / duct",
        coreMeaning = "引导，带来",
        etymology = "源自拉丁语 ducere（引导、带领），过去分词词干 duct-。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("produce", "v.", "pro-(向前) + duce(引出)", "生产，产生"),
            RootDerivative("reduce", "v.", "re-(回/退) + duce(引导)", "减少，降低"),
            RootDerivative("conduct", "v./n.", "con-(共同) + duct(引导)", "实施，举止；传导"),
            RootDerivative("educate", "v.", "e-(向外) + duc(引导) + -ate", "教育，培养")
        ),
        collocations = listOf("conduct a survey（开展调查）", "reduce pressure（减轻压力）"),
        mnemonicNote = "助记联想（非词源）：教育（educate）原意就是把潜能“向外引导出来”。"
    ),
    WordRootFamily(
        id = "root_struct",
        root = "struct",
        coreMeaning = "建造，堆叠",
        etymology = "源自拉丁语 struere（堆砌、建造），过去分词词干 struct-。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("structure", "n.", "struct(建造) + -ure", "结构，建筑物"),
            RootDerivative("construct", "v.", "con-(共同) + struct(建造)", "建造，构筑"),
            RootDerivative("instruct", "v.", "in-(向内) + struct(建立)", "指导，指示"),
            RootDerivative("destructive", "adj.", "de-(向下/拆) + struct + -ive", "破坏性的")
        ),
        collocations = listOf("under construction（建设中）", "follow instructions（按说明操作）"),
        mnemonicNote = "助记联想（非词源）：把 struct 想成搭积木——一起搭是 construct，拆掉是 destruct。"
    ),
    WordRootFamily(
        id = "root_dict",
        root = "dict",
        coreMeaning = "说，宣称",
        etymology = "源自拉丁语 dicere（说、讲），过去分词词干 dict-。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("predict", "v.", "pre-(提前) + dict(说)", "预测，预言"),
            RootDerivative("contradict", "v.", "contra-(相反) + dict(说)", "反驳，与…矛盾"),
            RootDerivative("indicate", "v.", "in-(向) + dic(说出) + -ate", "表明，指示"),
            RootDerivative("dictionary", "n.", "dict(词语/说) + -ion + -ary", "词典，字典")
        ),
        collocations = listOf("predict the future（预测未来）", "evidence indicates that（证据表明）"),
        mnemonicNote = "助记联想（非词源）：词典（dictionary）专门收录人们说的词，提前说就是 predict。"
    ),
    WordRootFamily(
        id = "root_scrib",
        root = "scrib / script",
        coreMeaning = "写，记录",
        etymology = "源自拉丁语 scribere（写），过去分词词干 script-。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("describe", "v.", "de-(向下/详尽) + scribe(写)", "描述，形容"),
            RootDerivative("subscribe", "v.", "sub-(在下方) + scribe(写名)", "订阅，赞同"),
            RootDerivative("prescribe", "v.", "pre-(提前) + scribe(写下)", "开处方，规定"),
            RootDerivative("transcript", "n.", "trans-(转抄) + script(文字)", "文字记录，成绩单")
        ),
        collocations = listOf("subscribe to（订阅；赞同）", "beyond description（难以形容）"),
        mnemonicNote = "助记联想（非词源）：在合同下方（sub-）签下名字就是 subscribe（订阅/同意）。"
    ),
    WordRootFamily(
        id = "root_vis",
        root = "vid / vis",
        coreMeaning = "看见，视野",
        etymology = "源自拉丁语 videre（看见），过去分词词干 vis-。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("provide", "v.", "pro-(提前) + vide(看见)", "提供，供应"),
            RootDerivative("revise", "v.", "re-(再次) + vise(查看)", "修订，复习"),
            RootDerivative("visible", "adj.", "vis(看见) + -ible(可…的)", "可见的，明显的"),
            RootDerivative("evidence", "n.", "e-(向外) + vid(看见) + -ence", "证据，迹象")
        ),
        collocations = listOf("provide A with B（向 A 提供 B）", "strong evidence（有力证据）"),
        mnemonicNote = "助记联想（非词源）：看视频（video）用眼睛，提前看见需求去准备就是 provide。"
    ),
    WordRootFamily(
        id = "root_tract",
        root = "tract",
        coreMeaning = "拉，牵引",
        etymology = "源自拉丁语 trahere（拉、拖），过去分词词干 tract-。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("attract", "v.", "at-(向) + tract(拉)", "吸引，引起"),
            RootDerivative("contract", "n./v.", "con-(共同) + tract(拉紧)", "合同；收缩"),
            RootDerivative("distract", "v.", "dis-(分开) + tract(拉)", "分散注意力"),
            RootDerivative("extract", "v./n.", "ex-(向外) + tract(拉出)", "提取，摘录")
        ),
        collocations = listOf("attract attention（吸引注意力）", "sign a contract（签合同）"),
        mnemonicNote = "助记联想（非词源）：拖拉机（tractor）用来拉东西，把注意力拉偏就是 distract。"
    ),
    WordRootFamily(
        id = "root_press",
        root = "press",
        coreMeaning = "压，按压",
        etymology = "源自拉丁语 premere（压、挤），过去分词词干 press-。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("express", "v.", "ex-(向外) + press(压出)", "表达；快递"),
            RootDerivative("impress", "v.", "im-(向内) + press(压印)", "使印象深刻"),
            RootDerivative("depress", "v.", "de-(向下) + press(压)", "使沮丧，使萧条"),
            RootDerivative("pressure", "n.", "press(压) + -ure", "压力，压迫")
        ),
        collocations = listOf("under pressure（承受压力）", "leave an impression（留下印象）"),
        mnemonicNote = "助记联想（非词源）：把心里话压出来是 express，压进别人心里是 impress。"
    ),
    WordRootFamily(
        id = "root_ject",
        root = "ject",
        coreMeaning = "投掷，抛出",
        etymology = "源自拉丁语 iacere（扔、投掷），复合词干 -ject-。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("reject", "v.", "re-(回) + ject(扔)", "拒绝，驳回"),
            RootDerivative("project", "n./v.", "pro-(向前) + ject(投射)", "项目；投射，预计"),
            RootDerivative("object", "n./v.", "ob-(对着) + ject(扔)", "物体，目标；反对"),
            RootDerivative("subject", "n./adj.", "sub-(在下方) + ject(放置)", "主题，学科；易受…的")
        ),
        collocations = listOf("object to doing（反对做某事）", "be subject to（受…支配/易遭）"),
        mnemonicNote = "助记联想（非词源）：扔回去不要就是 reject，向前投出计划蓝图就是 project。"
    ),
    WordRootFamily(
        id = "root_mit",
        root = "mit / miss",
        coreMeaning = "送，派遣",
        etymology = "源自拉丁语 mittere（发送、放出），过去分词词干 miss-。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("admit", "v.", "ad-(向内) + mit(放行)", "承认；准许进入"),
            RootDerivative("submit", "v.", "sub-(向下) + mit(送交)", "提交，呈递；屈服"),
            RootDerivative("permit", "v./n.", "per-(穿过) + mit(放行)", "允许；许可证"),
            RootDerivative("commission", "n.", "com-(共同) + miss(委派) + -ion", "委员会，佣金")
        ),
        collocations = listOf("submit an application（提交申请）", "admit doing（承认做了）"),
        mnemonicNote = "助记联想（非词源）：任务（mission）就是被派出去送达的事。"
    ),
    WordRootFamily(
        id = "root_fer",
        root = "fer",
        coreMeaning = "带来，承担",
        etymology = "源自拉丁语 ferre（携带、运载、承受）。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("prefer", "v.", "pre-(更前) + fer(带去)", "更喜欢，宁愿"),
            RootDerivative("refer", "v.", "re-(回) + fer(带到)", "提及，参考"),
            RootDerivative("transfer", "v./n.", "trans-(跨越) + fer(运送)", "转移，转学，换乘"),
            RootDerivative("suffer", "v.", "suf-(在下方) + fer(承受)", "遭受，忍受")
        ),
        collocations = listOf("refer to（参考；指的是）", "suffer from（遭受…之苦）"),
        mnemonicNote = "助记联想（非词源）：渡船（ferry）把人从这边带到那边，把偏好带到前面就是 prefer。"
    ),
    WordRootFamily(
        id = "root_pel",
        root = "pel / puls",
        coreMeaning = "推，驱动",
        etymology = "源自拉丁语 pellere（推动、驱赶），过去分词词干 puls-。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("compel", "v.", "com-(共同/强力) + pel(推)", "强迫，迫使"),
            RootDerivative("expel", "v.", "ex-(向外) + pel(驱赶)", "驱逐，开除"),
            RootDerivative("impulse", "n.", "im-(向内) + pulse(推动)", "冲动，脉冲"),
            RootDerivative("compulsory", "adj.", "com- + puls(推) + -ory", "强制的，必修的")
        ),
        collocations = listOf("on impulse（凭一时冲动）", "compulsory education（义务教育）"),
        mnemonicNote = "助记联想（非词源）：脉搏（pulse）是一下一下往前推的节奏。"
    ),
    WordRootFamily(
        id = "root_rupt",
        root = "rupt",
        coreMeaning = "破，断裂",
        etymology = "源自拉丁语 rumpere（打破、撕裂），过去分词词干 rupt-。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("interrupt", "v.", "inter-(在中间) + rupt(打断)", "打断，中断"),
            RootDerivative("disrupt", "v.", "dis-(分开) + rupt(撕裂)", "扰乱，使中断"),
            RootDerivative("corrupt", "adj./v.", "cor-(完全) + rupt(破败)", "腐败的；使堕落"),
            RootDerivative("bankrupt", "adj.", "bank(钱柜) + rupt(破)", "破产的")
        ),
        collocations = listOf("without interruption（不间断地）", "go bankrupt（破产）"),
        mnemonicNote = "助记联想（非词源）：在别人说话中间（inter-）掐断就是 interrupt。"
    ),
    WordRootFamily(
        id = "root_vert",
        root = "vers / vert",
        coreMeaning = "转，转向",
        etymology = "源自拉丁语 vertere（旋转、改变方向），过去分词词干 vers-。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("convert", "v.", "con-(完全) + vert(转变)", "转变，转换"),
            RootDerivative("reverse", "v./adj.", "re-(向后) + verse(转)", "逆转，颠倒；相反的"),
            RootDerivative("diverse", "adj.", "di-(分开) + verse(转向)", "多样的，不同的"),
            RootDerivative("version", "n.", "vers(转换) + -ion", "版本，说法")
        ),
        collocations = listOf("convert A into B（把 A 转为 B）", "a diverse range of（多种多样的）"),
        mnemonicNote = "助记联想（非词源）：转向各自不同的方向就是 diverse（多样）。"
    ),
    WordRootFamily(
        id = "root_cap",
        root = "cap / cept / ceiv",
        coreMeaning = "拿，抓取，容纳",
        etymology = "源自拉丁语 capere（抓住、容纳），经法语演变出 -ceive / -cept- 变体。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("accept", "v.", "ac-(向) + cept(接纳)", "接受，认可"),
            RootDerivative("concept", "n.", "con-(共同) + cept(抓住)", "概念，观念"),
            RootDerivative("perceive", "v.", "per-(彻底) + ceive(捕捉)", "察觉，理解"),
            RootDerivative("capacity", "n.", "cap(容纳) + -acity", "容量，能力")
        ),
        collocations = listOf("at full capacity（满负荷）", "perceive A as B（把 A 视作 B）"),
        mnemonicNote = "助记联想（非词源）：把散落的想法一起抓住（con + cept）就成了“概念”。"
    ),
    WordRootFamily(
        id = "root_pos",
        root = "pos / pon",
        coreMeaning = "放置，摆放",
        etymology = "源自拉丁语 ponere（放置、设定），过去分词词干 posit-。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("propose", "v.", "pro-(向前) + pose(摆出)", "提议，求婚"),
            RootDerivative("expose", "v.", "ex-(向外) + pose(放置)", "暴露，使接触"),
            RootDerivative("compose", "v.", "com-(一起) + pose(摆放)", "组成，创作"),
            RootDerivative("component", "n.", "com-(一起) + pon(放) + -ent", "组成部分，零件")
        ),
        collocations = listOf("be exposed to（接触到；暴露于）", "be composed of（由…组成）"),
        mnemonicNote = "助记联想（非词源）：摆姿势是 pose，把东西摆到外面给人看就是 expose。"
    ),
    WordRootFamily(
        id = "root_fact",
        root = "fac / fact / fect",
        coreMeaning = "做，制造",
        etymology = "源自拉丁语 facere（做、制造），复合词干 -fect- / fact-。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("affect", "v.", "af-(向) + fect(作用于)", "影响，感动"),
            RootDerivative("effect", "n.", "ef-(向外) + fect(做出的结果)", "效果，影响"),
            RootDerivative("efficient", "adj.", "ef-(出) + fic(做) + -ient", "高效率的"),
            RootDerivative("factor", "n.", "fact(做/促成) + -or", "因素，要素")
        ),
        collocations = listOf("take effect（生效）", "a key factor（关键因素）"),
        mnemonicNote = "助记联想（非词源）：工厂（factory）就是集中“制造（fact）”的地方。"
    ),
    WordRootFamily(
        id = "root_form",
        root = "form",
        coreMeaning = "形状，形成",
        etymology = "源自拉丁语 forma（形态、模型）。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("transform", "v.", "trans-(改变) + form(形态)", "彻底改变，转型"),
            RootDerivative("reform", "v./n.", "re-(重新) + form(塑造)", "改革，改良"),
            RootDerivative("perform", "v.", "per-(彻底) + form(完成)", "执行，表演，表现"),
            RootDerivative("inform", "v.", "in-(向内) + form(塑形)", "通知，告知")
        ),
        collocations = listOf("keep sb informed（随时通知某人）", "perform well（表现良好）"),
        mnemonicNote = "助记联想（非词源）：把消息塑造成形放进对方脑海就是 inform（通知）。"
    ),
    WordRootFamily(
        id = "root_graph",
        root = "graph / gram",
        coreMeaning = "写，画，记录",
        etymology = "源自希腊语 graphein（写、刻画）与 gramma（文字、记录）。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("paragraph", "n.", "para-(在旁) + graph(标记)", "段落"),
            RootDerivative("biography", "n.", "bio-(生命) + graph(写) + -y", "传记"),
            RootDerivative("program", "n./v.", "pro-(提前) + gram(写好)", "项目，节目，程序"),
            RootDerivative("diagram", "n.", "dia-(穿过/展开) + gram(画)", "图表，示意图")
        ),
        collocations = listOf("opening paragraph（开头段）", "training program（培训项目）"),
        mnemonicNote = "助记联想（非词源）：photo（光）+ graph（画）= photograph（照片）。"
    ),
    WordRootFamily(
        id = "root_log",
        root = "log / loqu",
        coreMeaning = "说，推理，学科",
        etymology = "源自希腊语 logos（言语、理性）及拉丁语 loqui（说话）。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("logic", "n.", "log(推理) + -ic", "逻辑，道理"),
            RootDerivative("dialogue", "n.", "dia-(相互) + logue(交谈)", "对话，会谈"),
            RootDerivative("apologize", "v.", "apo-(脱离) + log(辩解) + -ize", "道歉"),
            RootDerivative("technology", "n.", "techno-(技艺) + logy(学科)", "技术，科技")
        ),
        collocations = listOf("apologize for（为…道歉）", "make logical sense（合乎逻辑）"),
        mnemonicNote = "助记联想（非词源）：很多以 -logy 结尾的词都是“某某学”（biology、psychology）。"
    ),
    WordRootFamily(
        id = "root_sens",
        root = "sens / sent",
        coreMeaning = "感觉，意识",
        etymology = "源自拉丁语 sentire（感觉、察觉），过去分词词干 sens-。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("sensitive", "adj.", "sens(感觉) + -itive", "敏感的，灵敏的"),
            RootDerivative("sensible", "adj.", "sens(理智/判断) + -ible", "明智的，合理的"),
            RootDerivative("consent", "n./v.", "con-(共同) + sent(感受/同意)", "同意，准许"),
            RootDerivative("consensus", "n.", "con-(共同) + sens(意见) + -us", "共识，一致意见")
        ),
        collocations = listOf("reach a consensus（达成共识）", "be sensitive to（对…敏感）"),
        mnemonicNote = "助记联想（非词源）：注意区分 sensitive（敏感）和 sensible（明智），考场高频易混。"
    ),
    WordRootFamily(
        id = "root_cred",
        root = "cred",
        coreMeaning = "相信，信任",
        etymology = "源自拉丁语 credere（信任、委托）。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("credit", "n./v.", "cred(信任) + -it", "信用，学分；归功于"),
            RootDerivative("credible", "adj.", "cred(信任) + -ible", "可信的，可靠的"),
            RootDerivative("incredible", "adj.", "in-(不) + credible(可信)", "难以置信的，极好的"),
            RootDerivative("credential", "n.", "cred(信任) + -ential", "资质，证书")
        ),
        collocations = listOf("give credit to（赞扬；归功于）", "credible source（可靠来源）"),
        mnemonicNote = "助记联想（非词源）：信用卡（credit card）靠的就是个人信用。"
    ),
    WordRootFamily(
        id = "root_cur",
        root = "cur / curs",
        coreMeaning = "跑，流动，发生",
        etymology = "源自拉丁语 currere（奔跑、流动），过去分词词干 curs-。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("current", "adj./n.", "curr(流动) + -ent", "当前的；水流，趋势"),
            RootDerivative("occur", "v.", "oc-(迎面) + cur(跑来)", "发生，出现；想到"),
            RootDerivative("curriculum", "n.", "curr(跑道) + -iculum", "全部课程"),
            RootDerivative("currency", "n.", "curr(流通) + -ency", "货币，通用")
        ),
        collocations = listOf("occur to sb（某人突然想到）", "current situation（当前形势）"),
        mnemonicNote = "助记联想（非词源）：正在流动的水流就是 current（当前的/水流），流通的钱是 currency。"
    ),
    WordRootFamily(
        id = "root_fin",
        root = "fin",
        coreMeaning = "界限，结束",
        etymology = "源自拉丁语 finis（边界、终点）。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("define", "v.", "de-(划定) + fine(界限)", "下定义，界定"),
            RootDerivative("confine", "v.", "con-(共同/围住) + fine(边界)", "限制，局限于"),
            RootDerivative("infinite", "adj.", "in-(无) + fin(界限) + -ite", "无限的，无穷的"),
            RootDerivative("finance", "n./v.", "fin(结清债务) + -ance", "金融，财政；资助")
        ),
        collocations = listOf("be confined to（局限于）", "define A as B（把 A 定义为 B）"),
        mnemonicNote = "助记联想（非词源）：把概念的边界画清楚就是 define（下定义）。"
    ),
    WordRootFamily(
        id = "root_gen",
        root = "gen",
        coreMeaning = "出生，产生，种类",
        etymology = "源自拉丁语 genus（种类、出身）与希腊语 genesis（起源）。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("generate", "v.", "gen(产生) + -er + -ate", "产生，发电，引发"),
            RootDerivative("generation", "n.", "gen(出生) + -eration", "一代人，产生"),
            RootDerivative("general", "adj.", "gen(种类) + -eral", "普遍的，总体的"),
            RootDerivative("genuine", "adj.", "gen(原生) + -uine", "真正的，真诚的")
        ),
        collocations = listOf("generate income（创收）", "in general（总的来说）"),
        mnemonicNote = "助记联想（非词源）：基因（gene）决定了生命的起源和特征。"
    ),
    WordRootFamily(
        id = "root_grad",
        root = "grad / gress",
        coreMeaning = "走，迈步，等级",
        etymology = "源自拉丁语 gradi（行走、迈步），过去分词词干 gress-，名词 gradus（台阶）。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("progress", "n./v.", "pro-(向前) + gress(迈步)", "进步，进展"),
            RootDerivative("gradual", "adj.", "grad(台阶/步) + -ual", "逐渐的，逐步的"),
            RootDerivative("graduate", "v./n.", "grad(等级/台阶) + -uate", "毕业；毕业生"),
            RootDerivative("aggressive", "adj.", "ag-(朝向) + gress(逼近) + -ive", "有进取心的；好斗的")
        ),
        collocations = listOf("make progress（取得进步）", "a gradual change（渐进变化）"),
        mnemonicNote = "助记联想（非词源）：一步一步上台阶（grade）就是 gradual（逐渐的）。"
    ),
    WordRootFamily(
        id = "root_mov",
        root = "mov / mot / mob",
        coreMeaning = "移动，驱动",
        etymology = "源自拉丁语 movere（移动、触动），过去分词词干 mot-。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("promote", "v.", "pro-(向前) + mote(推动)", "促进，推广，晋升"),
            RootDerivative("motivate", "v.", "mot(驱动) + -iv + -ate", "激励，激发"),
            RootDerivative("remote", "adj.", "re-(向后/远) + mote(移开)", "遥远的，远程的"),
            RootDerivative("emotion", "n.", "e-(向外) + mot(触动) + -ion", "情绪，情感")
        ),
        collocations = listOf("promote growth（促进增长）", "remote work（远程办公）"),
        mnemonicNote = "助记联想（非词源）：电影（movie）就是会动的画面，内心被动摇就是 emotion。"
    ),
    WordRootFamily(
        id = "root_pend",
        root = "pend / pens",
        coreMeaning = "悬挂，称量，支付",
        etymology = "源自拉丁语 pendere（悬挂）与 pendere（称重、付款），分词词干 pens-。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("depend", "v.", "de-(向下) + pend(挂着)", "依靠，取决于"),
            RootDerivative("independent", "adj.", "in-(不) + depend + -ent", "独立的，自主的"),
            RootDerivative("suspend", "v.", "sus-(在下方) + pend(吊起)", "暂停，悬挂"),
            RootDerivative("compensate", "v.", "com-(共同) + pens(称平) + -ate", "补偿，弥补")
        ),
        collocations = listOf("depend on（取决于；依赖）", "compensate for（弥补，赔偿）"),
        mnemonicNote = "助记联想（非词源）：古时交易靠挂在秤上称重付钱，所以 pend/pens 既表悬挂又表支付。"
    ),
    WordRootFamily(
        id = "root_tain",
        root = "tain / ten / tin",
        coreMeaning = "握住，保持，容纳",
        etymology = "源自拉丁语 tenere（握持、保持），经法语演变为 -tain。",
        source = ETYM_SOURCE,
        derivatives = listOf(
            RootDerivative("maintain", "v.", "main-(手) + tain(握住)", "维持，保养，主张"),
            RootDerivative("contain", "v.", "con-(一起) + tain(容纳)", "包含，控制"),
            RootDerivative("obtain", "v.", "ob-(迎向) + tain(抓到)", "获得，取得"),
            RootDerivative("sustain", "v.", "sus-(从下) + tain(托住)", "维持，承受，可持续")
        ),
        collocations = listOf("maintain balance（保持平衡）", "sustainable development（可持续发展）"),
        mnemonicNote = "助记联想（非词源）：把东西装进容器（container）里握住不撒就是 contain。"
    )
)
