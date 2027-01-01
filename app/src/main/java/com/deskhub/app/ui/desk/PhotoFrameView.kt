package com.deskhub.app.ui.desk

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.deskhub.app.photos.DeskPhoto
import com.deskhub.app.photos.PhotoOrigin
import com.deskhub.app.ui.theme.DeskColors
import kotlinx.coroutines.delay
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun PhotoFrameView(
    photos: List<DeskPhoto>,
    intervalSeconds: Int,
    showCornerClock: Boolean,
    use24Hour: Boolean,
    modifier: Modifier = Modifier
) {
    var currentIndex by remember(photos.size) { mutableIntStateOf(0) }

    LaunchedEffect(photos, intervalSeconds) {
        if (photos.size <= 1) return@LaunchedEffect
        val waitMs = intervalSeconds.coerceIn(5, 300) * 1000L
        while (true) {
            delay(waitMs)
            currentIndex = (currentIndex + 1) % photos.size
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DeskColors.PureBlack)
    ) {
        if (photos.isEmpty()) {
            AmbientAuroraFallback(modifier = Modifier.fillMaxSize())
        } else {
            val safeIndex = currentIndex % photos.size
            val activePhoto = photos[safeIndex]

            val kenBurns = rememberInfiniteTransition(label = "kenBurns")
            val scale by kenBurns.animateFloat(
                initialValue = 1.0f,
                targetValue = 1.07f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = (intervalSeconds.coerceAtLeast(8) * 1000), easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "scale"
            )

            Crossfade(
                targetState = activePhoto,
                animationSpec = tween(durationMillis = 1200),
                label = "photoCrossfade"
            ) { photo ->
                AsyncImage(
                    model = photo.model,
                    contentDescription = "电子相簿照片",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                )
            }

            // Bottom gradient scrim for legible corner clock & source badge
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color(0x28000000),
                                0.55f to Color.Transparent,
                                1.0f to Color(0xB8000000)
                            )
                        )
                    )
            )

            // Photo source badge
            val sourceLabel = when (activePhoto.origin) {
                PhotoOrigin.GOOGLE_PHOTOS -> "Google Photos · ${safeIndex + 1}/${photos.size}"
                PhotoOrigin.LOCAL -> "本地相簿 · ${safeIndex + 1}/${photos.size}"
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x70000000))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(text = sourceLabel, fontSize = 11.sp, color = Color(0xCCFFFFFF))
            }
        }

        if (showCornerClock) {
            val now = rememberCurrentDateTime()
            val timePattern = if (use24Hour) "HH:mm" else "hh:mm a"
            val timeText = now.format(DateTimeFormatter.ofPattern(timePattern, Locale.US))
            val dateText = now.format(DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.CHINA))

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(24.dp)
            ) {
                Text(
                    text = timeText,
                    fontSize = 54.sp,
                    fontWeight = FontWeight.Light,
                    color = Color.White,
                    letterSpacing = (-1).sp
                )
                Text(
                    text = dateText,
                    fontSize = 16.sp,
                    color = Color(0xD8FFFFFF)
                )
            }
        }
    }
}

@Composable
private fun AmbientAuroraFallback(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "aurora")
    val shift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(14_000, easing = LinearEasing), RepeatMode.Reverse),
        label = "shift"
    )

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(color = Color(0xFF060911))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x553B82F6), Color.Transparent),
                    center = Offset(size.width * (0.25f + 0.25f * shift), size.height * 0.35f),
                    radius = size.minDimension * 0.85f
                )
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x4D14B8A6), Color.Transparent),
                    center = Offset(size.width * (0.78f - 0.22f * shift), size.height * 0.68f),
                    radius = size.minDimension * 0.75f
                )
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x408B5CF6), Color.Transparent),
                    center = Offset(size.width * 0.55f, size.height * (0.2f + 0.3f * shift)),
                    radius = size.minDimension * 0.7f
                )
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "电子相簿就绪",
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xE0FFFFFF)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "轻触屏幕打开设置，选择本地照片或连接 Google Photos",
                fontSize = 13.sp,
                color = Color(0x99FFFFFF)
            )
        }
    }
}
