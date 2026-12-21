package com.anonenglish.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anonenglish.app.data.WordRootFamily
import com.anonenglish.app.data.wordRootFamilies
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import com.anonenglish.app.viewmodel.StudyState

@Composable
fun RootsScreen(
    state: StudyState,
    speak: (String) -> Unit,
    bookmarkWord: (Long) -> Unit,
    back: () -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    var expandedId by rememberSaveable { mutableStateOf(wordRootFamilies.first().id) }
    val wordLookup = remember(state.words) {
        state.words.associateBy { it.word.english.lowercase() }
    }
    val filtered = remember(query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) wordRootFamilies
        else wordRootFamilies.filter { fam ->
            fam.root.lowercase().contains(q) ||
                fam.coreMeaning.contains(q) ||
                fam.derivatives.any { it.word.lowercase().contains(q) || it.meaning.contains(q) }
        }
    }

    Column(
        Modifier.fillMaxSize().navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = withFeedback(back)) { Text("返回") }
            Subheading("词根词缀与同根词 · ${wordRootFamilies.size} 组", Modifier.weight(1f))
        }

        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 16.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(40) },
                placeholder = { Text("搜索词根、派生词或中文含义，如 spect / 搬运", color = Muted, fontSize = 13.sp) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("rootsSearch")
            )
            Text(
                "每组严格区分可查证词源与助记联想，离线可用。点击派生词可发音或加入${state.level.title}生词本。",
                color = Muted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier.padding(top = 6.dp, bottom = 8.dp)
            )
        }

        LazyColumn(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().weight(1f).testTag("rootsList"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(filtered, key = { it.id }, contentType = { if (expandedId == it.id) "open" else "closed" }) { family ->
                val expanded = expandedId == family.id
                RootFamilyCard(
                    family = family,
                    expanded = expanded,
                    onToggle = { expandedId = if (expanded) "" else family.id },
                    wordLookup = wordLookup,
                    speak = speak,
                    bookmarkWord = bookmarkWord
                )
            }
        }
    }
}

@Composable
private fun RootFamilyCard(
    family: WordRootFamily,
    expanded: Boolean,
    onToggle: () -> Unit,
    wordLookup: Map<String, com.anonenglish.app.data.local.WordStatus>,
    speak: (String) -> Unit,
    bookmarkWord: (Long) -> Unit
) {
    Surface(
        onClick = withFeedback(onToggle),
        shape = RoundedCornerShape(18.dp),
        color = Color.White,
        border = BorderStroke(1.dp, if (expanded) AccentColor.copy(alpha = 0.45f) else Line),
        modifier = Modifier.fillMaxWidth().testTag("rootCard_${family.id}")
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    family.root,
                    Modifier.background(SoftAccent, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
                    color = AccentColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(family.coreMeaning, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(
                        family.derivatives.joinToString(" · ") { it.word },
                        color = Muted,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }
                Text(if (expanded) "收起" else "展开", color = AccentColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }

            if (expanded) {
                HorizontalDivider(color = Line)
                Text("可查证词源", color = AccentColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(family.etymology, fontSize = 13.5.sp, lineHeight = 20.sp)
                Text(family.source, color = Muted, fontSize = 11.sp)

                HorizontalDivider(color = Line)
                Text("同根派生词与词性变化", color = AccentColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                family.derivatives.forEach { d ->
                    val matched = wordLookup[d.word.lowercase()]
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(Color(0xFFFAF9FB), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(d.word, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text(d.pos, color = AccentColor, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                            Text(d.breakdown, color = Muted, fontSize = 12.sp)
                            Text(d.meaning, fontSize = 13.sp, lineHeight = 19.sp)
                        }
                        IconButton(onClick = withFeedback { speak(d.word) }, modifier = Modifier.size(36.dp)) {
                            Icon(Glyphs.Sound, "朗读 ${d.word}", Modifier.size(18.dp), tint = AccentColor)
                        }
                        if (matched != null) {
                            TextButton(
                                enabled = !matched.inNotebook,
                                onClick = withFeedback { bookmarkWord(matched.word.id) },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                modifier = Modifier.heightIn(min = 30.dp)
                            ) {
                                Text(if (matched.inNotebook) "已在生词本" else "+ 生词本", fontSize = 11.sp)
                            }
                        }
                    }
                }

                Text("高频搭配", color = AccentColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                family.collocations.forEach { col ->
                    Text("• $col", fontSize = 13.sp, lineHeight = 19.sp)
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SoftAccent.copy(alpha = 0.35f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        family.mnemonicNote,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 12.5.sp,
                        lineHeight = 19.sp,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }
    }
}
