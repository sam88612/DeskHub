package com.deskhub.app.camera

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Rotate90DegreesCw
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CamMonitorScreen(
    uiState: CamUiState,
    hostRuntime: CameraHostRuntimeState,
    onBack: () -> Unit,
    onSignInGoogle: () -> Unit,
    onSignOut: () -> Unit,
    onSelectRole: (CamDeviceRole) -> Unit,
    onUpdateDeviceName: (String) -> Unit,
    onStartCameraHost: () -> Unit,
    onStopCameraHost: () -> Unit,
    onLocalTakePhoto: () -> Unit,
    onLocalToggleRecord: () -> Unit,
    onLocalSwitchCamera: () -> Unit,
    onLocalToggleTorch: () -> Unit,
    onViewerVisibleChanged: (Boolean) -> Unit,
    onRefreshDevices: () -> Unit,
    onSelectDevice: (String) -> Unit,
    onSendRemoteCommand: (String, String) -> Unit,
    onSaveCapture: (CloudMediaCapture) -> Unit,
    onDeleteCapture: (String) -> Unit,
    onDeleteDevice: (String) -> Unit,
    onOpenWebViewer: () -> Unit,
    onCopyWebViewerUrl: () -> Unit,
    onClearToast: () -> Unit,
    onRotateViewerPreview: () -> Unit = {}
) {
    DisposableEffect(uiState.role, uiState.session.isSignedIn) {
        onViewerVisibleChanged(true)
        onDispose { onViewerVisibleChanged(false) }
    }

    LaunchedEffect(uiState.toastMessage) {
        if (uiState.toastMessage != null) {
            delay(3200L)
            onClearToast()
        }
    }

    val scroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF080A0F))
            .safeDrawingPadding()
            .verticalScroll(scroll)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Top Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回時鐘",
                        tint = Color.White
                    )
                }
                Column {
                    Text(
                        text = "DeskHub Cam 監視器",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "同 Google 帳號安全綁定 · 各帳號資料完全隔離",
                        color = Color(0xFF93A1B8),
                        fontSize = 12.sp
                    )
                }
            }
        }

        // Toast / Error Banner
        uiState.toastMessage?.let { msg ->
            CamBanner(text = msg, isError = false)
        }
        uiState.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
            CamBanner(text = err, isError = true)
        }
        hostRuntime.lastError.takeIf { it.isNotBlank() && uiState.role == CamDeviceRole.CAMERA }?.let { err ->
            CamBanner(text = err, isError = true)
        }

        // Google Account Binding Card
        CamCard {
            if (!uiState.session.isSignedIn) {
                Text(
                    text = "步驟 1：登入 Google 帳號綁定裝置",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "在舊手機與新手機登入同一個 Google 帳號，即可跨網路連線查看鏡頭並遠端拍照、錄影。",
                    color = Color(0xFF93A1B8),
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onSignInGoogle,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                ) {
                    Text("使用 Google 帳號登入", fontWeight = FontWeight.SemiBold)
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "已綁定 Google 帳號",
                            color = Color(0xFF34D399),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = uiState.session.email.ifBlank { uiState.session.displayName.ifBlank { uiState.session.uid } },
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(onClick = onSignOut) {
                        Text("登出", color = Color(0xFFFDA4AF), fontSize = 12.sp)
                    }
                }
            }
        }

        if (uiState.session.isSignedIn) {
            // Role Switcher
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF121620))
                    .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(14.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                RoleTabButton(
                    selected = uiState.role == CamDeviceRole.CAMERA,
                    icon = Icons.Rounded.Videocam,
                    label = "舊手機（當鏡頭）",
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectRole(CamDeviceRole.CAMERA) }
                )
                RoleTabButton(
                    selected = uiState.role == CamDeviceRole.VIEWER,
                    icon = Icons.Rounded.PhoneAndroid,
                    label = "新手機（看畫面）",
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectRole(CamDeviceRole.VIEWER) }
                )
            }

            if (uiState.role == CamDeviceRole.CAMERA) {
                CameraHostPanel(
                    deviceName = uiState.deviceName,
                    runtime = hostRuntime,
                    onUpdateDeviceName = onUpdateDeviceName,
                    onStart = onStartCameraHost,
                    onStop = onStopCameraHost,
                    onTakePhoto = onLocalTakePhoto,
                    onToggleRecord = onLocalToggleRecord,
                    onSwitchCamera = onLocalSwitchCamera,
                    onToggleTorch = onLocalToggleTorch,
                    onBackToClock = onBack,
                    onOpenWebViewer = onOpenWebViewer,
                    onCopyWebViewerUrl = onCopyWebViewerUrl
                )
            } else {
                RemoteViewerPanel(
                    uiState = uiState,
                    onRefreshDevices = onRefreshDevices,
                    onSelectDevice = onSelectDevice,
                    onSendCommand = onSendRemoteCommand,
                    onSaveCapture = onSaveCapture,
                    onDeleteCapture = onDeleteCapture,
                    onDeleteDevice = onDeleteDevice,
                    onOpenWebViewer = onOpenWebViewer,
                    onRotateViewerPreview = onRotateViewerPreview
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun CameraHostPanel(
    deviceName: String,
    runtime: CameraHostRuntimeState,
    onUpdateDeviceName: (String) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onTakePhoto: () -> Unit,
    onToggleRecord: () -> Unit,
    onSwitchCamera: () -> Unit,
    onToggleTorch: () -> Unit,
    onBackToClock: () -> Unit,
    onOpenWebViewer: () -> Unit,
    onCopyWebViewerUrl: () -> Unit
) {
    var nameInput by remember(deviceName) { mutableStateOf(deviceName) }

    CamCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "舊手機監視器控制",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
            StatusBadge(
                text = when {
                    runtime.isRecording -> "REC ${formatDuration(runtime.recordingDurationSec)}"
                    runtime.viewerWatching -> "● 遠端觀看中"
                    runtime.running -> "● 線上待命"
                    else -> "未啟動"
                },
                bg = when {
                    runtime.isRecording -> Color(0x44F43F5E)
                    runtime.running -> Color(0x3334D399)
                    else -> Color(0x3394A3B8)
                },
                fg = when {
                    runtime.isRecording -> Color(0xFFFDA4AF)
                    runtime.running -> Color(0xFF34D399)
                    else -> Color(0xFF94A3B8)
                }
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = nameInput,
            onValueChange = {
                nameInput = it.take(80)
                onUpdateDeviceName(nameInput)
            },
            label = { Text("此鏡頭名稱（例如：客廳舊手機）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedBorderColor = Color(0xFF38BDF8),
                unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                focusedLabelColor = Color(0xFF38BDF8),
                unfocusedLabelColor = Color(0xFF93A1B8)
            )
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Local Camera Preview Box
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF04060A))
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            val previewBmp = remember(runtime.latestLocalPreviewJpeg) {
                runtime.latestLocalPreviewJpeg?.let {
                    runCatching { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull()
                }
            }
            if (previewBmp != null && runtime.running) {
                Image(
                    bitmap = previewBmp,
                    contentDescription = "本機鏡頭預覽",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = if (runtime.running) "鏡頭暖機中..." else "按下下方「啟動監視器待命」即可開始",
                    color = Color(0xFF93A1B8),
                    fontSize = 13.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = runtime.lastStatusMessage,
            color = Color(0xFFBAE6FD),
            fontSize = 12.sp
        )

        Spacer(modifier = Modifier.height(12.dp))

        if (!runtime.running) {
            Button(
                onClick = onStart,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
            ) {
                Icon(Icons.Rounded.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("啟動監視器待命", fontWeight = FontWeight.Bold)
            }
        } else {
            Button(
                onClick = onStop,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE11D48))
            ) {
                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("停止監視器", fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onTakePhoto,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("拍照", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onToggleRecord,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        if (runtime.isRecording) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord,
                        contentDescription = null,
                        tint = Color(0xFFFB7185),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (runtime.isRecording) "停錄" else "錄影", fontSize = 12.sp)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onSwitchCamera,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Cameraswitch, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (runtime.lensFacing == "front") "目前前鏡" else "目前後鏡", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onToggleTorch,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        if (runtime.torchOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (runtime.torchOn) "關手電筒" else "開手電筒", fontSize = 12.sp)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Button(
                onClick = onBackToClock,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B))
            ) {
                Text("返回桌面時鐘（背景維持監視器運作）", color = Color(0xFF38BDF8), fontSize = 13.sp)
            }
        }
    }

    // Companion Web URL info card
    CamCard {
        Text(
            text = "新手機／電腦網頁版遙控台",
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "新手機除了安裝 DeskHub Cam 切換到「新手機（看畫面）」外，也可以直接用瀏覽器（支援 iPhone / Android / 電腦）開啟專屬網址登入同一個 Google 帳號觀看。",
            color = Color(0xFF93A1B8),
            fontSize = 12.sp,
            lineHeight = 18.sp
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onCopyWebViewerUrl,
                modifier = Modifier.weight(1f)
            ) {
                Text("複製遙控網址", fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = onOpenWebViewer,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("開啟網頁台", fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun RemoteViewerPanel(
    uiState: CamUiState,
    onRefreshDevices: () -> Unit,
    onSelectDevice: (String) -> Unit,
    onSendCommand: (String, String) -> Unit,
    onSaveCapture: (CloudMediaCapture) -> Unit,
    onDeleteCapture: (String) -> Unit,
    onDeleteDevice: (String) -> Unit,
    onOpenWebViewer: () -> Unit,
    onRotateViewerPreview: () -> Unit
) {
    val selected = uiState.devices.firstOrNull { it.deviceId == uiState.selectedDeviceId }
    val selectedOnline = selected?.isEffectivelyOnline() == true

    // Device List Card
    CamCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "名下監視器鏡頭（${uiState.devices.size}）",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
            IconButton(onClick = onRefreshDevices) {
                Icon(Icons.Rounded.Refresh, contentDescription = "重新整理", tint = Color(0xFF38BDF8))
            }
        }

        if (uiState.devices.isEmpty()) {
            Text(
                text = "尚未偵測到舊手機鏡頭。請在舊手機開啟 DeskHub Cam，登入同一個 Google 帳號並按下「啟動監視器待命」。",
                color = Color(0xFF93A1B8),
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                uiState.devices.forEach { dev ->
                    val online = dev.isEffectivelyOnline()
                    val isSel = dev.deviceId == uiState.selectedDeviceId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSel) Color(0xFF1A2842) else Color(0xFF181E2C))
                            .border(
                                1.dp,
                                if (isSel) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.08f),
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { onSelectDevice(dev.deviceId) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = dev.name,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "${if (dev.lensFacing == "front") "前鏡頭" else "後鏡頭"} · 電量 ${if (dev.batteryPercent >= 0) "${dev.batteryPercent}%" else "--"} · ${"%.1f".format(dev.batteryTempC)}°C",
                                color = Color(0xFF93A1B8),
                                fontSize = 12.sp
                            )
                        }
                        StatusBadge(
                            text = when {
                                dev.isRecording -> "REC ${formatDuration(dev.recordingDurationSec)}"
                                online -> "● 線上"
                                else -> "離線"
                            },
                            bg = when {
                                dev.isRecording -> Color(0x44F43F5E)
                                online -> Color(0x3334D399)
                                else -> Color(0x3394A3B8)
                            },
                            fg = when {
                                dev.isRecording -> Color(0xFFFDA4AF)
                                online -> Color(0xFF34D399)
                                else -> Color(0xFF94A3B8)
                            }
                        )
                    }
                }
            }
        }
    }

    // Live Stream & Remote Controls
    if (selected != null) {
        CamCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "即時畫面 · ${selected.name}",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onRotateViewerPreview) {
                    Icon(Icons.Rounded.Rotate90DegreesCw, contentDescription = "旋轉畫面", tint = Color(0xFF38BDF8))
                }
                IconButton(onClick = { onDeleteDevice(selected.deviceId) }) {
                    Icon(Icons.Rounded.Delete, contentDescription = "移除裝置", tint = Color(0xFFFDA4AF))
                }
            }

            val frameBmp = remember(uiState.remoteFrameSeq) {
                uiState.remoteFrameJpeg?.let { bytes ->
                    runCatching {
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    }.getOrNull()
                }
            }
            val stageAspect = remember(frameBmp?.width, frameBmp?.height, uiState.viewerRotationDegrees) {
                if (frameBmp != null && frameBmp.width > 0 && frameBmp.height > 0) {
                    val rotated = uiState.viewerRotationDegrees % 180 != 0
                    val w = if (rotated) frameBmp.height.toFloat() else frameBmp.width.toFloat()
                    val h = if (rotated) frameBmp.width.toFloat() else frameBmp.height.toFloat()
                    (w / h).coerceIn(0.75f, 1.85f)
                } else {
                    4f / 3f
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(stageAspect)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF030508))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (frameBmp != null) {
                    Image(
                        bitmap = frameBmp,
                        contentDescription = "遠端即時畫面",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(rotationZ = uiState.viewerRotationDegrees.toFloat())
                    )
                } else {
                    Text(
                        text = if (selectedOnline) "正在喚醒舊手機鏡頭串流（1–2 秒）..." else "此舊手機目前離線",
                        color = Color(0xFF93A1B8),
                        fontSize = 13.sp
                    )
                }

                // HUD overlay
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusBadge(
                        text = when {
                            selected.isRecording -> "● REC ${formatDuration(selected.recordingDurationSec)}"
                            selectedOnline -> "● LIVE"
                            else -> "離線"
                        },
                        bg = Color(0xBB080A0F),
                        fg = if (selected.isRecording) Color(0xFFFB7185) else if (selectedOnline) Color(0xFF34D399) else Color(0xFF94A3B8)
                    )
                    if (selectedOnline) {
                        StatusBadge(
                            text = when (uiState.transportMode) {
                                StreamTransportMode.LAN_DIRECT -> "區網直連 · 極速"
                                StreamTransportMode.CLOUD_TURBO -> "雲端跨網 · 高速"
                                StreamTransportMode.CONNECTING -> "連線中..."
                            },
                            bg = Color(0xBB080A0F),
                            fg = if (uiState.transportMode == StreamTransportMode.LAN_DIRECT) Color(0xFF34D399) else Color(0xFF38BDF8)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Remote Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onSendCommand("TAKE_PHOTO", "遠端拍照") },
                    enabled = selectedOnline && !uiState.isSendingCommand,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                ) {
                    Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("遠端拍照", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = {
                        if (selected.isRecording) {
                            onSendCommand("STOP_RECORD", "停止錄影")
                        } else {
                            onSendCommand("START_RECORD", "開始錄影")
                        }
                    },
                    enabled = selectedOnline && !uiState.isSendingCommand,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (selected.isRecording) Color(0xFFE11D48) else Color(0xFF7F1D1D)
                    )
                ) {
                    Icon(
                        if (selected.isRecording) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        if (selected.isRecording) "停止錄影" else "開始錄影",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onSendCommand("SWITCH_CAMERA", "切換前後鏡頭") },
                    enabled = selectedOnline && !uiState.isSendingCommand,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Cameraswitch, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("切換鏡頭", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = { onSendCommand("TOGGLE_TORCH", "開關手電筒") },
                    enabled = selectedOnline && !uiState.isSendingCommand,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        if (selected.torchOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (selected.torchOn) "關手電筒" else "開手電筒", fontSize = 12.sp)
                }
            }
        }

        // Captures Strip
        CamCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "遠端拍照與錄影紀錄（${uiState.captures.size}）",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                OutlinedButton(onClick = onOpenWebViewer) {
                    Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("網頁版", fontSize = 11.sp)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (uiState.captures.isEmpty()) {
                Text(
                    text = "尚無紀錄。按下「遠端拍照」後，照片預覽會立刻出現在這裡並可一鍵存到新手機相簿。",
                    color = Color(0xFF93A1B8),
                    fontSize = 12.sp
                )
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(uiState.captures, key = { it.captureId }) { cap ->
                        CaptureThumbnailCard(
                            capture = cap,
                            onSave = { onSaveCapture(cap) },
                            onDelete = { onDeleteCapture(cap.captureId) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CaptureThumbnailCard(
    capture: CloudMediaCapture,
    onSave: () -> Unit,
    onDelete: () -> Unit
) {
    val bmp = remember(capture.captureId, capture.thumbnailBase64) {
        capture.thumbnailBase64?.let { b64 ->
            runCatching {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        }
    }
    val timeText = remember(capture.createdAtMs) {
        if (capture.createdAtMs > 0L) {
            SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(capture.createdAtMs))
        } else {
            "--:--"
        }
    }

    Column(
        modifier = Modifier
            .width(168.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF181E2C))
            .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(12.dp))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(112.dp)
                .background(Color(0xFF05070B)),
            contentAlignment = Alignment.Center
        ) {
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = "遠端照片",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Rounded.Videocam,
                        contentDescription = null,
                        tint = Color(0xFFFB7185),
                        modifier = Modifier.size(28.dp)
                    )
                    Text(
                        text = "錄影 ${formatDuration(capture.durationSec)}",
                        color = Color(0xFFFDA4AF),
                        fontSize = 12.sp
                    )
                }
            }
        }
        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "${if (capture.type == "photo") "照片" else "錄影"} · $timeText",
                color = Color(0xFFCBD5E1),
                fontSize = 11.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (capture.thumbnailBase64 != null) {
                    OutlinedButton(
                        onClick = onSave,
                        modifier = Modifier.weight(1f),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(2.dp))
                        Text("存檔", fontSize = 11.sp)
                    }
                }
                OutlinedButton(
                    onClick = onDelete,
                    modifier = Modifier.weight(1f),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text("刪除", fontSize = 11.sp, color = Color(0xFFFDA4AF))
                }
            }
        }
    }
}

@Composable
private fun RoleTabButton(
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) Color(0xFF0284C7) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) Color.White else Color(0xFF93A1B8),
            modifier = Modifier.size(17.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            color = if (selected) Color.White else Color(0xFF93A1B8),
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CamCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF121620))
            .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(16.dp))
            .padding(16.dp),
        content = content
    )
}

@Composable
private fun CamBanner(text: String, isError: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isError) Color(0x33F43F5E) else Color(0x2E0EA5E9))
            .border(
                1.dp,
                if (isError) Color(0x80F43F5E) else Color(0x6638BDF8),
                RoundedCornerShape(12.dp)
            )
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = text,
            color = if (isError) Color(0xFFFECDD3) else Color(0xFFBAE6FD),
            fontSize = 13.sp
        )
    }
}

@Composable
private fun StatusBadge(text: String, bg: Color, fg: Color) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(text = text, color = fg, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

private fun formatDuration(sec: Int): String {
    val s = sec.coerceAtLeast(0)
    return "%02d:%02d".format(s / 60, s % 60)
}
