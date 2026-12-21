package com.anonenglish.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anonenglish.app.ui.EnglishSpeech
import com.anonenglish.app.ui.StudyApp
import com.anonenglish.app.ui.theme.AppTheme
import com.anonenglish.app.viewmodel.StudyViewModel
import com.anonenglish.app.viewmodel.LibraryViewModel

class MainActivity : ComponentActivity() {
    private val speech by lazy { EnglishSpeech(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        setContent {
            val vm: StudyViewModel = viewModel {
                StudyViewModel((application as AnonApplication).repository)
            }
            val library: LibraryViewModel = viewModel { LibraryViewModel(application) }
            androidx.compose.runtime.CompositionLocalProvider(
                com.anonenglish.app.ui.LocalLibrary provides library
            ) {
                AppTheme(vm.style.collectAsStateWithLifecycle().value, library.style.collectAsStateWithLifecycle().value) {
                    StudyApp(vm, speech)
                }
            }
        }
    }

    override fun onStop() {
        speech.stop()
        super.onStop()
    }

    override fun onDestroy() {
        speech.release()
        super.onDestroy()
    }
}
