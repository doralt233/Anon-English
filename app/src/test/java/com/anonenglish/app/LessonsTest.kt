package com.anonenglish.app

import com.anonenglish.app.data.glossary
import com.anonenglish.app.data.lessons
import com.anonenglish.app.model.englishWord
import org.junit.Test

class LessonsTest {
    @Test fun allWordsIncludingTitlesHaveGlosses() {
        check(lessons.size == 2)
        lessons.forEach { lesson ->
            check(lesson.sentences.count { it.analysis != null } in 2..3)
            check(lesson.sentences.all { it.zh.isNotBlank() })
            (lesson.sentences.map { it.en } + lesson.title).forEach { text ->
                englishWord.findAll(text).forEach { check(glossary.getValue(it.value.lowercase()).isNotBlank()) }
            }
        }
    }
}
