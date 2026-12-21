package com.anonenglish.app.data

import android.content.res.AssetManager
import android.text.Html
import com.anonenglish.app.model.ExamPaper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

@Serializable
data class Cue(val chars: Int, val ms: List<Int>, val en: List<Int>, val zh: List<Int>)
data class Clip(val en: String, val zh: String, val time: Int)

fun transcriptId(paper: ExamPaper): String {
    if (paper.setNo != 3) return paper.id
    val shared = if (paper.level == "CET4" && paper.year == 2024) 2 else 1
    return paper.id.dropLast(1) + shared
}

fun transcriptUrl(id: String): String {
    val (level, ym, no) = id.split("-")
    return "https://english-exam.lazynote.cn/$level/sections/listening/${ym.take(4)}-${ym.takeLast(2)}-$no/"
}

internal fun parseTranscript(page: String, times: List<Cue>): List<Clip> {
    fun paragraphs(lang: String) = Regex("""<p [^>]*class="lt-$lang"[^>]*>(.*?)</p>""",
        RegexOption.DOT_MATCHES_ALL).findAll(page).map {
        val raw = it.groupValues[1].replace(Regex("<span.*?</span>"), "")
        Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString().trim()
    }.toList()
    val en = paragraphs("en")
    val zh = paragraphs("zh")
    require(times.isNotEmpty() && en.size == times.size && zh.size == en.size)
    // Boundary lengths ignore whitespace so HTML layout changes cannot shift later subtitles.
    fun split(text: String, spans: List<Int>): List<String> {
        var offset = 0
        val parts = spans.map { length ->
            val start = offset
            var remaining = length
            while (offset < text.length && remaining > 0) {
                if (!text[offset++].isWhitespace()) remaining--
            }
            require(remaining == 0 && length > 0)
            text.substring(start, offset).trim()
        }
        require(text.substring(offset).isBlank())
        return parts
    }
    return en.indices.flatMap { i ->
        val cue = times[i]
        require(cue.chars == en[i].uppercase().count { it in 'A'..'Z' })
        val lines = split(en[i], cue.en)
        val translations = split(zh[i], cue.zh)
        require(lines.size == cue.ms.size && translations.size == lines.size)
        lines.mapIndexed { j, line -> Clip(line, translations[j], cue.ms[j]) }
    }
}

object Transcripts {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, List<Clip>>()
    fun cached(id: String): List<Clip> = cache[id].orEmpty()
    private val http = OkHttpClient.Builder().callTimeout(22, TimeUnit.SECONDS).followRedirects(false).build()
    suspend fun fetch(assets: AssetManager, id: String) = withContext(Dispatchers.IO) {
        val times = assets.open("cues/$id.json").bufferedReader().use { Json.decodeFromString<List<Cue>>(it.readText()) }
        val request = Request.Builder().url(transcriptUrl(id)).build()
        http.newCall(request).execute().use { resp ->
            check(resp.isSuccessful)
            val src = requireNotNull(resp.body).source()
            require(!src.request(3L * 1024 * 1024))
            parseTranscript(src.readUtf8(), times).also { cache[id] = it }
        }
    }
}
