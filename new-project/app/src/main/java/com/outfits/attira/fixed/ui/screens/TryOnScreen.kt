package com.outfits.attira.fixed.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.outfits.attira.fixed.ml.GarmentExtractor
import com.outfits.attira.fixed.model.GarmentItem
import com.outfits.attira.fixed.ui.components.GarmentWithReflection
import com.outfits.attira.fixed.ui.components.ScopedFloorLine
import com.outfits.attira.fixed.ui.theme.AttiraTypography
import com.outfits.attira.fixed.ui.theme.LocalAttiraPalette
import kotlinx.coroutines.launch

/**
 * Attira Dev Page 8 parity ("try-on-scene") enhanced with working Gemini Virtual Try-On:
 * - Header: `‹ THE LOOK` (left) | `YOUR PHOTO` (right)
 * - Portrait `vto-stage` with before/after toggle (`Try-On` | `Original`) once dressed
 * - `vto-panel`: Italic `My look`, square piece thumbnail tiles, and crimson `Try on this look` CTA.
 */
@Composable
fun TryOnScreen(
    pieces: List<GarmentItem>,
    tryOnPhotoUri: String?,
    onBack: () -> Unit,
    onPickYourPhoto: () -> Unit,
    onSaveLook: (List<GarmentItem>) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAttiraPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isRendering by remember { mutableStateOf(false) }
    var renderedResultPath by remember(pieces, tryOnPhotoUri) { mutableStateOf<String?>(null) }
    var renderedNote by remember(pieces, tryOnPhotoUri) { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showOriginal by remember { mutableStateOf(false) }
    var savedLookDone by remember { mutableStateOf(false) }

    val activeImagePath = if (!showOriginal && renderedResultPath != null) renderedResultPath else tryOnPhotoUri
    val stageBitmap: ImageBitmap? = remember(activeImagePath) {
        activeImagePath?.let { p ->
            runCatching { BitmapFactory.decodeFile(p)?.asImageBitmap() }.getOrNull()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.paper)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header bar: ‹ THE LOOK | YOUR PHOTO
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "‹ THE LOOK",
                style = AttiraTypography.MicroLabel,
                color = palette.ink,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onBack)
                    .padding(vertical = 6.dp, horizontal = 4.dp)
            )
            Text(
                text = "YOUR PHOTO",
                style = AttiraTypography.MicroLabel,
                color = palette.inkMuted,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onPickYourPhoto)
                    .padding(vertical = 6.dp, horizontal = 4.dp)
            )
        }
        ScopedFloorLine(alpha = 0.6f, modifier = Modifier.padding(horizontal = 20.dp))

        // vto-stage (portrait preview)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(top = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            if (stageBitmap != null) {
                Image(
                    bitmap = stageBitmap,
                    contentDescription = "Your try-on look",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(palette.paper)
                )
                // Soft Attira Dev-style gradient blend at bottom edge into My look panel
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(56.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, palette.surface)
                            )
                        )
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(palette.surface)
                        .border(1.dp, palette.border, RoundedCornerShape(20.dp))
                        .clickable(onClick = onPickYourPhoto),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PhotoCamera,
                        contentDescription = null,
                        tint = palette.inkMuted,
                        modifier = Modifier.size(38.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Add your full-body photo",
                        style = AttiraTypography.CardTitle,
                        color = palette.ink
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Tap YOUR PHOTO to pick a photo so Gemini can dress you in this look.",
                        style = AttiraTypography.Body.copy(fontSize = 13.sp),
                        color = palette.inkMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }

            // Before / After toggle pill when VTO result is ready
            if (renderedResultPath != null && !isRendering) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(palette.paper.copy(alpha = 0.85f))
                        .border(1.dp, palette.border, RoundedCornerShape(20.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(false to "Try-On", true to "Original").forEach { (orig, label) ->
                        val selected = showOriginal == orig
                        Text(
                            text = label,
                            style = AttiraTypography.MicroLabel.copy(fontSize = 10.sp),
                            color = if (selected) palette.paper else palette.ink,
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (selected) palette.ink else Color.Transparent)
                                .clickable { showOriginal = orig }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            if (isRendering) {
                val transition = rememberInfiniteTransition(label = "vtoShimmer")
                val sweep by transition.animateFloat(
                    initialValue = -0.4f,
                    targetValue = 1.4f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(1200, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart
                    ),
                    label = "vtoSweep"
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    palette.paper.copy(alpha = 0.35f),
                                    palette.accent.copy(alpha = 0.18f),
                                    palette.paper.copy(alpha = 0.35f)
                                ),
                                start = Offset(sweep * 600f - 180f, 0f),
                                end = Offset(sweep * 600f + 180f, 900f)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(24.dp))
                            .background(palette.paper.copy(alpha = 0.92f))
                            .border(1.dp, palette.border, RoundedCornerShape(24.dp))
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = palette.accent
                        )
                        Text(
                            text = "Dressing your photo with AI…",
                            style = AttiraTypography.Body.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                            color = palette.ink
                        )
                    }
                }
            }
        }

        // vto-panel
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.surface)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(modifier = Modifier.size(56.dp))
                Text(
                    text = "My look",
                    style = AttiraTypography.DisplayMedium.copy(
                        fontStyle = FontStyle.Italic,
                        fontSize = 26.sp
                    ),
                    color = palette.ink
                )
                Text(
                    text = if (savedLookDone) "Saved ✓" else "Save look",
                    style = AttiraTypography.MicroLabel.copy(fontSize = 10.sp),
                    color = if (savedLookDone) palette.success else palette.inkMuted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            onSaveLook(pieces)
                            savedLookDone = true
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }

            if (!renderedNote.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = renderedNote!!,
                    style = AttiraTypography.Body.copy(fontSize = 12.sp),
                    color = palette.inkMuted,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = errorMessage!!,
                    style = AttiraTypography.Body.copy(fontSize = 12.sp),
                    color = palette.accent,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Compact square piece tiles
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                pieces.take(4).forEach { piece ->
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.surfaceElevated)
                            .border(1.dp, palette.border, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        GarmentWithReflection(
                            garment = piece,
                            size = 44.dp,
                            reflectionHeight = 0.dp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Crimson "Try on this look" CTA
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .shadow(12.dp, RoundedCornerShape(28.dp), ambientColor = palette.accent, spotColor = palette.accent)
                    .clip(RoundedCornerShape(28.dp))
                    .background(if (isRendering) palette.accentSoft else palette.accent)
                    .clickable(enabled = !isRendering) {
                        if (tryOnPhotoUri == null) {
                            onPickYourPhoto()
                        } else {
                            errorMessage = null
                            isRendering = true
                            scope.launch {
                                val res = GarmentExtractor.renderVirtualTryOn(
                                    context = context,
                                    personPhotoPath = tryOnPhotoUri,
                                    pieces = pieces
                                )
                                isRendering = false
                                if (res.imagePath != null) {
                                    renderedResultPath = res.imagePath
                                    renderedNote = res.note
                                    showOriginal = false
                                } else {
                                    errorMessage = res.errorMessage ?: "Could not render try-on look."
                                }
                            }
                        }
                    }
                    .padding(vertical = 15.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = when {
                        isRendering -> "Trying on…"
                        tryOnPhotoUri == null -> "Choose photo to try on"
                        renderedResultPath != null -> "Refresh try-on"
                        else -> "Try on this look"
                    },
                    style = AttiraTypography.Body.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
                    color = Color.White
                )
            }
        }
    }
}
