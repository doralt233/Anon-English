package com.anonenglish.app

import android.app.Application
import android.os.Build
import androidx.compose.ui.graphics.asImageBitmap
import androidx.room.Room
import com.anonenglish.app.data.ListeningAudioCacheManager
import com.anonenglish.app.data.RoomStudyRepository
import com.anonenglish.app.data.StudyRepository
import com.anonenglish.app.data.local.StudyDatabase

class AnonApplication : Application() {
    private val isRobolectric: Boolean
        get() = Build.FINGERPRINT.equals("robolectric", ignoreCase = true)

    val listeningAudioCache by lazy { ListeningAudioCacheManager(this) }
    val portrait by lazy {
        android.graphics.BitmapFactory.decodeResource(resources, R.drawable.reading_portrait).asImageBitmap()
    }
    override fun onCreate() {
        super.onCreate()
        if (!isRobolectric) {
            kotlin.concurrent.thread(name = "HomePortrait") { portrait }
        }
    }

    private val database = lazy {
        if (isRobolectric) {
            Room.inMemoryDatabaseBuilder(this, StudyDatabase::class.java).build()
        } else {
            Room.databaseBuilder(this, StudyDatabase::class.java, "study.db")
                .addMigrations(StudyDatabase.FROM_1, StudyDatabase.FROM_2, StudyDatabase.FROM_3, StudyDatabase.FROM_4, StudyDatabase.FROM_5).build()
        }
    }

    val library by lazy { database.value.library() }

    val repository: StudyRepository by lazy {
        RoomStudyRepository(
            database.value.studyDao(),
            getSharedPreferences("plan", MODE_PRIVATE),
            assets = assets
        )
    }

    // Android owns the process lifetime. Virtual test environments terminate the app explicitly.
    override fun onTerminate() {
        if (database.isInitialized()) database.value.close()
        super.onTerminate()
    }
}
