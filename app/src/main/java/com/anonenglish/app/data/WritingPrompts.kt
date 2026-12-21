package com.anonenglish.app.data

import com.anonenglish.app.model.*

// See SOURCES.md for paper links and scope. Teaching notes and examples are original.
val writingPrompts = listOf(
    Prompt(
        Exercise.ESSAY, "大学图书馆应向公众开放吗？", "2024 年 6 月四级 · 第 1 套 · 写作",
        "学校正在征求同学们的意见。请用英语写一篇短文，表明你是否支持大学图书馆向公众开放，并说明理由。\n30 分钟 · 120–180 词",
        listOf(
            "In my view, …" to "先亮出观点。我认为……",
            "One reason is that …" to "给一个具体理由。一个原因是……",
            "For example, …" to "举一个生活中的例子。",
            "To address this problem, we could …" to "回应顾虑。为了解决这个问题，我们可以……"
        ),
        """In my view, university libraries should open their doors to the public at certain times. Many people in our community want to keep learning, but they cannot afford to buy every book they need.

For example, a retired neighbor of mine is studying local history. With access to our library, she could read old newspapers and share what she learns with local schools. Students could also benefit from meeting readers with different experiences.

Of course, students need quiet places to study, especially before exams. To address this problem, the library could reserve some rooms for students and ask visitors to book a seat online.

By taking these simple steps, our university could share its resources without making it harder for students to study.""",
        listOf(Phrase("in my view", "在我看来"), Phrase("have access to", "有机会使用或接触"),
            Phrase("benefit from", "从……中获益")),
        Correction("The library should opens on Sundays.", "The library should open on Sundays.",
            "should 已经表示“应该”，后面的动词用原形 open，不再加 s。")
    ),
    Prompt(
        Exercise.TRANSLATION, "中国农历", "2024 年 6 月四级 · 第 2 套 · 汉译英",
        """请将下面这段话译成英文（据真题整理）。

中国的农历（the lunar calendar）已有几千年的历史，是古人观察日月运行后编制的。它长期影响着人们的农事活动和日常生活。过去，人们用它记日子、定农时，充分利用自然条件和气候特点，让庄稼收成更好、品质更高。

中国的春节、中秋节等传统节日的日期都基于农历。作为中国传统文化不可缺少的一部分，农历至今仍被普遍使用。""",
        listOf(
            "… dates back to …" to "交代起源。可以追溯到……",
            "… in order to …" to "说明目的。为了……",
            "The dates of …" to "翻译节日这一句时，先找出主语“日期”。",
            "… such as A and B …" to "在类别后面举例，例如 A 和 B。",
            "… are based on …" to "表示“以……为依据”。dates 是复数，用 are。"
        ),
        """The Chinese lunar calendar dates back thousands of years. It was developed by observing the movements of the sun and the moon. For centuries, it has shaped both farming practices and everyday life. In the past, people used it to keep track of dates and plan farm work. This helped them make the most of local resources and weather conditions to grow more crops of better quality.

The dates of traditional Chinese festivals, such as the Spring Festival and the Mid-Autumn Festival, are determined by the lunar calendar. It remains an essential part of traditional Chinese culture and is still widely used today.""",
        listOf(Phrase("such as", "例如，诸如"), Phrase("be based on", "以……为依据"),
            Phrase("be determined by", "由……决定")),
        Correction("The dates is based on the lunar calendar.", "The dates are based on the lunar calendar.",
            "先找主语 dates。它表示多个日期，所以这里应当用 are。")
    )
)
