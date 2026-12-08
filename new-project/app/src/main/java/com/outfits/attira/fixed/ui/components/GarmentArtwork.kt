package com.outfits.attira.fixed.ui.components

import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.outfits.attira.fixed.model.GarmentCategory
import com.outfits.attira.fixed.model.GarmentItem
import com.outfits.attira.fixed.model.GarmentShape
import com.outfits.attira.fixed.ui.theme.LocalAttiraPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private object GarmentBitmapCache {
    private val cache = LruCache<String, ImageBitmap>(40)
    fun get(key: String?): ImageBitmap? = key?.let { cache.get(it) }
    fun put(key: String, bmp: ImageBitmap) {
        cache.put(key, bmp)
    }
}

/**
 * Renders the actual garment photo cutout (bundled drawable OR user camera/gallery photo)
 * + single-pass reflection.
 *
 * FIX #4 (Performance / Glide redundancy):
 * Replaces the 8-to-10 stacked reflection band views (`piece-reflection-band-0..7`)
 * with ONE flipped render pass + a single vertical gradient fade overlay, and decodes
 * user images asynchronously off the main thread with an in-memory LRU cache.
 *
 * FIX #7 (Cutout white-hole / halo artifact):
 * Uses pre-cleaned transparent cutouts so tank-top armholes and necklines
 * have zero opaque white background holes or edge halos on dark paper.
 */

@Composable
fun GarmentWithReflection(
    garment: GarmentItem,
    size: Dp = 64.dp,
    reflectionHeight: Dp = 18.dp,
    showHanger: Boolean = false,
    buggyReflectionHalo: Boolean = false,
    modifier: Modifier = Modifier
) {
    val palette = LocalAttiraPalette.current
    val context = LocalContext.current

    val activePath = garment.activePhotoPath
    val cachedBitmap = remember(activePath) { GarmentBitmapCache.get(activePath) }
    val decodedState by produceState<Pair<String?, ImageBitmap?>>(
        initialValue = activePath to cachedBitmap,
        key1 = activePath
    ) {
        val path = activePath
        if (path == null) {
            value = null to null
            return@produceState
        }
        val cached = GarmentBitmapCache.get(path)
        if (cached != null) {
            value = path to cached
            return@produceState
        }
        value = path to null
        val decoded = withContext(Dispatchers.IO) {
            runCatching {
                val uri = if (path.startsWith("content://") || path.startsWith("file://")) {
                    Uri.parse(path)
                } else {
                    Uri.fromFile(File(path))
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        val maxSide = maxOf(info.size.width, info.size.height)
                        if (maxSide > 512) {
                            val scale = 512f / maxSide.toFloat()
                            decoder.setTargetSize(
                                (info.size.width * scale).toInt().coerceAtLeast(1),
                                (info.size.height * scale).toInt().coerceAtLeast(1)
                            )
                        }
                    }.asImageBitmap()
                } else {
                    val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, opts)?.asImageBitmap()
                    }
                }
            }.getOrNull()
        }
        if (decoded != null) {
            GarmentBitmapCache.put(path, decoded)
        }
        value = path to decoded
    }
    val userBitmap = cachedBitmap ?: decodedState.takeIf { it.first == activePath }?.second

    val isBottomsClipHanger = showHanger && garment.category == GarmentCategory.BOTTOMS
    val isNarrowShoulder = garment.shape == GarmentShape.TANK_TOP || garment.shape == GarmentShape.DRESS
    val hangerHeadHeight = if (showHanger) 15.dp else 0.dp

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier.size(width = size, height = size + hangerHeadHeight),
            contentAlignment = Alignment.TopCenter
        ) {
            // Subtle studio radial spotlight behind hung garment so dark real cloth has 3D depth
            Box(
                modifier = Modifier
                    .padding(top = hangerHeadHeight)
                    .size(size)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF2B2825).copy(alpha = 0.55f),
                                Color.Transparent
                            )
                        )
                    )
            )

            // Layer 0: Sleek proportional studio hanger tucked BEHIND garment shoulders / waistband
            if (showHanger) {
                HangerBackdropGraphic(
                    hookTint = palette.inkMuted,
                    barTint = palette.railBar,
                    isClipHanger = isBottomsClipHanger,
                    isNarrowShoulder = isNarrowShoulder,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                )
            }

            // Layer 1: Garment resting directly ON the hanger arms / below the clip bar
            Box(
                modifier = Modifier
                    .padding(top = hangerHeadHeight)
                    .size(size),
                contentAlignment = Alignment.Center
            ) {
                if (buggyReflectionHalo && (garment.shape == GarmentShape.TANK_TOP || garment.shape == GarmentShape.DRESS)) {
                    Box(
                        modifier = Modifier
                            .size(size * 0.76f)
                            .background(Color.White.copy(alpha = 0.85f))
                    )
                }
                if (userBitmap != null) {
                    val isRawPhoto = activePath?.endsWith(".png", ignoreCase = true) != true
                    val imgMod = when {
                        garment.isHangingUp -> Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(14.dp))
                            .alpha(0.72f)
                        isRawPhoto -> Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(14.dp))
                        else -> Modifier.fillMaxSize()
                    }
                    Image(
                        bitmap = userBitmap,
                        contentDescription = garment.name,
                        contentScale = if (isRawPhoto || garment.isHangingUp) ContentScale.Crop else ContentScale.Fit,
                        modifier = imgMod
                    )
                } else {
                    Image(
                        painter = painterResource(id = garment.drawableRes),
                        contentDescription = garment.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                if (garment.isHangingUp) {
                    val transition = rememberInfiniteTransition(label = "hangSweep")
                    val sweepProgress by transition.animateFloat(
                        initialValue = -0.5f,
                        targetValue = 1.5f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 1100, easing = LinearEasing),
                            repeatMode = RepeatMode.Restart
                        ),
                        label = "sweepX"
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        palette.ink.copy(alpha = 0.24f),
                                        Color.Transparent
                                    ),
                                    start = Offset(sweepProgress * 320f - 100f, 0f),
                                    end = Offset(sweepProgress * 320f + 100f, 320f)
                                )
                            )
                    )
                }
            }

            // Layer 2: Sleek subtle metallic grip pins on waistband for BOTTOMS
            if (isBottomsClipHanger) {
                HangerClipsOverlay(
                    clipTint = palette.inkMuted.copy(alpha = 0.85f),
                    highlightTint = palette.ink.copy(alpha = 0.45f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset(y = 12.5.dp)
                        .height(8.dp)
                )
            }
        }

        // Single-pass flipped reflection with gradient mask (FIX #4)
        Box(
            modifier = Modifier
                .size(width = size, height = reflectionHeight)
                .clipToBounds()
        ) {
            if (userBitmap != null) {
                val isRawPhoto = activePath?.endsWith(".png", ignoreCase = true) != true
                Image(
                    bitmap = userBitmap,
                    contentDescription = null,
                    contentScale = if (isRawPhoto) ContentScale.Crop else ContentScale.Fit,
                    modifier = Modifier
                        .size(size)
                        .let { if (isRawPhoto) it.clip(RoundedCornerShape(14.dp)) else it }
                        .graphicsLayer {
                            scaleY = -1f
                            alpha = 0.24f
                        }
                )
            } else {
                Image(
                    painter = painterResource(id = garment.drawableRes),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(size)
                        .graphicsLayer {
                            scaleY = -1f
                            alpha = 0.24f
                        }
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                palette.surface.copy(alpha = 0.96f)
                            )
                        )
                    )
            )
        }
    }
}

@Composable
fun HangerBackdropGraphic(
    hookTint: Color,
    barTint: Color,
    isClipHanger: Boolean,
    isNarrowShoulder: Boolean = false,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val hookYEnd = 13.dp.toPx()
        val hookStroke = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)

        // Sleek chrome hook wrapping cleanly over the closet rail
        val hookPath = Path().apply {
            moveTo(w * 0.465f, 4.dp.toPx())
            cubicTo(w * 0.465f, 0f, w * 0.555f, 0f, w * 0.545f, 6.dp.toPx())
            cubicTo(w * 0.535f, 9.5.dp.toPx(), w * 0.50f, 10.dp.toPx(), w * 0.50f, hookYEnd)
        }
        drawPath(path = hookPath, color = hookTint, style = hookStroke)

        if (isClipHanger) {
            // Sleek thin studio trouser bar flush with top of waistband
            val barStroke = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round)
            val barPath = Path().apply {
                moveTo(w * 0.27f, hookYEnd + 0.5.dp.toPx())
                lineTo(w * 0.73f, hookYEnd + 0.5.dp.toPx())
            }
            drawPath(path = barPath, color = barTint, style = barStroke)
        } else {
            // Proportional studio hanger shoulders (narrower for tank tops/dresses, wider for tees)
            val leftFrac = if (isNarrowShoulder) 0.27f else 0.20f
            val rightFrac = 1f - leftFrac
            val armEndY = if (isNarrowShoulder) h * 0.78f else h * 0.84f
            val shoulderStroke = Stroke(width = 2.1.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val shoulderPath = Path().apply {
                moveTo(w * leftFrac, armEndY)
                quadraticTo(w * (0.5f - (0.5f - leftFrac) * 0.48f), hookYEnd + 1.5.dp.toPx(), w * 0.50f, hookYEnd)
                quadraticTo(w * (0.5f + (rightFrac - 0.5f) * 0.48f), hookYEnd + 1.5.dp.toPx(), w * rightFrac, armEndY)
            }
            drawPath(path = shoulderPath, color = barTint, style = shoulderStroke)
            drawPath(
                path = shoulderPath,
                color = hookTint.copy(alpha = 0.35f),
                style = Stroke(width = 0.9.dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
private fun HangerClipsOverlay(
    clipTint: Color,
    highlightTint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val clipW = 2.4.dp.toPx()
        val clipH = 5.2.dp.toPx()
        val topY = 0.5.dp.toPx()
        listOf(0.39f, 0.61f).forEach { xFrac ->
            val left = w * xFrac - clipW * 0.5f
            drawRoundRect(
                color = clipTint,
                topLeft = Offset(left, topY),
                size = Size(clipW, clipH),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
            )
            drawRoundRect(
                color = highlightTint,
                topLeft = Offset(left + 0.5.dp.toPx(), topY + 0.8.dp.toPx()),
                size = Size(clipW - 1.dp.toPx(), clipH - 1.6.dp.toPx()),
                cornerRadius = CornerRadius(0.6.dp.toPx(), 0.6.dp.toPx())
            )
        }
    }
}

@Composable
fun ScopedFloorLine(
    modifier: Modifier = Modifier,
    alpha: Float = 0.8f
) {
    val palette = LocalAttiraPalette.current
    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .alpha(alpha)
            .background(palette.floorLine)
    )
}
