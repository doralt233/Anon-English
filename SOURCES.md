# 素材、题库与开源许可说明

本文件记录 Anon English 中词库、真题、音频、字体及自编练习的出处和校对情况。应用内所有估分、解析和 AI 生成内容仅供个人备考参考，不代表官方考试机构结论。

## 四六级完整词库

离线词库位于 `app/src/main/assets/vocab_cet4.tsv` 和 `vocab_cet6.tsv`，在 50 个核心示例词（四级 ID `401–443`，六级 ID `601–620`）基础上扩展收录：

- **四级词库**：4,547 词（30 个核心词 + 4,517 个扩展词，ID `10001–14517`）
- **六级词库**：3,992 词（20 个核心词 + 3,972 个扩展词，ID `20001–23972`）
- **合并去重**：6,666 个独立英文词条，全部补齐美音/英音音标、词性、中文释义、双语例句与译文，并结合近年真题出现卷数将高频实词排在前面。

词库底本整理自开源项目 [`kajweb/dict`](https://github.com/kajweb/dict)（`CET4luan_2`、`CET4_2`、`CET4_3`、`CET4luan_1`、`CET4_1`、`CET6_3`、`CET6_2`、`CET6_1`、`CET6luan_1`）。整理过程中剔除了源数据中的明显拼写重复项（如 `reservior`），手工补全 26 条缺失音标与 52 条缺失双语例句，重写了 14 处译文占位以及 `honourable`、`fourth` 两条示例（来源列标为「自编例句」），并清理了例句字段中误混的标签。

## 四级核心词例句逐条出处

以下 30 个四级高频示例词的英文原句取自[南京大学网站收录的 18 套四级真题](https://eol.nju.edu.cn/cet4/)，按整句节选并合并换行和多余空格，中文为本应用译文。选项句子仅用于展示词义和用法，不代表原题正确答案。

统计范围包括阅读正文、段落匹配、客观题题干和选项中的独立英文词（忽略大小写，同卷重复只计一次，`skill` 合并 `skills`），反映的是这 18 套样本中的覆盖率，并非官方词频排名。六级 20 个初始核心词的例句为教学示例。

| 词条 | 出现卷数 | 来源 |
| --- | ---: | --- |
| improve | 11 / 18 | [2024.06 · 第1套 · 选项](https://eol.nju.edu.cn/cet4/papers/202406-1.html) |
| choice | 12 / 18 | [2024.12 · 第1套 · 选项](https://eol.nju.edu.cn/cet4/papers/202412-1.html) |
| support | 12 / 18 | [2024.12 · 第1套 · 段落匹配](https://eol.nju.edu.cn/cet4/papers/202412-1.html) |
| local | 13 / 18 | [2025.12 · 第1套 · 段落匹配](https://eol.nju.edu.cn/cet4/papers/202512-1.html) |
| suggest | 10 / 18 | [2025.06 · 第2套 · 题干](https://eol.nju.edu.cn/cet4/papers/202506-2.html) |
| avoid | 13 / 18 | [2023.12 · 第2套 · 阅读](https://eol.nju.edu.cn/cet4/papers/202312-2.html) |
| provide | 11 / 18 | [2024.06 · 第2套 · 阅读](https://eol.nju.edu.cn/cet4/papers/202406-2.html) |
| attention | 17 / 18 | [2023.12 · 第2套 · 阅读](https://eol.nju.edu.cn/cet4/papers/202312-2.html) |
| ability | 12 / 18 | [2024.06 · 第2套 · 阅读](https://eol.nju.edu.cn/cet4/papers/202406-2.html) |
| reduce | 14 / 18 | [2023.12 · 第3套 · 阅读](https://eol.nju.edu.cn/cet4/papers/202312-3.html) |
| recent | 13 / 18 | [2026.06 · 第3套 · 题干](https://eol.nju.edu.cn/cet4/papers/202606-3.html) |
| business | 15 / 18 | [2023.12 · 第1套 · 阅读](https://eol.nju.edu.cn/cet4/papers/202312-1.html) |
| social | 15 / 18 | [2023.12 · 第3套 · 段落匹配](https://eol.nju.edu.cn/cet4/papers/202312-3.html) |
| consider | 11 / 18 | [2024.06 · 第1套 · 段落匹配](https://eol.nju.edu.cn/cet4/papers/202406-1.html) |
| impact | 11 / 18 | [2024.06 · 第3套 · 段落匹配](https://eol.nju.edu.cn/cet4/papers/202406-3.html) |
| likely | 15 / 18 | [2024.06 · 第3套 · 阅读](https://eol.nju.edu.cn/cet4/papers/202406-3.html) |
| similar | 14 / 18 | [2024.12 · 第2套 · 段落匹配](https://eol.nju.edu.cn/cet4/papers/202412-2.html) |
| health | 16 / 18 | [2024.12 · 第2套 · 段落匹配](https://eol.nju.edu.cn/cet4/papers/202412-2.html) |
| result | 12 / 18 | [2024.12 · 第3套 · 段落匹配](https://eol.nju.edu.cn/cet4/papers/202412-3.html) |
| learn | 18 / 18 | [2024.12 · 第3套 · 段落匹配](https://eol.nju.edu.cn/cet4/papers/202412-3.html) |
| success | 12 / 18 | [2025.06 · 第1套 · 阅读](https://eol.nju.edu.cn/cet4/papers/202506-1.html) |
| different | 16 / 18 | [2025.06 · 第1套 · 阅读](https://eol.nju.edu.cn/cet4/papers/202506-1.html) |
| environment | 12 / 18 | [2025.06 · 第2套 · 选项](https://eol.nju.edu.cn/cet4/papers/202506-2.html) |
| change | 16 / 18 | [2025.06 · 第3套 · 阅读](https://eol.nju.edu.cn/cet4/papers/202506-3.html) |
| problem | 12 / 18 | [2025.12 · 第1套 · 阅读](https://eol.nju.edu.cn/cet4/papers/202512-1.html) |
| research | 17 / 18 | [2025.12 · 第2套 · 题干](https://eol.nju.edu.cn/cet4/papers/202512-2.html) |
| skill | 14 / 18 | [2025.12 · 第2套 · 段落匹配](https://eol.nju.edu.cn/cet4/papers/202512-2.html) |
| experience | 13 / 18 | [2025.12 · 第3套 · 段落匹配](https://eol.nju.edu.cn/cet4/papers/202512-3.html) |
| public | 15 / 18 | [2026.06 · 第1套 · 匹配题干](https://eol.nju.edu.cn/cet4/papers/202606-1.html) |
| create | 14 / 18 | [2026.06 · 第2套 · 阅读](https://eol.nju.edu.cn/cet4/papers/202606-2.html) |

## 20 套四六级真题与校对记录

真题数据位于 `app/src/main/assets/exams_cet4.json` 和 `exams_cet6.json`，底本整理自[南京大学四级真题自测](https://eol.nju.edu.cn/cet4/)与[南京大学六级真题自测](https://eol.nju.edu.cn/cet6/)，每套包含写作、听力 25 题、选词填空 15 选 10、长篇匹配 10 题、仔细阅读 2 篇 10 题和翻译：

- **四级 10 套（2023.12–2025.06）**：`2025.06` 第 1/2/3 套、`2024.12` 第 1/2/3 套、`2024.06` 第 1/2/3 套、`2023.12` 第 1 套
- **六级 10 套（2024.06–2025.12）**：`2025.12` 第 2 套、`2025.06` 第 1/2/3 套、`2024.12` 第 1/2/3 套、`2024.06` 第 1/2/3 套

### 解析、勘误与重复套次说明

- **客观题解析**：1,100 道客观题全部配有离线中文解析。其中 17 套（935 题）整理自原站附带的答案解析 PDF，另 3 套纯净卷（165 题）结合大纲词库与原文定位句生成结构化解析。2025 年 6 月四级第 1/2 套及六级第 1/2/3 套原站未提供参考范文或译文，由本应用补充教学参考版本。
- **交叉校对修订**：结合底本网页、试题 PDF、答案 PDF 及[懒笔记](https://english-exam.lazynote.cn/)按题面交叉核对，共修订 187 处客观题参考答案（听力 144 处、阅读 43 处；共用听力只计一次时为 141 处），清理了 40 个误粘下一节标题的选项。其中[六级 2024 年 6 月第 2 套](https://eol.nju.edu.cn/cet6/papers/202406-2.html)听力第 6 题原 B、C 选项重复，已对照[同卷听力题录与解析](https://english-exam.lazynote.cn/cet6/sections/listening/2024-06-2/)修正 B、D 并重写解析（答案保留 C）；同卷选词第 32 空补正了漏掉的主语和标点。
- **共用听力与重复材料**：20 套卷中有 6 套与同月其他套卷共用听力，实际对应 14 份不同听力题组和音频地址。[六级 2025 年 6 月第 2 套](https://eol.nju.edu.cn/cet6/papers/202506-2.html)与[第 3 套](https://eol.nju.edu.cn/cet6/papers/202506-3.html)底本中的阅读与翻译材料重复，第 2 套的 25 处阅读错配已对照[另一来源的同文阅读](https://english-exam.lazynote.cn/cet6/sections/2025-06-2/part3-section-a/)校正，两套的原始卷号归属仍待核实，应用内已保留提示和错题去重逻辑。
- **写作与翻译独立练手题**：「写作/翻译练手」页面的两道四级练习分别改写自 [2024 年 6 月第 1 套 Part I](https://eol.nju.edu.cn/cet4/papers/202406-1.html#writing)（大学图书馆向公众开放，30 分钟 / 120–180 词）和 [2024 年 6 月第 2 套 Part IV](https://eol.nju.edu.cn/cet4/papers/202406-2.html#translation)（农历起源、农业应用、传统节日与文化意义）。句型提示、离线纠错规则和示范答案均为自编教学材料。

## 听力音频、字幕对齐与离线语音

- **真题原声音频**：来自底本提供的 14 条 HTTPS MP3 地址，播放时按需流式加载，未打入安装包。降噪功能通过 Media3 在本机解码后实时处理 16 位 PCM，不修改原音频时间轴。
- **双语精听字幕定位**：应用内 `app/src/main/assets/cues/` 仅保存使用 Wav2Vec2 英文转写与文本匹配自动估算的时间点和分句边界，未逐句人工校听，跳转位置可能存在少量偏移。用户主动点击「加载双语原文」时才从参考页（如[四级 2025.06 第 1 套双语精听页](https://english-exam.lazynote.cn/cet4/sections/listening/2025-06-1/)）读取文本并在当前进程缓存。
- **联网真人单词发音**：开启「联网真人发音」后，单个英文词与短词组按所选英音或美音按需请求有道词典语音接口（`dict.youdao.com/dictvoice`）并缓存在应用缓存目录，未打入安装包；长句、离线状态或关闭开关时自动回退系统 TTS 或内置离线美音。
- **内置离线美音**：`app/src/main/assets/voice.pack` 与索引 `voice.tsv` 使用 [CMU Flite](https://github.com/festvox/flite) 的 `cmu_us_slt` 英语音色本地合成，经 libsndfile 编码为独立 Ogg Opus 片段，仅用于无系统英语 TTS 时的朗读辅助，不是考试原声录音。

## 原创与自编练习

以下内容均为应用内自编教学练习，不属于官方真题。

- 2 篇四级原创双语精读/精听文章（《校园维修站》《街角的树荫》）及 203 个词形释义
- 30 组四六级高频词根词缀词族（每组均区分词源依据与非词源助记联想）
- 30 句「每日一句」双语学习句
- 16 题阅读与听力摸底自测样本题（各 8 题，按梯度分布且阅读与听力题面不重复）
- 24 道熟词僻义、12 道易混词辨析与 12 道固定搭配练习

在线 AI 助手与精讲按需生成解释，不参与真题评分。

## 字体与开源许可

界面默认跟随系统字体，可在设置中切换内置的 [Noto Sans SC](https://github.com/google/fonts/tree/main/ofl/notosanssc) 和 [Noto Serif SC](https://github.com/google/fonts/tree/main/ofl/notoserifsc)。两款可变字体经 fontTools 裁剪，保留常用简体汉字与应用界面所需字形，遇到生僻字时由系统字体回退显示。

两款字体的版权声明与 SIL Open Font License 1.1 许可全文保存在 `app/src/main/assets/NotoSansSC-OFL.txt` 与 `app/src/main/assets/NotoSerifSC-OFL.txt`。
