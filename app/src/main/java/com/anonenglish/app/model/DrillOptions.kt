package com.anonenglish.app.model

import com.anonenglish.app.data.local.WordEntity
import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.random.Random

private val notes = Regex("""[（(][^）)]*[）)]|〔[^〕]*〕|\[[^]]*]""")
private val posLabel = Regex("""(?i)\b(?:adj|adv|prep|pron|conj|det|determiner|vi|vt|n|v|a|ad|num|aux|int|pl|art|modal)\.\s*""")
private val separators = Regex("""[，,；;、/：:\s]+""")
private val englishFragment = Regex("[a-zA-Z]+(?:[-'][a-zA-Z]+)*")

// Keep secondary senses for the explanation. Mixed POS, examples and English clues
// in the dictionary entry must not give away an option before the learner answers.
internal fun cleanGloss(raw: String, english: String): String {
    if (english.equals("connexion", true) && raw.contains("英式拼法")) return "联系，连接"
    if (english.equals("x-ray", true) && raw.contains("X光")) return "伦琴射线"
    val simple = notes.replace(raw, "").replace(posLabel, "")
    val cleaned = englishFragment.replace(simple) { if (it.value.equals(english, true)) "" else it.value }
    return cleaned.split(separators).filter { it.isNotBlank() }.distinct().take(2).joinToString("，")
        .ifBlank { notes.replace(raw, "").trim().takeUnless { it.equals(english, true) }.orEmpty() }
        .ifBlank { "暂无释义" }
}

private fun senses(meaning: String) = notes.replace(meaning, "").replace(posLabel, "")
    .split(separators).map { it.trim('…', '。', '.', '的', '地') }.filter { it.isNotEmpty() }.toSet()

private val aliases = listOf(
    "提高 改进 改善 提升", "选择 选取 挑选", "提供 供应 供给", "建议 提议 劝告",
    "获得 得到 取得 获取 赢得", "方法 办法 方式", "购买 买 买入", "迅速 快速 快",
    "开始 着手 开端", "结束 完成 终止", "必要 必需 必须", "重要 重大 主要",
    "减小 减少 降低 缩减", "增多 增加 增长 增大", "帮助 帮忙 协助 援助",
    "估算 估计 估量 评估 评价", "连续 持续 一贯 恒定", "连接 联系 联结", "保留 保存 保持",
    "采用 采纳 接受", "意识到 认识到 察觉", "离开 离去 出发", "考试 测验 测试", "效果 结果 结局",
    "困难 艰难 难", "错误 差错 过失", "答案 回答 答复", "影响 作用 冲击"
).flatMapIndexed { id, group -> group.split(" ").map { it to id } }.toMap()

private fun spellFamily(s: String): String {
    if (s.length <= 3) return s
    return s.removeSuffix("s").removeSuffix("ing").removeSuffix("ed")
        .removeSuffix("e").replace("our", "or").replace("is", "iz")
}

private class Entry(
    val pair: WordPair,
    val pos: String,
    val full: String = pair.chinese,
    val manual: Boolean = false
) {
    val en = pair.english.lowercase()
    val zh = pair.chinese
    val family = spellFamily(en)
    val definitions by lazy(LazyThreadSafetyMode.NONE) { senses(full) + senses(zh) }
    val aliasesInEntry by lazy(LazyThreadSafetyMode.NONE) { definitions.mapNotNull { aliases[it] }.toSet() }

    fun conflicts(other: Entry): Boolean {
        if (en == other.en || zh == other.zh || family == other.family) return true
        if (definitions.any { it in other.definitions }) return true
        if (aliasesInEntry.any { it in other.aliasesInEntry }) return true
        return definitions.any { a ->
            a.length >= 2 && other.definitions.any { b -> b.length >= 2 && (a in b || b in a) }
        }
    }
}

private data class Pick(val entry: Entry, val score: Int)

// Only used on the short list. Two rows would also work, but one row keeps memory bounded.
private fun editDistance(a: String, b: String): Int {
    val row = IntArray(b.length + 1) { it }
    for (i in a.indices) {
        var prev = i
        row[0] = i + 1
        for (j in b.indices) {
            val above = row[j + 1]
            row[j + 1] = minOf(above + 1, row[j] + 1, prev + if (a[i] == b[j]) 0 else 1)
            prev = above
        }
    }
    return row.last()
}

private fun visualScore(a: String, b: String): Int {
    var start = 0
    val n = minOf(a.length, b.length)
    while (start < n && a[start] == b[start]) start++
    var end = 0
    while (end < n - start && a[a.lastIndex - end] == b[b.lastIndex - end]) end++
    var shared = 0
    for (i in 0 until a.lastIndex) {
        for (j in 0 until b.lastIndex) {
            if (a[i] == b[j] && a[i + 1] == b[j + 1]) {
                shared++
                break
            }
        }
    }
    return 8 * minOf(4, start) + 7 * minOf(4, end) + 40 * shared / maxOf(1, n - 1)
}

private fun meaningScore(a: String, b: String): Int {
    val format = if (a.count { it == '，' } == b.count { it == '，' }) 28 else 0
    val suffix = if (a.lastOrNull() == b.lastOrNull()) 12 else 0
    val related = minOf(2, a.count { it !in "，的地了…" && it in b })
    return format + suffix + related * 14
}

/** One per drill session. A bounded shortlist keeps each question cheap even on the full catalog. */
internal class DrillOptionBank(
    pool: List<WordEntity>,
    private val alternatives: Map<String, List<WordPair>>
) {
    private val catalog by lazy(LazyThreadSafetyMode.NONE) {
        pool.filter { it.english.isNotBlank() && it.meaning.isNotBlank() }
            .map { Entry(it.pair(), it.partOfSpeech, it.meaning) }
    }
    private val byPos by lazy(LazyThreadSafetyMode.NONE) { catalog.groupBy { it.pos } }
    private val byEnglish by lazy(LazyThreadSafetyMode.NONE) { catalog.associateBy { it.en } }
    private val fallback = listOf(
        WordPair("aspect", "方面，层面"), WordPair("feature", "特征，特点"),
        WordPair("method", "方法，办法"), WordPair("result", "结果，成果"),
        WordPair("market", "市场，集市"), WordPair("reason", "原因，理由"),
        WordPair("include", "包括，包含"), WordPair("prevent", "阻止，预防"),
        WordPair("select", "选择，挑选"), WordPair("require", "要求，需要"),
        WordPair("recent", "最近的，近来的"), WordPair("simple", "简单的，朴素的")
    )

    fun make(words: List<WordEntity>, mode: DrillMode, random: Random): List<DrillQuestion> {
        val validWords = words.filter { it.english.isNotBlank() }
        if (mode.typing) return validWords.map { DrillQuestion(it, emptyList()) }
        val english = mode == DrillMode.ZH_EN
        val used = mutableMapOf<String, Int>()
        return validWords.map { word ->
            val target = Entry(word.pair(), word.partOfSpeech, word.meaning)
            val selected = mutableListOf(target)
            fun Entry.label() = if (english) en else zh
            fun offer(pool: List<Entry>, enforceLengthBand: Boolean = true) {
                if (selected.size >= 4) return
                val shortlist = PriorityQueue<Pick>(compareBy { it.score })
                for (candidate in pool) {
                    if (candidate.en == target.en || candidate.zh == "暂无释义" || candidate.en.isBlank()) continue
                    val delta = abs(target.label().length - candidate.label().length)
                    if (enforceLengthBand && pool.size > 80 && delta > 3 && !candidate.manual) continue
                    val similarity = if (english) visualScore(target.en, candidate.en)
                        else meaningScore(target.zh, candidate.zh)
                    val score = similarity - 10 * delta - (used[candidate.en] ?: 0) * 22 +
                        (if (candidate.manual && (!english || similarity > 25)) 52 else 0) + random.nextInt(14)
                    if (shortlist.size == 40 && score <= shortlist.element().score) continue
                    shortlist.add(Pick(candidate, score))
                    if (shortlist.size > 40) shortlist.poll()
                }
                val best = shortlist.map { pick ->
                    val e = pick.entry
                    val distance = if (english && maxOf(e.en.length, target.en.length) <= 32)
                        editDistance(e.en, target.en) * 8 else 0
                    Pick(e, pick.score - distance)
                }.sortedByDescending { it.score }
                // Anchor one distractor at the target's length, then vary the rest. This avoids
                // a lone long/short correct answer and a fixed list on the second attempt.
                val first = best.firstOrNull {
                    it.entry.label().length == target.label().length &&
                        it.score >= best.first().score - 55 && selected.none(it.entry::conflicts)
                }
                // Reject the easy "three matching endings plus one odd one out" pattern.
                // Relax only this visual constraint for tiny or unusual parts of speech.
                val ordered = listOfNotNull(first) + best
                for (balanced in listOf(true, false)) {
                    for (pick in ordered) {
                        val c = pick.entry
                        if (selected.any(c::conflicts)) continue
                        if (balanced && selected.size == 3) {
                            val labels = selected.drop(1).map { it.label() } + c.label()
                            val answer = target.label()
                            val firstChar = labels[0].firstOrNull()
                            val lastChar = labels[0].lastOrNull()
                            if (labels.all { it.length < answer.length } || labels.all { it.length > answer.length }) continue
                            if (firstChar != null && labels.all { it.firstOrNull() == firstChar } && answer.firstOrNull() != firstChar) continue
                            if (lastChar != null && labels.all { it.lastOrNull() == lastChar } && answer.lastOrNull() != lastChar) continue
                            if (!english && labels.all { ('，' in it) != ('，' in answer) }) continue
                        }
                        selected += c
                        if (selected.size == 4) return
                    }
                }
            }
            val curated = alternatives[target.en].orEmpty().map { pair ->
                Entry(pair, target.pos, pair.chinese + "；" + byEnglish[pair.english.lowercase()]?.full.orEmpty(), true)
            }
            offer(byPos[target.pos].orEmpty() + curated)
            offer(catalog)
            if (selected.size < 4) offer(catalog, enforceLengthBand = false)
            offer(fallback.map { Entry(it, "") }, enforceLengthBand = false)
            val options = selected.map { it.pair }.shuffled(random)
            selected.drop(1).forEach { used[it.en] = (used[it.en] ?: 0) + 1 }
            DrillQuestion(word, options)
        }
    }
}
