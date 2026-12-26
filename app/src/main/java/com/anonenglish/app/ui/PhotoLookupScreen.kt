package com.anonenglish.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anonenglish.app.data.remote.ChatWritingApi
import com.anonenglish.app.data.remote.WritingFailure
import com.anonenglish.app.model.*
import com.anonenglish.app.ui.components.*
import com.anonenglish.app.ui.theme.*
import com.anonenglish.app.viewmodel.StudyState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

@Composable
fun PhotoLookupScreen(
    state: StudyState,
    aiConfig: AiConfig,
    onImportWords: (List<Pair<String, String>>) -> Unit,
    openAiSettings: () -> Unit,
    back: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var consentUpload by remember(aiConfig.baseUrl, aiConfig.model) { mutableStateOf(false) }
    var recognizing by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var extractedText by remember { mutableStateOf("") }
    var selectedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var importedDone by remember { mutableStateOf(false) }

    val preview = remember(extractedText, state.words) {
        parseVocabImport(extractedText, state.words)
    }
    LaunchedEffect(preview.candidates) {
        selectedKeys = preview.candidates
            .filter { it.status == ImportMatchStatus.IN_CATALOG }
            .map { it.normalizedEnglish }
            .toSet()
        importedDone = false
    }

    var decodeJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        decodeJob?.cancel()
        consentUpload = false
        previewBitmap = null
        extractedText = ""
        selectedKeys = emptySet()
        importedDone = false
        pickedUri = uri
        statusMessage = null
        decodeJob = scope.launch {
            val bmp = withContext(Dispatchers.IO) {
                runCatching {
                    val maxSide = 1024
                    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    val resolver = context.contentResolver
                    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                    val side = maxOf(options.outWidth, options.outHeight)
                    if (side <= 0) return@runCatching null
                    while (side / options.inSampleSize >= 2 * maxSide) options.inSampleSize *= 2
                    options.inJustDecodeBounds = false
                    resolver.openInputStream(uri)?.use { stream ->
                        val raw = BitmapFactory.decodeStream(stream, null, options) ?: return@use null
                        val scale = minOf(1f, maxSide.toFloat() / maxOf(raw.width, raw.height).coerceAtLeast(1))
                        if (scale < 1f) {
                            Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt().coerceAtLeast(1), (raw.height * scale).toInt().coerceAtLeast(1), true)
                        } else raw
                    }
                }.getOrNull()
            }
            previewBitmap = bmp
            if (bmp == null) statusMessage = "无法读取所选图片，请换一张常见 JPG/PNG 图片重试。"
        }
    }

    StudyPage("选图取词", back) {
        Panel {
            Subheading("从图片中提取英语生词")
            Spacer(Modifier.height(4.dp))
            Text(
                "通过系统相册选图（无需申请敏感存储或相机权限）。你可以直接粘贴系统识图文本，或在明确勾选同意后通过自己配置的在线多模态 AI 识别图中英文词。识别结果必须手动确认后才会入库。",
                color = Muted,
                fontSize = 12.5.sp,
                lineHeight = 19.sp
            )
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = !recognizing,
                    onClick = withFeedback { imagePicker.launch("image/*") },
                    modifier = Modifier.weight(1f).testTag("pickPhotoButton")
                ) { Text(if (pickedUri == null) "选择本地图片" else "重新选图") }
            }

            previewBitmap?.let { bmp ->
                Spacer(Modifier.height(10.dp))
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "已选图片预览",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(CardSubtle)
                )
                Spacer(Modifier.height(10.dp))
                if (aiConfig.isOnlineReady) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(enabled = !recognizing, checked = consentUpload, onCheckedChange = { consentUpload = it })
                        Text(
                            "我同意将该压缩后的图片发送至我已配置的 AI 接口（${aiConfig.model}）用于识别英文单词",
                            fontSize = 12.sp,
                            color = Muted,
                            lineHeight = 17.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Button(
                        enabled = consentUpload && !recognizing,
                        onClick = withFeedback {
                            consentUpload = false
                            recognizing = true
                            statusMessage = null
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val baos = ByteArrayOutputStream()
                                        check(bmp.compress(Bitmap.CompressFormat.JPEG, 82, baos))
                                        val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                                        ChatWritingApi.from(aiConfig).extractWordsFromImage(b64)
                                    }
                                }
                                recognizing = false
                                result.onSuccess { text ->
                                    extractedText = text
                                    statusMessage = "已从图片识别英文文本，请在下方勾选需要加入生词本的词条。"
                                }.onFailure { err ->
                                    statusMessage = (err as? WritingFailure)?.messageForUser
                                        ?: "识图失败：请确认当前模型支持图片输入，或直接用系统识图复制文字粘贴到下方。"
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("aiVisionExtractButton")
                    ) {
                        if (recognizing) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(if (recognizing) "正在识图提取…" else "AI 识图提取生词")
                    }
                } else {
                    TextButton(onClick = withFeedback(openAiSettings)) {
                        Text("未启用在线多模态 AI？可直接粘贴图片文字，或去配置 AI 模型 →", fontSize = 12.sp)
                    }
                }
            }

            statusMessage?.let { msg ->
                Spacer(Modifier.height(8.dp))
                Text(msg, color = AccentColor, fontSize = 12.5.sp, lineHeight = 18.sp)
            }
        }

        Panel {
            Subheading("离线提取与手动勾选入库")
            Spacer(Modifier.height(4.dp))
            Text("也可直接粘贴从相册/截图中复制的英文句子，自动去重匹配${state.level.title}词库：", color = Muted, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = extractedText,
                onValueChange = { extractedText = it.take(8000) },
                label = { Text("图片中的英文文本或单词") },
                placeholder = { Text("粘贴英文段落或每行一个词，例如：consensus, sustain, promote") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth().testTag("photoLookupTextInput")
            )

            if (preview.candidates.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "识别候选 ${preview.candidates.size} 词 · 已勾选 ${selectedKeys.size} 词",
                    color = AccentColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    preview.candidates.take(40).forEach { c ->
                        val checked = c.normalizedEnglish in selectedKeys
                        val disabled = c.status == ImportMatchStatus.ALREADY_IN_NOTEBOOK
                        Surface(
                            onClick = withFeedback {
                                if (!disabled) {
                                    selectedKeys = if (checked) selectedKeys - c.normalizedEnglish else selectedKeys + c.normalizedEnglish
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (checked) SoftAccent.copy(alpha = 0.4f) else CardSubtle,
                            border = BorderStroke(1.dp, if (checked) AccentColor.copy(alpha = 0.5f) else Line),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = checked,
                                    enabled = !disabled,
                                    onCheckedChange = { on ->
                                        selectedKeys = if (on) selectedKeys + c.normalizedEnglish else selectedKeys - c.normalizedEnglish
                                    }
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(c.displayEnglish, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    Text(c.meaning, color = Muted, fontSize = 12.sp, maxLines = 1)
                                }
                                val badge = when (c.status) {
                                    ImportMatchStatus.IN_CATALOG -> "词库"
                                    ImportMatchStatus.ALREADY_IN_NOTEBOOK -> "已在生词本"
                                    ImportMatchStatus.UNLISTED -> "未收录"
                                }
                                Text(
                                    badge,
                                    Modifier.background(Track, CircleShape).padding(horizontal = 7.dp, vertical = 2.dp),
                                    color = Muted,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (importedDone) {
                    Text("已将勾选词汇加入${state.level.title}生词本！", color = SuccessInk, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                MainAction(
                    label = "确认加入生词本（${selectedKeys.size} 词）",
                    enabled = selectedKeys.isNotEmpty()
                ) {
                    val chosen = preview.candidates
                        .filter { it.normalizedEnglish in selectedKeys }
                        .map { it.displayEnglish to it.meaning }
                    onImportWords(chosen)
                    importedDone = true
                }
            }
        }
    }
}
