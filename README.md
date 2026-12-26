# Anon English

Anon English 是一款本地优先的大学英语四六级 Android 备考应用，基于 Kotlin、Jetpack Compose 和 Room 构建。应用无需注册账号，背词进度、错题记录、模考成绩与生词本全部保存在手机本地，离线也能完成绝大部分日常学习。

- **适用系统**：Android 8.0 及以上（API 26–35）
- 当前版本为 [**v1.4.0**](https://github.com/doralt233/Anon-English/releases/tag/v1.4.0)。
- **安装包下载**：[前往 GitHub Releases 获取最新 APK](https://github.com/doralt233/Anon-English/releases/latest)

## 页面概览

| 标签页 | 主要用途 |
| --- | --- |
| 今日学习 | 切换四级 / 六级、设置备考倒计时目标日、查看今日背词进度与连续打卡、每日一句及今日推荐真题阅读与听力 |
| 背单词 | 刷词卡自评、查看释义与例句、进入选词默写与完整词库，以及词根词缀、单词地图、随身听、摸底自测、跟读自评等扩展工具 |
| 听说读写 | 四六级真题精读（点词查义 + 5 题作答解析）与真题听力（Media3 降噪 + 25 题 + 双语原文），附带入门双语示例与写作翻译练手 |
| 我的 | 进入分块式设置中心（外观与暗色、自定义发音源、真题听力离线缓存、备份与更新）、管理分组生词本（批量导入与导出默写纸 PDF）、查看错题本、学习日历、备考计划、摸底自测与选图取词 |

## 功能介绍

### 背单词与完整词库

- **四六级离线词库**：内置四级 4,547 词、六级 3,992 词（合并去重 6,666 词），每条均配有英美音标、词性、中文释义、双语例句和记忆提示，支持全词库检索、单词地图和 30 组高频词根词缀。
- **间隔复习与熟词跳过**：每日目标可在 5 到 100 词之间自由调整（默认 10 词）。卡片按「不认识」「模糊」「认识」三档自评，「认识」依次在 1、3、7、15 天后复习，「模糊」次日优先复习，「不认识」加入生词本并排到本组末尾重练。已掌握的词可设为「已熟悉，暂停复习」，不删除历史记录且随时可恢复。
- **每日固定随机抽取与实际完成检测**：新词、每日一句（30 句）、真题阅读、真题听力、入门示例与跟读句子默认按天随机抽取并在当天固定。系统只把实际背过或提交作答的内容计入「已完成」，当天未学习、未作答或交白卷预览解析都不会算作完成；整轮真实学完后自动进入新一轮，也可在设置里分项或全部重开，或切回固定顺序。
- 选词默写支持双向选择。中译英优先搭配拼写相近的词，英译中尽量匹配词性、释义长度和表达形式。答错后可以对照拼写、听发音并记录错因。另有手输默写、听写、阶梯训练和随身听。

### 真题模考、听力降噪与错题本

- **20 套近年真题**：收录 2023 年 12 月至 2025 年 12 月四六级公开整理卷（四级、六级各 10 套），出处与核对记录见 [SOURCES.md](SOURCES.md)。支持 125 分钟全真模考、70 分钟纯离线阅读笔试，以及听力、选词填空、长篇匹配（支持同屏对照）、仔细阅读、写作与翻译六大专项。
- **自动暂存与参考估分**：作答进度和用时自动暂存，中途退出后可从上次位置续答。交卷后自动批改客观题并按官方题型权重换算 710 分制参考估分，全部 1,100 道客观题附带离线中文解析。
- **听力播放与离线按套缓存**：真题听力采用 Media3 ExoPlayer 播放原声 MP3，支持 0.75× / 1.0× / 1.25× 倍速与题组跳转，并提供「原声 / 轻降噪 / 强降噪」三档本机实时降噪（默认轻降噪），不改变音频时间轴，辨认轻音或连读时可随时切回原声。可在「设置 → 真题听力离线缓存」中按四级 / 六级手动逐套或批量下载全部 14 套去重原声（共用音频的套卷只存一份），已下载的套次自动离线秒播；交卷后也可展开原声逐句精听与双语原文。
- **错题本与针对性复习**：在真题模考、六大专项以及「听说读写」页提交的阅读与听力客观题中，主动答错的题目都会自动汇总到全局错题本并按题号去重，重做答对后自动移出。词汇与真题答错后可随手标记 7 类错因，汇总近 7 天最集中的两类薄弱点，生成每组最多 5 题的离线针对练习。

- 听力支持 A–B 复读、快退与倍速。批量缓存可选仅用 Wi-Fi，开始前显示预计下载量和可用空间。每次新下载的 MP3 都会在后台尝试解码，成功后再保存为离线录音。
- 在「设置 → 语音与发音源」中可按口音准备今日词单或生词本的离线发音。

### 听说读写与实用备考工具

- 阅读精读和听力精听按四级、六级分别自动保存未提交的答案。首页可以继续上次练习。单篇阅读、单套听力与限时模考的进度分开保存。选篇或选套时可查看「待续」，提交后可点击每题下方的「AI 一键解析」。
- **真题精读、真题听力与入门示例**：「听说读写」页默认展示当前备考级别的四六级真题仔细阅读（每级 20 篇，支持切篇、点词查义/真人发音、收藏生词与 5 题本地核对和离线解析）以及真题听力（每级 7 套独立原声 25 题，支持三档降噪、题组跳听与可折叠双语原文精听）；原有两篇带长难句拆解和纯离线逐句精听的四级原创双语材料保留在「入门示例」页签中。
- **写作与翻译练手**：提供作文与翻译独立起草页，自带万能句型提示与离线规则模拟批改，结果页推荐词组可一键收藏至生词本。
- **摸底自测与自适应备考计划**：阅读与听力分开测验（各 8 题，带「不确定」选项和无声环境跳过听力），仅汇报样本正确率与练习建议，不冒充官方词汇量或考试预测分。自适应备考计划会结合目标考期、每日可用时长、剩余词量与近期表现推荐每日新词数，先预览再由用户确认应用。
- **分组生词本与默写纸导出**：支持自定义标签分组、粘贴文本批量导入（自动去重并预览未收录词），以及通过系统文件选择器导出带中文字体和音标的 A4 遮挡默写纸 PDF。
- **选图取词与跟读自评**：选图取词通过系统相册选图，支持离线粘贴文本或勾选同意后调用自配多模态 AI 识别英文词，手动确认后再入库；跟读自评支持原声对照、本地录音回放、自评以及单条或全部清空。

### 可选在线 AI 批改与学习助手

应用默认离线运行，不内置任何 API Key。需要在线 AI 时，可在「我的 → 设置 → AI 服务与学习助手」中自行开启并配置。

- **双协议与主流服务商预设**：兼容 OpenAI Chat Completions 协议（含第三方兼容中转）和 Anthropic 原生 Messages 协议。内置 OpenAI、Google Gemini、Anthropic Claude、DeepSeek、通义千问 Qwen、智谱 GLM、月之暗面 Kimi、硅基流动、OpenRouter 9 家服务商预设，也支持自由增删自定义 HTTPS 接口和自定义模型。
- 模型列表支持联网拉取、增删和修改免费标签。恢复默认会重置当前服务商的列表和备注，保留密钥及模型参数。点击「保存配置」应用修改。
- 支持全局偏好和单模型设置。应用按接口和模型自动调整温度、Top P、思考模式和输出上限，设置页同时展示实际参数。详见 [AI 参数与兼容说明](AI_PARAMETERS.md)。
- **本地分存与同源隔离**：支持按服务商本地分别保存配置，切换时自动回填；更换域名或端口时清空旧密钥，不会跨来源发送，也不会写入学习数据备份。
- **辅助范围**：覆盖作文与翻译逐句批改（默认附带四六级五档 15 分制评分标准和参考范文，可分别关闭）、真题客观题 AI 精讲、错题举一反三，以及单词助记、精读拆句、精听跟读、词义搭配辨析、真题语境讲解、错题思路分析 6 类按需助手。

### 界面交互、分块设置中心与数据备份

- **统一视觉与流畅动效**：全应用采用统一的 4dp 间距刻度、卡片圆角与细描边层次，配齐统一顶栏、触控按压弹性反馈、底部导航微缩放与二级页面平滑转场；提供「爱音粉」与「薄荷青」双主题以及「跟随系统 / 浅色 / 暗色」三种显示模式（同步适配底部导航、弹窗、状态栏图标与暗色字色预览），首次启动提供 5 步新版功能引导，随时可在设置中重看。
- **分块式设置与逐级返回**：设置页按「个性与体验」「学习与 AI」「数据与系统」拆分为外观与显示、语音与发音源、真题听力离线缓存、学习计划与提醒、AI 服务与学习助手、数据备份与恢复、更新与使用帮助 7 个子页，进入任一子页后按返回键均逐级退回上一级，不再一次退出整个设置。
- **系统语音优先、自定义发音源与静默预加载**：英语朗读优先调用系统 TTS 精确匹配的 `en-GB` / `en-US` 音色；系统缺少目标口音或引擎不可用时，按选定发音源联网获取并缓存到本机，背词页同时在后台静默预缓存下一张词卡读音。内置有道词典、百度翻译、Google 语音三套发音源，支持增删改自定义 HTTPS URL 模板、首选源异常自动切备选源兜底，以及长例句按意群自动切分连播。
- **字体与字号**：默认跟随系统字体，也可切换内置 Noto 黑体 / 宋体、六种正文字色（浅暗双态实色预览）及 85%–130% 缩放，附带首页倒计时插画、可关闭的爱音每日陪学总结卡、学习日历与定时学习提醒。
- **扩展本地备份与恢复**：学习记录可导出为本地 JSON 文件或从中恢复（上限 24 MiB）。除核心背词进度、生词、跳过、错因、打卡与答卷外，还可按需勾选附带「听说读写答题草稿」「界面与发音偏好（含自定义发音源）」以及「AI 自定义模型备注与参数」。程序严格过滤所有 API 密钥，恢复时也会完整保留本机已填写的密钥。
- **应用内检查更新**：支持冷启动静默检查（每 6 小时最多一次，可在设置中关闭）与手动检查更新。采用多镜像低缓存源并发竞速获取仓库根目录 `version.json`，下载时边下边校验 `PK` 魔数与 SHA-256，校验失败自动切换下一线路，授权未知来源后无需重新下载即可调起安装。

## 下载与安装

> **v1.1.0 用户请先导出并核对学习备份。** 该版签名与 v1.0.0、v1.2.0 和 v1.3.x 所用的标准签名不同，不能直接覆盖安装。私有录音、已下载的听力音频与 API Key 不在学习备份内。

1. 前往 [Releases 页面](https://github.com/doralt233/Anon-English/releases/latest) 下载最新的 `APK` 安装包，在 Android 8.0 及以上设备直接安装即可。
2. 如果手机上已经安装过旧版，请确认使用同一签名的安装包直接覆盖安装，**不要先卸载**，否则会清除本地学习进度。升级前建议在「我的 → 设置 → 数据备份与恢复」中导出一份 JSON 备份。
3. 安装后无需登录，背词、词库检索、阅读笔试与错题复习均可直接离线使用；真题听力可在设置中按套离线下载，系统缺失的英语口音与在线 AI 功能按需联网使用。

## 隐私与权限说明

- **数据本地存储**：学习进度、生词本、错题与模考记录仅存放在手机本地，不上传任何服务器。
- **网络权限（`INTERNET` / `ACCESS_NETWORK_STATE`）**：仅用于联网获取单词真人发音、加载真题在线原声与双语字幕、检查 GitHub 应用更新，以及用户手动开启后的在线 AI 请求。
- **应用内安装权限（`REQUEST_INSTALL_PACKAGES`）**：仅在用户主动触发应用内更新并下载校验通过后，用于调起系统安装器完成覆盖安装。
- **录音权限（`RECORD_AUDIO`）**：仅在「跟读自评」点击录音时按需申请，拒绝不影响其他模块。录音保存在应用私有目录，可随时单条删除或全部清空，不会上传。
- **不申请存储与相机权限**：选图取词使用系统相册选择器，导出 PDF 与备份使用系统文件选择器。图片发往在线 AI 识别前每次都需要手动勾选同意。

## 从源码构建

### 环境要求

- JDK 17
- Android SDK Platform 35、Build Tools 34.0.0

### 克隆与编译

```sh
git clone https://github.com/doralt233/Anon-English.git
cd Anon-English
./gradlew :app:assembleDebug
```

Windows PowerShell 下将 `./gradlew` 替换为 `.\gradlew.bat`。

常用构建与测试命令：

```sh
./gradlew :app:assembleDebug       # 输出到 app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assembleDevice      # 输出到 app/build/outputs/apk/device/app-device.apk
./gradlew :app:testDebugUnitTest   # 运行单元测试与 Compose UI 测试（基于 Robolectric）
```

> 详见 [三种构建模式与签名](BUILDING.md)。无 v1.0.0 原始签名的开发者请使用 assembleDebug。device 仅用于持有项目标准签名的构建环境。

### 可选：构建期预置 AI 配置

如需在本地编译时写入默认 AI 接口，可将根目录的 `writing.properties.example` 复制为 `writing.properties` 并填写：

```properties
MOCK=false
BASE_URL=https://api.openai.com/v1/
MODEL=gpt-6.3-astra
API_KEY=your-local-test-token
```

未填写或 `MOCK=true` 时保持离线模拟。`writing.properties` 已在 `.gitignore` 中忽略，正式发布的安装包不包含任何密钥。

## 技术栈与项目结构

项目采用 Gradle Wrapper 8.9、AGP 8.7.3、Kotlin / Compose 编译插件 2.0.21 与 KSP 2.0.21-1.0.28。本地数据通过 Room 数据库持久化（schema 文件存放在 `app/schemas/`），支持旧版本平滑升级。

| 依赖 | 版本 | 用途 |
| --- | --- | --- |
| Jetpack Compose BOM / Material 3 | 2024.12.01 | 声明式界面、触感反馈、弹窗与导航栏 |
| Activity Compose / Navigation Compose | 1.10.0 / 2.8.5 | Edge-to-Edge 单 Activity 与路由状态恢复 |
| Lifecycle / ViewModel / Coroutines | 2.8.7 / 1.9.0 | MVVM 状态流与异步协程 |
| Room Runtime / KTX / KSP Compiler | 2.6.1 | 本地 SQLite 持久化与增量查询 |
| Media3 ExoPlayer | 1.5.1 | 真题听力在线播放、倍速与本机降噪管线 |
| OkHttp / kotlinx.serialization JSON | 4.12.0 / 1.6.3 | AI 接口通信与结构化 JSON 解析 |
| JUnit / Robolectric / Compose UI Test | 4.13.2 / 4.14.1 | 数据库迁移、算法、音频与界面自动化测试 |

```text
app/src/main/java/com/anonenglish/app/
├── AnonApplication.kt              初始化 Room 数据库与数据仓库
├── MainActivity.kt                 单 Activity 入口、安全区与语音生命周期
├── model/
│   ├── AiConfig.kt                 9 家预设、自定义接口/模型与每模型参数覆写
│   ├── DailyRandomPool.kt          单词/句子/阅读/跟读每日锁定不重复随机池
│   ├── Memory.kt                   间隔复习算法、队列与自评轮次
│   ├── StudyPlan.kt                四六级目标日、连续打卡与 30 句每日一句
│   ├── Exam.kt / Drill.kt / Writing.kt / Lesson.kt / VoiceSourceConfig.kt
│   └── AdaptivePlan.kt / Placement.kt / MistakeAnalysis.kt / VocabImport.kt
├── data/
│   ├── StudyRepository.kt / ListeningAudioCache.kt / SkillDrafts.kt
│   ├── VocabCatalog.kt / ExamCatalog.kt / RootCatalog.kt / Lessons.kt / Confusables.kt
│   ├── Transcripts.kt              真题双语原文解析与时间戳对齐
│   ├── WritingPrompts.kt / MockWriting.kt / WritingRepository.kt
│   ├── local/                      Room 实体、StudyDao、LibraryDao、数据库迁移与核心词表
│   └── remote/                     OpenAI/Anthropic 双协议客户端与多模态识词接口
├── viewmodel/                      Study / Library / Exam / Drill / Writing ViewModel
├── updater/                        GitHub 多镜像并发更新检查、流式 SHA-256 校验下载器与偏好管理
└── ui/
    ├── StudyApp.kt                 导航框架与底部四标签页
    ├── UpdateDialog.kt             应用内更新弹窗（线路进度、未知来源授权免重下与浏览器兜底）
    ├── TodayScreen.kt / AnonCompanionCard.kt
    ├── WordScreen.kt / VocabBrowserScreen.kt / DrillScreen.kt / RootsScreen.kt
    ├── ExtraPractice.kt / Ladder.kt / PracticeTools.kt / VocabRadio.kt
    ├── ExamHubScreen.kt / ExamSessionScreen.kt / ExamAudioPlayer.kt / SpeechFilter.kt / TranscriptPanel.kt
    ├── SkillsScreen.kt / Listening.kt / WritingScreen.kt / ShadowingScreen.kt
    ├── ReviewScreen.kt / PlacementScreen.kt / AdaptivePlanScreen.kt / PhotoLookupScreen.kt
    ├── PracticeScreens.kt / SettingsScreens.kt / Library.kt / DictationPdfExporter.kt / VocabImportAndPdfDialogs.kt
    ├── AiSettings.kt / Coach.kt / AiPromptEditorOverlay.kt / OnboardingGuide.kt
    ├── EnglishSpeech.kt / Reminder.kt / MistakeReasonUi.kt
    ├── components/                 通用控件、AI 富文本分节卡片、自定义图标与首页读书场景
    └── theme/                      爱音粉 / 薄荷青配色与字体配置
```

## 资料出处与免责声明

- 词库、真题套卷、勘误校对、离线语音与开源字体许可详见 [SOURCES.md](SOURCES.md)。
- 应用收录的 20 套真题均整理自公开学习网站，710 分制估分、摸底正确率与 AI 批改结果仅供个人练习参考，不代表官方考试赋分。
- 内置模型列表仅作快捷配置示例，实际模型可用性与计费标准以各服务商账户为准。
