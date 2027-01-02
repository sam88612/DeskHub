package com.deskhub.app.ui.desk

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * Full-screen OLED Pixel Refresher (3 minutes) that smoothly cycles moving RGB color bars
 * and uniform color fields to gently reduce recent temporary OLED image retention.
 */
@Composable
fun OledPixelRefresherOverlay(
    durationSeconds: Int = 180,
    onFinish: () -> Unit
) {
    var remainingSec by remember { mutableIntStateOf(durationSeconds) }
    var tick by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        val totalTicks = durationSeconds * 10 // 100ms per frame
        for (i in 0 until totalTicks) {
            tick = i
            remainingSec = durationSeconds - (i / 10)
            delay(100L)
        }
        onFinish()
    }

    val phase = (tick / 50) % 6 // change pattern every 5 seconds
    val sweepFraction = (tick % 50) / 50f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onFinish
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            when (phase) {
                0 -> {
                    // Moving RGB vertical color bands
                    val colors = listOf(
                        Color(0xFFD93838),
                        Color(0xFF34C759),
                        Color(0xFF2F80ED),
                        Color(0xFFE5E5EA),
                        Color(0xFF1C1C1E)
                    )
                    val bandW = w / colors.size
                    val offsetPx = sweepFraction * w
                    for (i in -colors.size until colors.size * 2) {
                        val c = colors[((i % colors.size) + colors.size) % colors.size]
                        val x = i * bandW - offsetPx
                        if (x + bandW >= 0f && x <= w) {
                            drawRect(color = c, topLeft = Offset(x, 0f), size = Size(bandW + 2f, h))
                        }
                    }
                }
                1 -> drawRect(color = Color(0xFFCC2B2B)) // Uniform soft Red
                2 -> drawRect(color = Color(0xFF29A847)) // Uniform soft Green
                3 -> drawRect(color = Color(0xFF246BCE)) // Uniform soft Blue
                4 -> {
                    // Moving horizontal color bands
                    val colors = listOf(
                        Color(0xFF246BCE),
                        Color(0xFF29A847),
                        Color(0xFFCC2B2B),
                        Color(0xFF8E8E93),
                        Color(0xFF000000)
                    )
                    val bandH = h / colors.size
                    val offsetPx = sweepFraction * h
                    for (i in -colors.size until colors.size * 2) {
                        val c = colors[((i % colors.size) + colors.size) % colors.size]
                        val y = i * bandH - offsetPx
                        if (y + bandH >= 0f && y <= h) {
                            drawRect(color = c, topLeft = Offset(0f, y), size = Size(w, bandH + 2f))
                        }
                    }
                }
                else -> drawRect(color = Color(0xFF707075)) // Neutral mid-gray uniformity pass
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .padding(bottom = 18.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xBB000000))
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "OLED 輕微殘影均勻修復中 · 剩餘 %02d:%02d".format(remainingSec / 60, remainingSec % 60),
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "輕觸螢幕任一處即可隨時結束",
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 11.sp
            )
        }
    }
}
