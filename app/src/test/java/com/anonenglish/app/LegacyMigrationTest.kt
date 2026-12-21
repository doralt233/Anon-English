package com.anonenglish.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.anonenglish.app.data.local.*
import com.anonenglish.app.model.Level
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LegacyMigrationTest {
    @Test fun v4AndV5UpgradePreservesImportedWordsAndBookmarks() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        for (version in listOf(4, 5)) {
            val name = "legacy$version.db"
            val schema = File("schemas/${StudyDatabase::class.java.name}/$version.json")
            val entities = JSONObject(schema.readText()).getJSONObject("database").getJSONArray("entities")
            context.openOrCreateDatabase(name, 0, null).use { old ->
                for (i in 0 until entities.length()) {
                    val entity = entities.getJSONObject(i)
                    val table = entity.getString("tableName")
                    fun create(item: JSONObject) = old.execSQL(
                        item.getString("createSql").replace("\${TABLE_NAME}", table))
                    create(entity)
                    entity.optJSONArray("indices")?.let { indices ->
                        for (j in 0 until indices.length()) create(indices.getJSONObject(j))
                    }
                }
                old.execSQL("INSERT INTO words(id,level,english,phonetic,meaning,example,translation,active) VALUES(-7,'CET4','improve','','提高','','',0)")
                old.execSQL("INSERT INTO mistakes VALUES(-7,3,1234)")
                if (version == 5) old.execSQL("INSERT INTO skipped_words VALUES(-7,'CET4',1234)")
                old.version = version
            }
            val db = Room.databaseBuilder(context, StudyDatabase::class.java, name)
                .addMigrations(StudyDatabase.FROM_4, StudyDatabase.FROM_5).build()
            try {
                db.library().upsertWordGroupTag(WordGroupTagEntity(-7, Level.CET4, "易错", 1234))
                val word = starterWords.first { it.english == "improve" && it.level == Level.CET4 }
                db.studyDao().seedCatalog(listOf(word))
                val archive = db.library().export()
                check(archive.mistakes.single().let { it.wordId == word.id && it.times == 3 })
                check(archive.wordGroupTags.single().wordId == word.id)
                if (version == 5) check(archive.skippedWords.single().wordId == word.id)
            } finally {
                db.close()
            }
        }
    }
}
