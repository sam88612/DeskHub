package com.deskhub.app.ui.desk

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deskhub.app.GeminiUiState
import com.deskhub.app.gemini.VoiceState
import com.deskhub.app.ui.theme.DeskColors

@Composable
fun GeminiOverlay(
    uiState: GeminiUiState,
    voiceState: VoiceState,
    partialTranscript: String,
    onStartListening: () -> Unit,
    onSendText: (String) -> Unit,
    onLaunchSystemGemini: () -> Unit,
    onDismiss: () -> Unit
) {
    var textInput by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xA603060C))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .padding(20.dp)
                .widthIn(max = 620.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(Color(0xF0111827))
                .border(
                    width = 1.5.dp,
                    brush = Brush.linearGradient(
                        listOf(DeskColors.AccentBlue, DeskColors.AccentViolet, DeskColors.AccentTeal)
                    ),
                    shape = RoundedCornerShape(26.dp)
                )
                .clickable(enabled = false) {}
                .padding(20.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = DeskColors.AccentBlue,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Gemini 桌面助手",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = DeskColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    val stateLabel = when (voiceState) {
                        VoiceState.LISTENING_COMMAND -> "正在听你说话..."
                        VoiceState.THINKING -> "思考中..."
                        VoiceState.SPEAKING -> "播报中..."
                        VoiceState.WAKE_STANDBY -> "唤醒词待命中"
                        VoiceState.IDLE -> "就绪"
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFF1E293B))
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    ) {
                        Text(text = stateLabel, fontSize = 11.sp, color = DeskColors.AccentTeal)
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFF1F2A3F))
                            .clickable(onClick = onLaunchSystemGemini)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInNew,
                            contentDescription = null,
                            tint = DeskColors.AccentBlue,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("唤起系统 Gemini", fontSize = 12.sp, color = DeskColors.TextPrimary)
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = DeskColors.TextSecondary)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Transcript / Response Box
            val livePrompt = if (voiceState == VoiceState.LISTENING_COMMAND && partialTranscript.isNotBlank()) {
                partialTranscript
            } else {
                uiState.userText
            }
            if (livePrompt.isNotBlank()) {
                Text(
                    text = "你：$livePrompt",
                    fontSize = 14.sp,
                    color = DeskColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            if (uiState.toolBadges.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    uiState.toolBadges.forEach { badge ->
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x2866BB6A))
                                .border(1.dp, Color(0x5566BB6A), RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = DeskColors.SafeGreen,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(text = badge, fontSize = 12.sp, color = DeskColors.SafeGreen)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            when {
                uiState.isBusy -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(vertical = 10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = DeskColors.AccentBlue
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Gemini 正在处理你的指令...", fontSize = 14.sp, color = DeskColors.TextPrimary)
                    }
                }
                uiState.errorText != null -> {
                    Text(
                        text = uiState.errorText,
                        fontSize = 13.sp,
                        color = DeskColors.WarnAmber,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                }
                uiState.replyText.isNotBlank() -> {
                    Text(
                        text = uiState.replyText,
                        fontSize = 16.sp,
                        lineHeight = 23.sp,
                        color = DeskColors.TextPrimary,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
                else -> {
                    Text(
                        text = "直接说出指令，例如「帮我设明天早上 7 点半闹钟」或「倒计时 5 分钟」。",
                        fontSize = 14.sp,
                        color = DeskColors.TextSecondary,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Quick suggestion chips
            val quickPrompts = listOf(
                "设明天 7:30 起床闹钟",
                "倒计时 5 分钟",
                "切换成电子相簿",
                "查一下电量和温度"
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                quickPrompts.forEach { sample ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFF1A2438))
                            .clickable { onSendText(sample) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(text = sample, fontSize = 12.sp, color = DeskColors.AccentBlue)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Input Row + Mic button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(
                            if (voiceState == VoiceState.LISTENING_COMMAND) DeskColors.DangerRed
                            else DeskColors.AccentBlue
                        )
                        .clickable(onClick = onStartListening),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = "开始语音",
                        tint = Color(0xFF06101E),
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                OutlinedTextField(
                    value = textInput,
                    onValueChange = { textInput = it },
                    placeholder = { Text("或直接输入指令发给 Gemini...", fontSize = 13.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = DeskColors.AccentBlue,
                        unfocusedBorderColor = DeskColors.DividerSubtle,
                        focusedTextColor = DeskColors.TextPrimary,
                        unfocusedTextColor = DeskColors.TextPrimary
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = {
                        if (textInput.isNotBlank()) {
                            onSendText(textInput)
                            textInput = ""
                        }
                    })
                )
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = {
                        if (textInput.isNotBlank()) {
                            onSendText(textInput)
                            textInput = ""
                        }
                    }
                ) {
                    Icon(Icons.Rounded.Send, contentDescription = "发送", tint = DeskColors.AccentTeal)
                }
            }
        }
    }
}
