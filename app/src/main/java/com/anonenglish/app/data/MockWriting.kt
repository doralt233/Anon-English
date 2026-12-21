package com.anonenglish.app.data

import com.anonenglish.app.model.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Deliberately conservative offline examples. Never invent a student's original sentence. */
private class Rule(val pattern: Regex, val replacement: String, val why: String)
private val rules = listOf(
    Rule(Regex("""(?i)\bI am agree\b"""), "I agree", "agree 自己就是动词，前面不用加 am。"),
    Rule(Regex("""(?i)\b(should|can|could|must) (open|help|play|make|give|provide|work|read|learn)s\b"""),
        "$1 $2", "情态动词后接动词原形，不用加 s。"),
    Rule(Regex("""(?i)\b(libraries|students|people|dates|festivals) is\b"""), "$1 are",
        "这里的主语表示多个对象，所以要搭配 are。"),
    Rule(Regex("""(?i)^(The library|The lunar calendar|This library|This calendar) are\b"""), "$1 is", "这里的主语是单数，用 is。"),
    Rule(Regex("""(?i)\b(is|are) base on\b"""), "$1 based on", "固定搭配是 be based on，别漏写 based 末尾的 d。"),
    Rule(Regex("""(?i)\b(many) student\b"""), "$1 students", "many 后面跟可数名词复数，student 要加 s。")
)

private fun correct(original: String): Correction? {
    var result = original
    val why = mutableListOf<String>()
    for (rule in rules) {
        if (rule.pattern.containsMatchIn(result)) {
            result = rule.pattern.replace(result, rule.replacement)
            why += rule.why
        }
    }
    if (result.first() in 'a'..'z') {
        result = result.replaceFirstChar { it.uppercase() }
        why += "英文句子的第一个字母要大写。"
    }
    if (result.last().isLetter()) {
        result += "."
        why += "完整的陈述句末尾要写句号。"
    }
    return if (result == original) null else Correction(original, result, why.joinToString(" "))
}

internal fun mockWritingJson(prompt: Prompt, draft: String): String {
    val edits = draft.split(Regex("""(?<=[.!?])\s+|[\r\n]+"""))
        .map { it.trim() }.filter { wordCount(it) > 0 }.mapNotNull(::correct)
    val count = wordCount(draft)
    val essay = prompt.type == Exercise.ESSAY
    val minWords = if (prompt.level == Level.CET6) 150 else 120
    val maxWords = if (prompt.level == Level.CET6) 200 else 180
    val expected = if (essay) minWords else 90
    val score = (3 + (count.coerceAtMost(expected) * 10 / expected) - edits.size.coerceAtMost(3)).coerceIn(1, 15)
    val encouragement = when {
        essay && count < minWords -> "已经迈出了第一步！再写一个身边的例子，试着把观点扩展到 $minWords 词。"
        essay && count > maxWords -> "写得很投入！试着删去重复的理由，把篇幅控制在 $maxWords 词以内。"
        essay -> "篇幅达标了！再读一遍，看看每个理由后面有没有具体例子。"
        else -> "译完第一稿了！请逐句对照原文，检查时间、数字和因果关系有没有漏译。离线估分只参考篇幅和少量语法规则。"
    }
    return Json.encodeToString(ReviewReport(score, encouragement, edits, prompt.sample, prompt.phrases))
}
