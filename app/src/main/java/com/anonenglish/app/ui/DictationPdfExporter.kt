package com.anonenglish.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.res.ResourcesCompat
import com.anonenglish.app.R
import com.anonenglish.app.data.local.WordEntity
import java.io.OutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter

enum class DictationSheetMode(val label: String, val subtitle: String) {
    HIDE_ENGLISH("看中文写英文", "隐藏英文拼写，保留中文与音标线索，适合默写自测"),
    HIDE_CHINESE("看英文写中文", "隐藏中文释义，保留英文与音标，适合阅读认义自测"),
    BILINGUAL_REVIEW("中英对照复习纸", "同时打印英文、音标与中文释义，适合打印背诵")
}

data class DictationRowPlan(
    val number: Int,
    val leftPrimary: String,
    val leftSecondary: String,
    val rightPrimary: String,
    val blankLeft: Boolean,
    val blankRight: Boolean
)

data class DictationPagePlan(
    val pageNumber: Int,
    val totalPages: Int,
    val rows: List<DictationRowPlan>
)

/**
 * Generates printable A4 PDF dictation sheets using Android's built-in PdfDocument
 * and bundled Noto Sans SC font so Chinese characters and IPA phonetics render cleanly.
 */
object DictationPdfExporter {
    private const val PAGE_WIDTH = 595 // A4 @ 72 dpi
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_X = 40f
    private const val TOP_Y = 48f
    private const val BOTTOM_LIMIT = 790f
    private const val ROW_HEIGHT = 36f

    internal val rowsPerPage: Int = ((BOTTOM_LIMIT - (TOP_Y + 62f)) / ROW_HEIGHT).toInt().coerceAtLeast(1)

    fun planPages(words: List<WordEntity>, mode: DictationSheetMode): List<DictationPagePlan> {
        if (words.isEmpty()) return emptyList()
        val totalPages = (words.size + rowsPerPage - 1) / rowsPerPage
        return (0 until totalPages).map { pageIndex ->
            val start = pageIndex * rowsPerPage
            val end = minOf(start + rowsPerPage, words.size)
            val rows = (start until end).map { idx ->
                val w = words[idx]
                when (mode) {
                    DictationSheetMode.HIDE_ENGLISH -> DictationRowPlan(
                        number = idx + 1,
                        leftPrimary = "",
                        leftSecondary = w.phonetic,
                        rightPrimary = w.definition,
                        blankLeft = true,
                        blankRight = false
                    )
                    DictationSheetMode.HIDE_CHINESE -> DictationRowPlan(
                        number = idx + 1,
                        leftPrimary = w.english,
                        leftSecondary = w.phonetic,
                        rightPrimary = "",
                        blankLeft = false,
                        blankRight = true
                    )
                    DictationSheetMode.BILINGUAL_REVIEW -> DictationRowPlan(
                        number = idx + 1,
                        leftPrimary = w.english,
                        leftSecondary = w.phonetic,
                        rightPrimary = w.definition,
                        blankLeft = false,
                        blankRight = false
                    )
                }
            }
            DictationPagePlan(pageIndex + 1, totalPages, rows)
        }
    }

    private class SheetPaints(context: Context) {
        val regularFace: Typeface = runCatching { ResourcesCompat.getFont(context, R.font.notosanssc) }.getOrNull()
            ?: Typeface.SANS_SERIF
        val boldFace: Typeface = runCatching { Typeface.create(regularFace, Typeface.BOLD) }.getOrNull()
            ?: Typeface.DEFAULT_BOLD
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = boldFace; textSize = 16f; color = Color.rgb(36, 36, 46)
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = regularFace; textSize = 9.5f; color = Color.rgb(110, 110, 125)
        }
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = boldFace; textSize = 10.5f; color = Color.rgb(190, 56, 116)
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = regularFace; textSize = 11f; color = Color.rgb(30, 30, 38)
        }
        val wordPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = boldFace; textSize = 11.5f; color = Color.rgb(30, 30, 38)
        }
        val phoneticPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = regularFace; textSize = 9.5f; color = Color.rgb(100, 100, 115)
        }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(215, 215, 224); strokeWidth = 0.8f
        }
        val writeLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(170, 170, 185); strokeWidth = 0.9f
        }
    }

    internal fun drawPageToCanvas(
        context: Context,
        canvas: Canvas,
        title: String,
        totalWords: Int,
        mode: DictationSheetMode,
        dateText: String,
        pagePlan: DictationPagePlan
    ) {
        drawPage(canvas, title, totalWords, mode, dateText, pagePlan, SheetPaints(context))
    }

    private fun drawPage(
        canvas: Canvas,
        title: String,
        totalWords: Int,
        mode: DictationSheetMode,
        dateText: String,
        pagePlan: DictationPagePlan,
        p: SheetPaints
    ) {
        canvas.drawText("Anon English · $title", MARGIN_X, TOP_Y, p.titlePaint)
        canvas.drawText(
            "${mode.label} · 共 $totalWords 词 · 导出日期 $dateText · 第 ${pagePlan.pageNumber} / ${pagePlan.totalPages} 页",
            MARGIN_X,
            TOP_Y + 18f,
            p.metaPaint
        )

        val colNoX = MARGIN_X
        val colLeftX = MARGIN_X + 28f
        val colRightX = 310f
        val tableTop = TOP_Y + 34f
        canvas.drawLine(MARGIN_X, tableTop, PAGE_WIDTH - MARGIN_X, tableTop, p.linePaint)

        val headerY = tableTop + 16f
        canvas.drawText("#", colNoX, headerY, p.headerPaint)
        when (mode) {
            DictationSheetMode.HIDE_ENGLISH -> {
                canvas.drawText("英文默写区", colLeftX, headerY, p.headerPaint)
                canvas.drawText("音标与中文释义", colRightX, headerY, p.headerPaint)
            }
            DictationSheetMode.HIDE_CHINESE -> {
                canvas.drawText("英文与音标", colLeftX, headerY, p.headerPaint)
                canvas.drawText("中文释义默写区", colRightX, headerY, p.headerPaint)
            }
            DictationSheetMode.BILINGUAL_REVIEW -> {
                canvas.drawText("英文与音标", colLeftX, headerY, p.headerPaint)
                canvas.drawText("中文释义", colRightX, headerY, p.headerPaint)
            }
        }
        val firstRowTop = tableTop + 24f
        canvas.drawLine(MARGIN_X, firstRowTop, PAGE_WIDTH - MARGIN_X, firstRowTop, p.linePaint)

        pagePlan.rows.forEachIndexed { rowIdx, row ->
            val rowTop = firstRowTop + rowIdx * ROW_HEIGHT
            val baseline = rowTop + 16f
            val subBaseline = rowTop + 29f

            canvas.drawText("${row.number}", colNoX, baseline, p.metaPaint)
            val phoneticText = ellipsize(row.leftSecondary, p.phoneticPaint, 230f)

            if (row.blankLeft) {
                canvas.drawLine(colLeftX, baseline + 3f, colRightX - 24f, baseline + 3f, p.writeLinePaint)
            } else {
                canvas.drawText(ellipsize(row.leftPrimary, p.wordPaint, 230f), colLeftX, baseline, p.wordPaint)
            }
            if (phoneticText.isNotBlank()) {
                canvas.drawText(phoneticText, colLeftX, subBaseline, p.phoneticPaint)
            }
            if (row.blankRight) {
                canvas.drawLine(colRightX, baseline + 3f, PAGE_WIDTH - MARGIN_X, baseline + 3f, p.writeLinePaint)
            } else {
                canvas.drawText(ellipsize(row.rightPrimary, p.textPaint, PAGE_WIDTH - MARGIN_X - colRightX), colRightX, baseline, p.textPaint)
            }
            canvas.drawLine(MARGIN_X, rowTop + ROW_HEIGHT, PAGE_WIDTH - MARGIN_X, rowTop + ROW_HEIGHT, p.linePaint)
        }

        canvas.drawText(
            "Anon English 离线打印默写纸 · 仅使用本地学习词汇生成",
            MARGIN_X,
            PAGE_HEIGHT - 22f,
            p.metaPaint
        )
    }

    fun exportToStream(
        context: Context,
        title: String,
        words: List<WordEntity>,
        mode: DictationSheetMode,
        output: OutputStream
    ): Int {
        require(words.isNotEmpty()) { "没有可导出的单词" }
        val paints = SheetPaints(context)
        val doc = PdfDocument()
        val dateText = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
        val pages = planPages(words, mode)

        try {
            for (pagePlan in pages) {
                val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pagePlan.pageNumber).create()
                val page = doc.startPage(pageInfo)
                try {
                    drawPage(page.canvas, title, words.size, mode, dateText, pagePlan, paints)
                } finally {
                    doc.finishPage(page)
                }
            }
            doc.writeTo(output)
            return pages.size
        } finally {
            doc.close()
        }
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        val clean = text.replace('\n', ' ').trim()
        if (clean.isEmpty() || paint.measureText(clean) <= maxWidth) return clean
        val count = paint.breakText(clean, true, (maxWidth - paint.measureText("…")).coerceAtLeast(10f), null)
        return if (count <= 0) "…" else clean.substring(0, count).trimEnd() + "…"
    }
}
