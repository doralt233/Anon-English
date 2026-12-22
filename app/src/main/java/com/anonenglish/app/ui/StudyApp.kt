package com.anonenglish.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.anonenglish.app.model.ExamMode
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import com.anonenglish.app.viewmodel.StudyViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.isActive

private enum class Tab(val label: String, val icon: ImageVector) {
    Today("今日学习", Glyphs.Home), Words("背单词", Glyphs.Book),
    Skills("听说读写", Glyphs.Audio), Mine("我的", Glyphs.Person)
}

@Composable
fun StudyApp(vm: StudyViewModel, speech: EnglishSpeech) {
    val library = LocalLibrary.current
    val updateVm: com.anonenglish.app.updater.UpdateViewModel = viewModel()
    val updateState by updateVm.uiState.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val accent by vm.accent.collectAsStateWithLifecycle()
    val style by vm.style.collectAsStateWithLifecycle()
    val aiConfig by vm.aiConfig.collectAsStateWithLifecycle()
    val showTutorial by vm.showTutorial.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    LaunchedEffect(accent) { speech.changeAccent(accent) }
    LaunchedEffect(Unit) { updateVm.checkSilentlyIfDue() }
    val notice by library.notice.collectAsStateWithLifecycle()
    val navigator = rememberNavController()
    val entry by navigator.currentBackStackEntryAsState()
    val active = entry?.destination?.route ?: Tab.Today.name
    val fullScreen = active.startsWith("practice/") || active == "writing" || active == "drill" || active == "vocab" ||
        active in listOf("library", "calendar", "review", "roots", "placement", "photo_lookup", "shadowing") ||
        active.startsWith("adaptive_plan") || active == "ai_settings" || active == "exam_hub" ||
        active.startsWith("exam_session") || active.startsWith("exam_review")
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, vm) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                vm.refreshDate()
                delay(30_000L)
            }
        }
    }
    LaunchedEffect(active, state.level, state.round.current?.word?.id, state.round.number, state.round.explanation) { speech.stop() }
    fun go(tab: Tab) {
        if (tab.name == active) return
        navigator.navigate(tab.name) {
            popUpTo(navigator.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    if (active != "library" && notice != null) {
        AlertDialog(onDismissRequest = { library.notice.value = null },
            text = { Text(notice.orEmpty()) },
            confirmButton = { TextButton(onClick = { library.notice.value = null }) { Text("知道了") } })
    }
    CompositionLocalProvider(LocalCoach provides aiConfig) {
    Box(Modifier.fillMaxSize()) {
    Scaffold(
        contentWindowInsets = if (fullScreen) WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal
        ) else WindowInsets.safeDrawing,
        bottomBar = {
            if (!fullScreen) Column {
                HorizontalDivider(color = Line)
                NavigationBar(containerColor = Color.White, tonalElevation = 0.dp) {
                    Tab.entries.forEach { item ->
                        val selected = item.name == active
                        NavigationBarItem(
                            selected = selected,
                            onClick = withFeedback { go(item) },
                            icon = { Icon(item.icon, contentDescription = null, Modifier.size(24.dp)) },
                            label = {
                                Text(item.label, fontSize = 12.sp, lineHeight = 17.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                            },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = SoftAccent, selectedIconColor = AccentColor, selectedTextColor = AccentColor,
                                unselectedIconColor = Muted, unselectedTextColor = Muted
                            )
                        )
                    }
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            when {
                state.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                state.error != null -> Column(Modifier.align(Alignment.Center).padding(24.dp)) {
                    Text(state.error.orEmpty())
                    Spacer(Modifier.height(20.dp))
                    MainAction("重新读取", onClick = vm::retry)
                }
                else -> NavHost(navigator, startDestination = Tab.Today.name,
                    enterTransition = { androidx.compose.animation.EnterTransition.None },
                    exitTransition = { androidx.compose.animation.ExitTransition.None }) {
                    composable(Tab.Today.name) {
                        TodayScreen(
                            state = state,
                            onSelect = vm::select,
                            setTarget = vm::changeTarget,
                            review = { DailyReviewCard(state, vm) { navigator.navigate("review") } },
                            setDailyGoal = vm::changeDailyGoal,
                            start = { go(Tab.Words) },
                            speak = speech::speak,
                            openExam = { navigator.navigate("exam_hub") { launchSingleTop = true } },
                            openDailyReading = { paper ->
                                navigator.navigate("exam_session/${paper.id}/${ExamMode.CAREFUL.name}") { launchSingleTop = true }
                            },
                            openDailyListening = { paper ->
                                navigator.navigate("exam_session/${paper.id}/${ExamMode.LISTENING.name}") { launchSingleTop = true }
                            },
                            onSpeakDailySentence = { vm.markSentenceStudied(state.dailySentence) },
                            resetRandomPool = vm::resetRandomPool,
                            openAdaptivePlan = { navigator.navigate("adaptive_plan/0") { launchSingleTop = true } },
                            openPlacement = { navigator.navigate("placement") { launchSingleTop = true } }
                        )
                    }
                    composable(Tab.Words.name) {
                        WordScreen(
                            state = state, accent = accent, changeAccent = vm::changeAccent,
                            speak = speech::speak, busy = busy,
                            answer = vm::answer, advance = vm::advance, dismiss = vm::dismissSummary,
                            drill = { navigator.navigate("drill") { launchSingleTop = true } },
                            tools = { navigator.navigate("practice/$it") },
                            openVocab = { navigator.navigate("vocab") { launchSingleTop = true } },
                            skipWord = vm::skipWord
                        )
                    }
                    composable("practice/{title}") { entry ->
                        when (val toolTitle = entry.arguments?.getString("title").orEmpty()) {
                            "单词地图" -> {
                                WordMap(
                                    state = state,
                                    speak = speech::speak,
                                    bookmark = vm::bookmarkWord,
                                    skipWord = vm::skipWord,
                                    unskipWord = vm::unskipWord,
                                    skipWords = vm::skipWords,
                                    unskipWords = vm::unskipWords
                                ) { navigator.popBackStack() }
                                return@composable
                            }
                            "词根词缀" -> {
                                RootsScreen(state, speech::speak, vm::bookmarkWord) { navigator.popBackStack() }
                                return@composable
                            }
                            "摸底自测" -> {
                                PlacementScreen(
                                    speak = speech::speak,
                                    openAdaptivePlan = { goal -> navigator.navigate("adaptive_plan/$goal") { launchSingleTop = true } },
                                    back = { navigator.popBackStack() }
                                )
                                return@composable
                            }
                            "跟读自评" -> {
                                ShadowingScreen(state, speech::speak, speech::stop) { navigator.popBackStack() }
                                return@composable
                            }
                            else -> PracticeTools(
                                toolTitle, state, accent, speech::speak, vm::drillMiss,
                                vm::examPapers, { id, mode -> navigator.navigate("exam_session/$id/${mode.name}") { launchSingleTop = true } }
                            ) { navigator.popBackStack() }
                        }
                    }
                    composable("roots") {
                        RootsScreen(state, speech::speak, vm::bookmarkWord) { navigator.popBackStack() }
                    }
                    composable("placement") {
                        PlacementScreen(
                            speak = speech::speak,
                            openAdaptivePlan = { goal -> navigator.navigate("adaptive_plan/$goal") { launchSingleTop = true } },
                            back = { navigator.popBackStack() }
                        )
                    }
                    composable("adaptive_plan/{suggested}") { entry ->
                        val suggested = entry.arguments?.getString("suggested")?.toIntOrNull()?.takeIf { it > 0 }
                        AdaptivePlanScreen(
                            state = state,
                            initialSuggestedGoal = suggested,
                            applyDailyGoal = vm::changeDailyGoal,
                            openPlacement = { navigator.navigate("placement") { launchSingleTop = true } },
                            back = { navigator.popBackStack() }
                        )
                    }
                    composable("photo_lookup") {
                        PhotoLookupScreen(
                            state = state,
                            aiConfig = aiConfig,
                            onImportWords = { entries ->
                                vm.importNotebookWords(entries, source = "选图取词")
                            },
                            openAiSettings = { navigator.navigate("ai_settings") { launchSingleTop = true } },
                            back = { navigator.popBackStack() }
                        )
                    }
                    composable("shadowing") {
                        ShadowingScreen(state, speech::speak, speech::stop) { navigator.popBackStack() }
                    }
                    composable("vocab") {
                        VocabBrowserScreen(
                            state = state,
                            accent = accent,
                            busy = busy,
                            speak = speech::speak,
                            bookmarkWord = vm::bookmarkWord,
                            removeMistake = vm::removeMistake,
                            skipWord = vm::skipWord,
                            unskipWord = vm::unskipWord,
                            back = { navigator.popBackStack() }
                        )
                    }
                    composable("drill") {
                        DrillScreen(state, accent, speech, busy, vm::drillMiss) { navigator.popBackStack() }
                    }
                    composable(Tab.Skills.name) {
                        SkillsScreen(
                            aiConfig = aiConfig,
                            openAiSettings = { navigator.navigate("ai_settings") { launchSingleTop = true } },
                            state = state,
                            accent = accent,
                            busy = busy,
                            bookmark = vm::bookmark,
                            bookmarkWord = vm::bookmarkWord,
                            speak = speech::speak,
                            player = speech,
                            loadExamPapers = vm::examPapers,
                            write = { navigator.navigate("writing") { launchSingleTop = true } },
                            openExam = { navigator.navigate("exam_hub") { launchSingleTop = true } },
                            openExamPaper = { paperId, mode ->
                                navigator.navigate("exam_session/$paperId/${mode.name}") { launchSingleTop = true }
                            },
                            onResetLessonRandom = { vm.resetRandomPool(com.anonenglish.app.model.RandomPoolKind.LESSONS) },
                            onResetReadingRandom = { vm.resetRandomPool(com.anonenglish.app.model.RandomPoolKind.readingFor(state.level)) },
                            onResetListeningRandom = { vm.resetRandomPool(com.anonenglish.app.model.RandomPoolKind.listeningFor(state.level)) },
                            onMarkReadingDone = vm::markSkillReadingCompleted,
                            onMarkListeningDone = vm::markSkillListeningCompleted,
                            onMarkLessonDone = vm::markLessonStudied
                        )
                    }
                    composable("writing") {
                        WritingScreen(
                            study = state,
                            busy = busy,
                            save = vm::savePhrase,
                            exit = { navigator.popBackStack() },
                            aiConfig = aiConfig,
                            openAiSettings = { navigator.navigate("ai_settings") { launchSingleTop = true } }
                        )
                    }
                    composable("ai_settings") {
                        AiSettingsScreen(
                            aiConfig = aiConfig,
                            onSave = vm::changeAiConfig,
                            back = { navigator.popBackStack() }
                        )
                    }
                    composable("library") { LibrarySettings { navigator.popBackStack() } }
                    composable("calendar") { CalendarScreen(state) { navigator.popBackStack() } }
                    composable("review") {
                        ReviewScreen(
                            state = state,
                            vm = vm,
                            ai = aiConfig,
                            speech = speech,
                            accent = accent,
                            busy = busy,
                            openDrill = { navigator.navigate("drill") { launchSingleTop = true } },
                            openTool = { t -> navigator.navigate("practice/$t") },
                            openExam = { navigator.navigate("exam_hub") { launchSingleTop = true } },
                            back = { navigator.popBackStack() }
                        )
                    }
                    composable("exam_hub") {
                        // Query Room on entry, including after navigation and process recreation.
                        val drafts by library.drafts.collectAsStateWithLifecycle(initialValue = null)
                        if (drafts == null) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                            return@composable
                        }
                        val level = state.level
                        val papers by key(level) {
                            produceState<List<com.anonenglish.app.model.ExamPaper>?>(null) {
                                value = withContext(Dispatchers.IO) { vm.examPapers(level) }
                            }
                        }
                        if (papers == null) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                            return@composable
                        }
                        ExamHubScreen(
                            state = state,
                            papers = papers.orEmpty(),
                            drafts = drafts.orEmpty(),
                            openReview = { navigator.navigate("review") },
                            onSelectLevel = vm::select,
                            onStartExam = { paperId, mode ->
                                navigator.navigate("exam_session/$paperId/${mode.name}") { launchSingleTop = true }
                            },
                            onReviewAttempt = { attemptId ->
                                navigator.navigate("exam_review/$attemptId") { launchSingleTop = true }
                            },
                            onDeleteAttempt = vm::deleteExamAttempt,
                            back = { navigator.popBackStack() }
                        )
                    }
                    composable("exam_session/{paperId}/{mode}") { backStackEntry ->
                        // Query Room on entry, including after navigation and process recreation.
                        val drafts by library.drafts.collectAsStateWithLifecycle(initialValue = null)
                        if (drafts == null) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                            return@composable
                        }
                        val paperId = backStackEntry.arguments?.getString("paperId").orEmpty()
                        val modeName = backStackEntry.arguments?.getString("mode").orEmpty()
                        var result by remember(paperId) { mutableStateOf<Result<com.anonenglish.app.model.ExamPaper?>?>(null) }
                        LaunchedEffect(paperId) {
                            result = withContext(Dispatchers.IO) { runCatching { vm.examPaper(paperId) } }
                        }
                        if (result == null) { CircularProgressIndicator(); return@composable }
                        val paper = result?.getOrNull()
                        val mode = ExamMode.fromName(modeName)
                        if (paper == null) {
                            LaunchedEffect(Unit) { navigator.popBackStack() }
                        } else {
                            val savedWords = remember(state.mistakes) {
                                state.mistakes.map { it.word.english.lowercase() }.toSet()
                            }
                            ExamSessionScreen(
                                paper = paper,
                                mode = mode,
                                draft = drafts?.find { it.paperId == paper.id && it.mode == mode.name },
                                aiConfig = aiConfig,
                                openAiSettings = { navigator.navigate("ai_settings") { launchSingleTop = true } },
                                savedWords = savedWords,
                                busy = busy,
                                onSavePhrase = vm::savePhrase,
                                onSaveAttempt = vm::saveExamAttempt,
                                exit = { navigator.popBackStack() }
                            )
                        }
                    }
                    composable("exam_review/{attemptId}") { backStackEntry ->
                        // Query Room on entry, including after navigation and process recreation.
                        val drafts by library.drafts.collectAsStateWithLifecycle(initialValue = null)
                        if (drafts == null) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                            return@composable
                        }
                        val attemptId = backStackEntry.arguments?.getString("attemptId")?.toLongOrNull()
                        val attempt = state.examAttempts.firstOrNull { it.id == attemptId }
                        var result by remember(attempt?.paperId) { mutableStateOf<Result<com.anonenglish.app.model.ExamPaper?>?>(null) }
                        LaunchedEffect(attempt?.paperId) {
                            result = withContext(Dispatchers.IO) { runCatching { attempt?.let { vm.examPaper(it.paperId) } } }
                        }
                        if (result == null) { CircularProgressIndicator(); return@composable }
                        val paper = result?.getOrNull()
                        if (attempt == null || paper == null) {
                            LaunchedEffect(Unit) { navigator.popBackStack() }
                        } else {
                            val savedWords = remember(state.mistakes) {
                                state.mistakes.map { it.word.english.lowercase() }.toSet()
                            }
                            ExamSessionScreen(
                                paper = paper,
                                mode = ExamMode.fromName(attempt.mode),
                                history = attempt,
                                draft = drafts?.find { it.paperId == paper.id && it.mode == attempt.mode },
                                aiConfig = aiConfig,
                                openAiSettings = { navigator.navigate("ai_settings") { launchSingleTop = true } },
                                savedWords = savedWords,
                                busy = busy,
                                onSavePhrase = vm::savePhrase,
                                onSaveAttempt = vm::saveExamAttempt,
                                exit = { navigator.popBackStack() }
                            )
                        }
                    }
                    composable(Tab.Mine.name) {
                        ProfileScreen(
                            state = state, speak = speech::speak, remove = vm::removeMistake,
                            style = style, changeStyle = vm::changeStyle,
                            accent = accent, changeAccent = vm::changeAccent,
                            dailyGoal = state.dailyGoal, changeDailyGoal = vm::changeDailyGoal,
                            aiConfig = aiConfig,
                            openAiSettings = { navigator.navigate("ai_settings") { launchSingleTop = true } },
                            replayTutorial = vm::replayTutorial,
                            library = { navigator.navigate("library") },
                            calendar = { navigator.navigate("calendar") },
                            review = { navigator.navigate("review") },
                            openExam = { navigator.navigate("exam_hub") { launchSingleTop = true } },
                            openAdaptivePlan = { navigator.navigate("adaptive_plan/0") { launchSingleTop = true } },
                            openPlacement = { navigator.navigate("placement") { launchSingleTop = true } },
                            openPhotoLookup = { navigator.navigate("photo_lookup") { launchSingleTop = true } },
                            onBulkImport = { entries, group ->
                                vm.importNotebookWords(entries, source = "批量导入") { ids ->
                                    if (!group.isNullOrBlank()) {
                                        ids.forEach { id -> library.addWordGroupTag(id, state.level, group) }
                                    }
                                }
                            },
                            speech = speech,
                            setRandomOrderEnabled = vm::setRandomOrderEnabled,
                            resetRandomPool = vm::resetRandomPool,
                            resetAllRandomPools = vm::resetAllRandomPools,
                            updateState = updateState,
                            onCheckUpdate = updateVm::checkManually,
                            onToggleAutoCheckUpdate = updateVm::setAutoCheckEnabled
                        )
                    }
                }
            }
        }
    }
    if (!state.loading && state.error == null && showTutorial) {
        OnboardingGuideOverlay(onFinish = vm::completeTutorial)
    }
    if (updateState.promptRelease != null) {
        AppUpdateDialog(
            state = updateState,
            preferredBrowserUrl = updateVm::preferredBrowserUrl,
            onStartDownload = updateVm::startDownload,
            onCancelDownload = updateVm::cancelDownload,
            onRetryInstall = updateVm::retryInstallAfterPermission,
            onSkipVersion = updateVm::skipCurrentPromptVersion,
            onDismiss = updateVm::dismissDialog,
        )
    }
    }
}
}
