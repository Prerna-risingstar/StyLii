package com.outfits.attira.fixed.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.outfits.attira.fixed.model.GarmentCategory
import com.outfits.attira.fixed.model.GarmentItem
import com.outfits.attira.fixed.model.GarmentShape
import com.outfits.attira.fixed.ui.components.GarmentWithReflection
import com.outfits.attira.fixed.ui.components.ScopedFloorLine
import com.outfits.attira.fixed.ui.theme.AttiraTypography
import com.outfits.attira.fixed.ui.theme.LocalAttiraPalette
import kotlin.random.Random

/**
 * Attira Dev Page 7 parity: "MIX A LOOK / Fitting room".
 * 3 stacked horizontal swipe/arrow bands (`TOP`, optional `LAYER`, `BOTTOM`, `SHOES`),
 * `SHUFFLE`, `+ Add a layer`, `Save look`, crimson `Try on`, and `Ask AIRA about this look`.
 */
@Composable
fun FittingRoomScreen(
    garments: List<GarmentItem>,
    anchorPiece: GarmentItem? = null,
    initialPieces: List<GarmentItem> = emptyList(),
    onClose: () -> Unit,
    onSaveLook: (List<GarmentItem>) -> Unit,
    onTryOn: (List<GarmentItem>) -> Unit,
    onAskAiraAboutLook: (List<GarmentItem>) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAttiraPalette.current

    val tops = remember(garments) {
        garments.filter { it.category == GarmentCategory.TOPS && !it.isHangingUp }
    }
    val bottoms = remember(garments) {
        garments.filter { it.category == GarmentCategory.BOTTOMS && !it.isHangingUp }
    }
    val shoes = remember(garments) {
        garments.filter { it.category == GarmentCategory.SHOES && !it.isHangingUp }
    }
    val layerPool = remember(tops) {
        tops.filter { it.shape != GarmentShape.DRESS }
    }

    var topIdx by remember(tops, anchorPiece, initialPieces) {
        val target = anchorPiece?.takeIf { it.category == GarmentCategory.TOPS }
            ?: initialPieces.firstOrNull { it.category == GarmentCategory.TOPS }
        val found = target?.let { t -> tops.indexOfFirst { it.id == t.id } } ?: -1
        mutableIntStateOf(if (found >= 0) found else 0)
    }
    var bottomIdx by remember(bottoms, anchorPiece, initialPieces) {
        val target = anchorPiece?.takeIf { it.category == GarmentCategory.BOTTOMS }
            ?: initialPieces.firstOrNull { it.category == GarmentCategory.BOTTOMS }
        val found = target?.let { t -> bottoms.indexOfFirst { it.id == t.id } } ?: -1
        mutableIntStateOf(if (found >= 0) found else 0)
    }
    var shoeIdx by remember(shoes, anchorPiece, initialPieces) {
        val target = anchorPiece?.takeIf { it.category == GarmentCategory.SHOES }
            ?: initialPieces.firstOrNull { it.category == GarmentCategory.SHOES }
        val found = target?.let { t -> shoes.indexOfFirst { it.id == t.id } } ?: -1
        mutableIntStateOf(if (found >= 0) found else 0)
    }
    var showLayerBand by remember { mutableStateOf(false) }
    var layerIdx by remember(layerPool) { mutableIntStateOf(if (layerPool.size > 1) 1 else 0) }
    var savedFeedback by remember { mutableStateOf(false) }

    val selectedTop = tops.getOrNull(topIdx.coerceIn(0, (tops.size - 1).coerceAtLeast(0)))
    val selectedLayer = if (showLayerBand) {
        layerPool.getOrNull(layerIdx.coerceIn(0, (layerPool.size - 1).coerceAtLeast(0)))
    } else null
    val selectedBottom = if (selectedTop?.shape == GarmentShape.DRESS) {
        null
    } else {
        bottoms.getOrNull(bottomIdx.coerceIn(0, (bottoms.size - 1).coerceAtLeast(0)))
    }
    val selectedShoe = shoes.getOrNull(shoeIdx.coerceIn(0, (shoes.size - 1).coerceAtLeast(0)))

    fun currentLook(): List<GarmentItem> = buildList {
        selectedTop?.let { add(it) }
        selectedLayer?.let { if (none { g -> g.id == it.id }) add(it) }
        selectedBottom?.let { add(it) }
        selectedShoe?.let { add(it) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.paper)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header: CLOSE | SHUFFLE
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "CLOSE",
                style = AttiraTypography.MicroLabel,
                color = palette.inkMuted,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onClose)
                    .padding(vertical = 6.dp, horizontal = 4.dp)
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .clickable {
                        savedFeedback = false
                        if (tops.size > 1) topIdx = Random.nextInt(tops.size)
                        if (bottoms.size > 1) bottomIdx = Random.nextInt(bottoms.size)
                        if (shoes.size > 1) shoeIdx = Random.nextInt(shoes.size)
                        if (showLayerBand && layerPool.size > 1) layerIdx = Random.nextInt(layerPool.size)
                    }
                    .padding(vertical = 6.dp, horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Shuffle,
                    contentDescription = "Shuffle",
                    tint = palette.ink,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "SHUFFLE",
                    style = AttiraTypography.MicroLabel,
                    color = palette.ink
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "MIX A LOOK",
                style = AttiraTypography.MicroLabel,
                color = palette.inkMuted
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Fitting room",
                style = AttiraTypography.DisplayLarge.copy(
                    fontStyle = FontStyle.Italic,
                    fontSize = 32.sp
                ),
                color = palette.ink
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Vertical Outfit Stack with Warm Room Spotlight Glow
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                palette.warmGlow.copy(alpha = 0.65f),
                                Color.Transparent
                            )
                        )
                    )
                    .padding(vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (tops.isNotEmpty()) {
                        FittingRoomBand(
                            label = "TOP",
                            items = tops,
                            selectedIndex = topIdx,
                            pieceSize = if (showLayerBand) 108.dp else 124.dp,
                            reflectionHeight = 0.dp,
                            onChangeIndex = {
                                savedFeedback = false
                                topIdx = it
                            }
                        )
                    }

                    if (showLayerBand && layerPool.isNotEmpty()) {
                        FittingRoomBand(
                            label = "LAYER",
                            items = layerPool,
                            selectedIndex = layerIdx,
                            pieceSize = 104.dp,
                            reflectionHeight = 0.dp,
                            onChangeIndex = {
                                savedFeedback = false
                                layerIdx = it
                            }
                        )
                    }

                    if (selectedTop?.shape != GarmentShape.DRESS && bottoms.isNotEmpty()) {
                        FittingRoomBand(
                            label = "BOTTOM",
                            items = bottoms,
                            selectedIndex = bottomIdx,
                            pieceSize = if (showLayerBand) 114.dp else 132.dp,
                            reflectionHeight = 0.dp,
                            onChangeIndex = {
                                savedFeedback = false
                                bottomIdx = it
                            }
                        )
                    }

                    if (shoes.isNotEmpty()) {
                        FittingRoomBand(
                            label = "SHOES",
                            items = shoes,
                            selectedIndex = shoeIdx,
                            pieceSize = 86.dp,
                            reflectionHeight = 14.dp,
                            onChangeIndex = {
                                savedFeedback = false
                                shoeIdx = it
                            }
                        )
                    }

                    ScopedFloorLine(
                        alpha = 0.7f,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // "+ Add a layer" pill toggle
            if (layerPool.size > 1) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(palette.surface)
                        .border(1.dp, palette.border, RoundedCornerShape(18.dp))
                        .clickable { showLayerBand = !showLayerBand }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = if (showLayerBand) Icons.Default.Close else Icons.Default.Add,
                        contentDescription = null,
                        tint = palette.ink,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (showLayerBand) "Remove layer" else "Add a layer",
                        style = AttiraTypography.Body.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                        color = palette.ink
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
            }

            // Dual CTAs: Save look + Crimson Try on
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(26.dp))
                        .background(palette.surfaceElevated)
                        .border(
                            1.dp,
                            if (savedFeedback) palette.success else palette.border,
                            RoundedCornerShape(26.dp)
                        )
                        .clickable {
                            val look = currentLook()
                            if (look.isNotEmpty()) {
                                onSaveLook(look)
                                savedFeedback = true
                            }
                        }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (savedFeedback) "Saved ✓" else "Save look",
                        style = AttiraTypography.Body.copy(fontWeight = FontWeight.Medium),
                        color = if (savedFeedback) palette.success else palette.ink
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .shadow(10.dp, RoundedCornerShape(26.dp), ambientColor = palette.accent, spotColor = palette.accent)
                        .clip(RoundedCornerShape(26.dp))
                        .background(palette.accent)
                        .clickable {
                            val look = currentLook()
                            if (look.isNotEmpty()) onTryOn(look)
                        }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Try on",
                        style = AttiraTypography.Body.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "Ask AIRA about this look",
                style = AttiraTypography.Body.copy(
                    fontSize = 14.sp,
                    fontStyle = FontStyle.Italic,
                    textDecoration = TextDecoration.Underline
                ),
                color = palette.inkMuted,
                modifier = Modifier
                    .clickable {
                        val look = currentLook()
                        if (look.isNotEmpty()) onAskAiraAboutLook(look)
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun FittingRoomBand(
    label: String,
    items: List<GarmentItem>,
    selectedIndex: Int,
    pieceSize: Dp,
    reflectionHeight: Dp,
    onChangeIndex: (Int) -> Unit
) {
    val palette = LocalAttiraPalette.current
    val count = items.size
    if (count == 0) return
    val idx = selectedIndex.coerceIn(0, count - 1)
    val current = items[idx]
    val prevItem = if (count > 1) items[(idx - 1 + count) % count] else null
    val nextItem = if (count > 1) items[(idx + 1) % count] else null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(count, idx) {
                var accum = 0f
                detectHorizontalDragGestures(
                    onDragStart = { accum = 0f },
                    onHorizontalDrag = { _, dragAmount -> accum += dragAmount },
                    onDragEnd = {
                        if (count > 1) {
                            if (accum < -55f) onChangeIndex((idx + 1) % count)
                            else if (accum > 55f) onChangeIndex((idx - 1 + count) % count)
                        }
                    }
                )
            },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "$label · ${idx + 1} OF $count",
            style = AttiraTypography.MicroLabel.copy(fontSize = 9.sp, letterSpacing = 1.4.sp),
            color = palette.inkMuted
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left arrow + peeking previous item
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.width(88.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.border, CircleShape)
                        .clickable(enabled = count > 1) {
                            onChangeIndex((idx - 1 + count) % count)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.ChevronLeft,
                        contentDescription = "Previous $label",
                        tint = if (count > 1) palette.ink else palette.inkMuted.copy(alpha = 0.35f),
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (prevItem != null) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .alpha(0.32f)
                            .clickable { onChangeIndex((idx - 1 + count) % count) }
                    ) {
                        GarmentWithReflection(
                            garment = prevItem,
                            size = pieceSize * 0.42f,
                            reflectionHeight = 0.dp
                        )
                    }
                }
            }

            // Center active piece
            AnimatedContent(
                targetState = current,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "band_$label"
            ) { activePiece ->
                GarmentWithReflection(
                    garment = activePiece,
                    size = pieceSize,
                    reflectionHeight = reflectionHeight
                )
            }

            // Peeking next item + right arrow
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.width(88.dp)
            ) {
                if (nextItem != null) {
                    Box(
                        modifier = Modifier
                            .alpha(0.32f)
                            .clickable { onChangeIndex((idx + 1) % count) }
                    ) {
                        GarmentWithReflection(
                            garment = nextItem,
                            size = pieceSize * 0.42f,
                            reflectionHeight = 0.dp
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.border, CircleShape)
                        .clickable(enabled = count > 1) {
                            onChangeIndex((idx + 1) % count)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = "Next $label",
                        tint = if (count > 1) palette.ink else palette.inkMuted.copy(alpha = 0.35f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
