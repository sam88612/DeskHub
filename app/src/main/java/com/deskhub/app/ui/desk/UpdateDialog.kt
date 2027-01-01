package com.deskhub.app.ui.desk

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.deskhub.app.BuildConfig
import com.deskhub.app.UpdateUiState
import com.deskhub.app.ui.theme.DeskColors

/**
 * Automatic startup update prompt dialog: shows version comparison, changelog / release notes,
 * live download progress, and one-tap download & install.
 */
@Composable
fun UpdateAvailableDialog(
    updateUi: UpdateUiState,
    onDownloadAndInstall: () -> Unit,
    onRetryInstall: () -> Unit,
    onOpenPermissionSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val release = updateUi.release ?: return

    Dialog(
        onDismissRequest = { if (!updateUi.isDownloading) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !updateUi.isDownloading,
            dismissOnClickOutside = !updateUi.isDownloading,
            usePlatformDefaultWidth = false
        )
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 24.dp, vertical = 16.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF131926))
                .border(1.dp, DeskColors.AccentBlue.copy(alpha = 0.45f), RoundedCornerShape(24.dp))
                .padding(20.dp)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF1B3354)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = DeskColors.AccentBlue,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column {
                    Text(
                        text = "發現 DeskHub 新版本 ${release.tagName}",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = DeskColors.TextPrimary
                    )
                    val sizeMb = if (release.apkSizeBytes > 0) {
                        " · ${"%.1f".format(release.apkSizeBytes / (1024f * 1024f))} MB"
                    } else ""
                    Text(
                        text = "目前版本 v${BuildConfig.VERSION_NAME} → 最新 ${release.tagName}$sizeMb",
                        fontSize = 12.sp,
                        color = DeskColors.TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Release Notes Box
            Text(
                text = "本次更新內容",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = DeskColors.AccentTeal
            )
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp, max = 180.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF0A0F18))
                    .border(1.dp, DeskColors.DividerSubtle, RoundedCornerShape(14.dp))
                    .padding(12.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = release.releaseNotes.ifBlank { "包含最新介面優化與功能更新，建議立即升級體驗。" },
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = DeskColors.TextPrimary
                )
            }

            // Download progress or status message
            if (updateUi.isDownloading) {
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("正在下載更新檔...", fontSize = 12.sp, color = DeskColors.TextSecondary)
                    Text("${updateUi.downloadProgress}%", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = DeskColors.SafeGreen)
                }
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { updateUi.downloadProgress / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = DeskColors.SafeGreen,
                    trackColor = DeskColors.DividerSubtle
                )
            } else if (!updateUi.statusMessage.isNullOrBlank() && (updateUi.needsInstallPermission || updateUi.downloadedApk != null)) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = updateUi.statusMessage,
                    fontSize = 12.sp,
                    color = DeskColors.WarnAmber,
                    lineHeight = 17.sp
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!updateUi.isDownloading) {
                    OutlinedButton(onClick = onDismiss) {
                        Text("稍後再說", color = DeskColors.TextSecondary)
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                }

                when {
                    updateUi.needsInstallPermission -> {
                        Button(
                            onClick = onOpenPermissionSettings,
                            colors = ButtonDefaults.buttonColors(containerColor = DeskColors.WarnAmber)
                        ) {
                            Text("允許安裝未知應用", color = Color(0xFF1F1200), fontWeight = FontWeight.Bold)
                        }
                    }
                    updateUi.downloadedApk != null && !updateUi.isDownloading -> {
                        Button(
                            onClick = onRetryInstall,
                            colors = ButtonDefaults.buttonColors(containerColor = DeskColors.SafeGreen)
                        ) {
                            Text("立即安裝 APK", color = Color(0xFF041A07), fontWeight = FontWeight.Bold)
                        }
                    }
                    else -> {
                        Button(
                            onClick = onDownloadAndInstall,
                            enabled = !updateUi.isDownloading,
                            colors = ButtonDefaults.buttonColors(containerColor = DeskColors.SafeGreen)
                        ) {
                            Text(
                                text = if (updateUi.isDownloading) "下載中 ${updateUi.downloadProgress}%" else "立即下載並安裝",
                                color = Color(0xFF041A07),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
