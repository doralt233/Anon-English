package com.anonenglish.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.anonenglish.app.ui.components.withFeedback
import com.anonenglish.app.ui.theme.*
import com.anonenglish.app.updater.*
import java.util.Locale

private val updateOkBg: Color @Composable get() = SuccessBg
private val updateOkInk: Color @Composable get() = SuccessInk
private val updateWarnBg: Color @Composable get() = WarningBg
private val updateWarnInk: Color @Composable get() = WarningInk
private val updateErrBg: Color @Composable get() = DangerBg
private val updateErrInk: Color @Composable get() = DangerInk

internal fun openExternalUrl(context: Context, url: String) {
    if (url.isBlank()) return
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) String.format(Locale.ROOT, "%.1f MB", mb)
    else String.format(Locale.ROOT, "%.0f KB", bytes / 1024.0)
}

@Composable
fun AppUpdateDialog(
    state: UpdateUiState,
    preferredBrowserUrl: (ReleaseInfo) -> String,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onRetryInstall: () -> Unit,
    onSkipVersion: () -> Unit,
    onDismiss: () -> Unit,
) {
    val release = state.promptRelease ?: return
    val context = LocalContext.current
    val dl = state.downloadState
    val isDownloading = dl is UpdateDownloadState.Running

    Dialog(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !isDownloading,
            dismissOnClickOutside = !isDownloading,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .widthIn(max = 460.dp)
                .testTag("appUpdateDialog"),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "发现新版本",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "${state.currentVersion} → ${release.version}",
                        Modifier
                            .background(SoftAccent, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        color = AccentColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }

                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val metaParts = buildList {
                        release.publishedAt?.take(10)?.takeIf { it.isNotBlank() }?.let { add("发布于 $it") }
                        release.apkSizeBytes?.let { add("约 ${formatBytes(it)}") }
                    }
                    if (metaParts.isNotEmpty()) {
                        Text(metaParts.joinToString(" · "), color = Muted, fontSize = 12.sp)
                    }
                    if (state.promptWasSkipped) {
                        Text(
                            "此前已跳过",
                            Modifier
                                .background(Track, CircleShape)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                            color = Muted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }

                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp, max = 210.dp)
                        .background(CardSubtle, RoundedCornerShape(14.dp))
                        .padding(12.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        release.body,
                        fontSize = 13.5.sp,
                        lineHeight = 21.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                when (dl) {
                    is UpdateDownloadState.Running -> {
                        val stageLabel = when (dl.stage) {
                            DownloadStage.CONNECTING -> "正在连接线路"
                            DownloadStage.DOWNLOADING -> "正在下载安装包"
                            DownloadStage.VERIFYING -> "正在校验 SHA-256"
                        }
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .background(SoftAccent.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(stageLabel, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = AccentColor)
                                val progressText = when {
                                    dl.stage == DownloadStage.VERIFYING -> "99%"
                                    dl.progress >= 0 -> "${dl.progress}%"
                                    else -> formatBytes(dl.downloadedBytes)
                                }
                                Text(progressText, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = AccentColor)
                            }
                            if (dl.progress >= 0 && dl.stage != DownloadStage.CONNECTING) {
                                LinearProgressIndicator(
                                    progress = { (dl.progress / 100f).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(6.dp),
                                )
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(6.dp))
                            }
                            val sizeLine = if (dl.totalBytes > 0) {
                                "${formatBytes(dl.downloadedBytes)} / ${formatBytes(dl.totalBytes)}"
                            } else if (dl.downloadedBytes > 0) {
                                "已下载 ${formatBytes(dl.downloadedBytes)}"
                            } else {
                                "等待响应…"
                            }
                            Text(
                                "${dl.sourceLabel} · 线路 ${dl.attempt}/${dl.totalAttempts} · $sizeLine",
                                color = Muted,
                                fontSize = 11.5.sp,
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            OutlinedButton(
                                onClick = withFeedback(onCancelDownload),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("cancelUpdateDownload"),
                            ) { Text("取消下载") }
                        }
                    }

                    is UpdateDownloadState.PermissionRequired -> {
                        Text(
                            "安装包已下载${if (dl.verifiedSha256) "并通过 SHA-256 校验" else ""}。请在系统设置开启「允许安装未知应用」，返回后直接点击下方按钮安装，无需重新下载。",
                            Modifier
                                .fillMaxWidth()
                                .background(updateWarnBg, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            color = updateWarnInk,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                        )
                        Button(
                            onClick = withFeedback(onRetryInstall),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().testTag("installAfterPermission"),
                        ) { Text("已开启权限，立即安装", fontWeight = FontWeight.Bold) }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = withFeedback(onDismiss)) { Text("稍后再说") }
                        }
                    }

                    is UpdateDownloadState.ReadyToInstall -> {
                        Text(
                            if (dl.verifiedSha256) "已通过 SHA-256 完整性校验，正在调起系统安装器。"
                            else "安装包已下载完成，正在调起系统安装器。",
                            Modifier
                                .fillMaxWidth()
                                .background(updateOkBg, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            color = updateOkInk,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = withFeedback(onDismiss),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f),
                            ) { Text("关闭") }
                            Button(
                                onClick = withFeedback(onRetryInstall),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f),
                            ) { Text("重新调起安装", fontWeight = FontWeight.Bold) }
                        }
                    }

                    is UpdateDownloadState.Failed -> {
                        Text(
                            dl.message,
                            Modifier
                                .fillMaxWidth()
                                .background(updateErrBg, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            color = updateErrInk,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                        )
                        Button(
                            onClick = withFeedback(onStartDownload),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("重试应用内下载", fontWeight = FontWeight.Bold) }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = withFeedback {
                                    openExternalUrl(context, dl.fallbackUrl ?: preferredBrowserUrl(release))
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f),
                            ) { Text("浏览器下载", fontSize = 13.sp) }
                            TextButton(onClick = withFeedback(onDismiss)) { Text("关闭") }
                        }
                    }

                    UpdateDownloadState.Idle -> {
                        if (!release.apkUrl.isNullOrBlank()) {
                            Button(
                                onClick = withFeedback(onStartDownload),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().testTag("startUpdateDownload"),
                            ) { Text("立即下载并安装", fontWeight = FontWeight.Bold) }
                        } else {
                            Button(
                                onClick = withFeedback { openExternalUrl(context, release.htmlUrl) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("前往 GitHub 发布页下载", fontWeight = FontWeight.Bold) }
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = withFeedback(onSkipVersion),
                                modifier = Modifier.testTag("skipUpdateVersion"),
                            ) { Text("跳过此版本", color = Muted, fontSize = 13.sp) }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = withFeedback { openExternalUrl(context, release.htmlUrl) }) {
                                    Text("发布页", fontSize = 13.sp)
                                }
                                TextButton(onClick = withFeedback(onDismiss)) {
                                    Text("稍后再说", fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
