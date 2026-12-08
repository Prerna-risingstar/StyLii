package com.outfits.attira.fixed.ui.screens

import android.graphics.BitmapFactory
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.outfits.attira.fixed.ml.ExtractedPiece
import com.outfits.attira.fixed.model.GarmentCategory
import com.outfits.attira.fixed.model.PendingPhotoBatch
import com.outfits.attira.fixed.model.WardrobeColor
import com.outfits.attira.fixed.ui.components.ScopedFloorLine
import com.outfits.attira.fixed.ui.theme.AttiraTypography
import com.outfits.attira.fixed.ui.theme.LocalAttiraPalette

/**
 * Attira Dev Page 4 parity: "ADD TO WARDROBE / Pick what's yours".
 * Displays the user's photo resting on a subtle reflective shelf with a warm radial spotlight glow,
 * paired with a dark card listing all detected pieces (`Top`, `Bottom`, `Shoes`) and circular
 * selection checkboxes so the user picks which pieces to hang on their rail.
 */
@Composable
fun PickWhatsYoursScreen(
    batches: List<PendingPhotoBatch>,
    onConfirmAdd: (List<ExtractedPiece>) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAttiraPalette.current
    var activeBatchIndex by remember(batches) { mutableIntStateOf(0) }
    val safeIndex = activeBatchIndex.coerceIn(0, (batches.size - 1).coerceAtLeast(0))
    val currentBatch = batches.getOrNull(safeIndex)

    // Flatten editable pieces and selection states keyed by "<batchIdx>:<pieceIdx>"
    val editedPieces = remember(batches) {
        mutableStateMapOf<String, ExtractedPiece>().apply {
            batches.forEachIndexed { bIdx, b ->
                b.detectedPieces.forEachIndexed { pIdx, p ->
                    put("$bIdx:$pIdx", p)
                }
            }
        }
    }
    val selectedFlags = remember(batches) {
        mutableStateMapOf<String, Boolean>().apply {
            batches.forEachIndexed { bIdx, b ->
                b.detectedPieces.forEachIndexed { pIdx, _ ->
                    put("$bIdx:$pIdx", true)
                }
            }
        }
    }
    var editingKey by remember { mutableStateOf<String?>(null) }

    val totalSelected = selectedFlags.values.count { it }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.paper)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "CANCEL",
                style = AttiraTypography.MicroLabel,
                color = palette.inkMuted,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onCancel)
                    .padding(vertical = 6.dp, horizontal = 4.dp)
            )
            if (batches.size > 1) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { if (safeIndex > 0) activeBatchIndex = safeIndex - 1 },
                        enabled = safeIndex > 0,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ChevronLeft,
                            contentDescription = "Previous photo",
                            tint = if (safeIndex > 0) palette.ink else palette.inkMuted.copy(alpha = 0.4f)
                        )
                    }
                    Text(
                        text = "PHOTO ${safeIndex + 1} OF ${batches.size}",
                        style = AttiraTypography.MicroLabel.copy(fontSize = 10.sp),
                        color = palette.inkMuted
                    )
                    IconButton(
                        onClick = { if (safeIndex < batches.lastIndex) activeBatchIndex = safeIndex + 1 },
                        enabled = safeIndex < batches.lastIndex,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = "Next photo",
                            tint = if (safeIndex < batches.lastIndex) palette.ink else palette.inkMuted.copy(alpha = 0.4f)
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "ADD TO WARDROBE",
                style = AttiraTypography.MicroLabel,
                color = palette.inkMuted
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Pick what's yours",
                style = AttiraTypography.DisplayLarge.copy(
                    fontStyle = FontStyle.Italic,
                    fontSize = 32.sp
                ),
                color = palette.ink,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(18.dp))

            if (currentBatch != null) {
                val origBitmap = remember(currentBatch.origPhotoPath) {
                    runCatching {
                        BitmapFactory.decodeFile(currentBatch.origPhotoPath)?.asImageBitmap()
                    }.getOrNull()
                }

                // Centered photo preview card on horizontal shelf line with reflection + warm glow
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 240.dp, height = 220.dp)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        palette.warmGlow.copy(alpha = 0.7f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(width = 160.dp, height = 200.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(palette.surface)
                                .border(1.dp, palette.border, RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            origBitmap?.let { bmp ->
                                Image(
                                    bitmap = bmp,
                                    contentDescription = "Uploaded photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        ScopedFloorLine(
                            alpha = 0.75f,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                        // Subtle mirrored shelf reflection
                        Box(
                            modifier = Modifier
                                .size(width = 160.dp, height = 22.dp)
                                .clipToBounds()
                        ) {
                            origBitmap?.let { bmp ->
                                Image(
                                    bitmap = bmp,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(width = 160.dp, height = 200.dp)
                                        .graphicsLayer {
                                            scaleY = -1f
                                            alpha = 0.22f
                                        }
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Transparent, palette.paper)
                                        )
                                    )
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                val countLabel = if (currentBatch.detectedPieces.size == 1) {
                    "1 piece"
                } else {
                    "${currentBatch.detectedPieces.size} pieces"
                }
                Text(
                    text = countLabel,
                    style = AttiraTypography.Body.copy(fontSize = 14.sp),
                    color = palette.inkMuted,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Dark rounded card containing detected item preview cards with circular checkboxes
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(palette.surface)
                        .border(1.dp, palette.border, RoundedCornerShape(20.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val pieceRows = currentBatch.detectedPieces.indices.chunked(3)
                    pieceRows.forEach { rowIndices ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowIndices.forEach { pIdx ->
                                val key = "$safeIndex:$pIdx"
                                val piece = editedPieces[key] ?: currentBatch.detectedPieces[pIdx]
                                val isChecked = selectedFlags[key] ?: true
                                val studioBmp: ImageBitmap? = remember(piece.pngPath) {
                                    runCatching {
                                        BitmapFactory.decodeFile(piece.pngPath)?.asImageBitmap()
                                    }.getOrNull()
                                }

                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(palette.surfaceElevated)
                                        .border(
                                            width = if (isChecked) 1.5.dp else 1.dp,
                                            color = if (isChecked) palette.ink else palette.border,
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .clickable {
                                            selectedFlags[key] = !isChecked
                                        }
                                        .padding(8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(92.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(palette.paper)
                                    ) {
                                        studioBmp?.let { bmp ->
                                            Image(
                                                bitmap = bmp,
                                                contentDescription = piece.suggestedName,
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(6.dp)
                                                    .alpha(if (isChecked) 1f else 0.45f)
                                            )
                                        }
                                        // Top-right circular selection checkbox
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(6.dp)
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (isChecked) palette.ink else palette.surface.copy(alpha = 0.85f)
                                                )
                                                .border(
                                                    1.dp,
                                                    if (isChecked) palette.ink else palette.inkMuted,
                                                    CircleShape
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (isChecked) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = "Selected",
                                                    tint = palette.paper,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = piece.category.label.lowercase().replaceFirstChar { it.uppercase() },
                                        style = AttiraTypography.MicroLabel.copy(fontSize = 9.sp),
                                        color = palette.inkMuted,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = piece.suggestedName,
                                        style = AttiraTypography.Body.copy(
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        color = palette.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.clickable {
                                            editingKey = if (editingKey == key) null else key
                                        }
                                    )
                                }
                            }
                            repeat(3 - rowIndices.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }

                    // Inline quick editor when user taps a piece label
                    val activeEditKey = editingKey
                    val activeEditPiece = activeEditKey?.let { editedPieces[it] }
                    if (activeEditKey != null && activeEditPiece != null) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(palette.paper)
                                .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = activeEditPiece.suggestedName,
                                onValueChange = { updated ->
                                    editedPieces[activeEditKey] = activeEditPiece.copy(suggestedName = updated)
                                },
                                label = { Text("Piece name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                GarmentCategory.entries.forEach { cat ->
                                    val selected = activeEditPiece.category == cat
                                    Text(
                                        text = cat.label,
                                        style = AttiraTypography.MicroLabel.copy(fontSize = 9.sp),
                                        color = if (selected) palette.paper else palette.ink,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (selected) palette.ink else palette.surfaceElevated)
                                            .clickable {
                                                editedPieces[activeEditKey] = activeEditPiece.copy(category = cat)
                                            }
                                            .padding(horizontal = 8.dp, vertical = 5.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.weight(1f))
                                WardrobeColor.entries.forEach { c ->
                                    val selected = activeEditPiece.color == c
                                    Box(
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(c.swatch)
                                            .border(
                                                width = if (selected) 2.dp else 1.dp,
                                                color = if (selected) palette.accent else palette.border,
                                                shape = RoundedCornerShape(4.dp)
                                            )
                                            .clickable {
                                                editedPieces[activeEditKey] = activeEditPiece.copy(color = c)
                                            }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
        }

        // Full-width primary "Add to wardrobe" pill CTA
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 14.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(if (totalSelected > 0) palette.ink else palette.surfaceElevated)
                .clickable(enabled = totalSelected > 0) {
                    val chosen = mutableListOf<ExtractedPiece>()
                    batches.forEachIndexed { bIdx, b ->
                        b.detectedPieces.forEachIndexed { pIdx, orig ->
                            val k = "$bIdx:$pIdx"
                            if (selectedFlags[k] == true) {
                                chosen.add(editedPieces[k] ?: orig)
                            }
                        }
                    }
                    onConfirmAdd(chosen)
                }
                .padding(vertical = 15.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (totalSelected > 0) "Add to wardrobe ($totalSelected)" else "Select at least 1 piece",
                style = AttiraTypography.Body.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
                color = if (totalSelected > 0) palette.paper else palette.inkMuted
            )
        }
    }
}
