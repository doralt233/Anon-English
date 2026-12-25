package com.anonenglish.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anonenglish.app.model.ThemeMode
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
            val style = vm.style.collectAsStateWithLifecycle().value
            val themeMode = vm.themeMode.collectAsStateWithLifecycle().value
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            DisposableEffect(darkTheme) {
                val barStyle = if (darkTheme) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
                onDispose {}
            }
            androidx.compose.runtime.CompositionLocalProvider(
                com.anonenglish.app.ui.LocalLibrary provides library
            ) {
                AppTheme(style, library.style.collectAsStateWithLifecycle().value, themeMode) {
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
