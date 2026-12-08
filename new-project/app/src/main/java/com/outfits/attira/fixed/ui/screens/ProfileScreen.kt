package com.outfits.attira.fixed.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.outfits.attira.fixed.model.AttiraSampleData
import com.outfits.attira.fixed.ui.components.ScopedFloorLine
import com.outfits.attira.fixed.ui.theme.AttiraTypography
import com.outfits.attira.fixed.ui.theme.LocalAttiraPalette

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    fixesEnabled: Boolean,
    darkTheme: Boolean,
    language: String,
    tryOnPhotoUri: String?,
    piecesCount: Int,
    looksCount: Int,
    knownFacts: List<String>,
    onAddKnownFact: (String) -> Unit,
    onToggleTheme: () -> Unit,
    onToggleLanguage: () -> Unit,
    onPickTryOnPhoto: () -> Unit,
    onOpenPieces: () -> Unit,
    onOpenLooks: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAttiraPalette.current
    var showAddFactDialog by remember { mutableStateOf(false) }
    var newFactText by remember { mutableStateOf("") }
    val tryOnStatus = if (tryOnPhotoUri != null) "Ready" else "Set up"

    // FIX #3 (Bottom settings clipping):
    // Combine `paddingBottom = 28.dp` with `navigationBarsPadding()` so "Try-on photo"
    // is never pushed underneath Android's 3-button navigation bar.
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 10.dp,
            bottom = if (fixesEnabled) 32.dp else 4.dp
        ),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        item {
            Text(
                text = "STYLI · YOUR LABEL",
                style = AttiraTypography.MicroLabel,
                color = palette.inkMuted
            )
        }

        // Stitched "Prerna · MADE FOR ONE" garment label card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(144.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surface)
                    .border(1.dp, palette.border, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp)
                ) {
                    drawRoundRect(
                        color = palette.inkMuted.copy(alpha = 0.45f),
                        cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                        style = Stroke(
                            width = 1.2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                        )
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Prerna",
                        style = AttiraTypography.DisplayLarge.copy(fontSize = 36.sp),
                        color = palette.ink
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "MADE FOR ONE",
                        style = AttiraTypography.MicroLabel,
                        color = palette.inkMuted
                    )
                }
            }
        }

        // Numerals: 10 PIECES | 1 LOOKS
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onOpenPieces)
                ) {
                    Text(text = piecesCount.toString(), style = AttiraTypography.DisplayLarge, color = palette.ink)
                    Text(text = "PIECES", style = AttiraTypography.MicroLabel, color = palette.inkMuted)
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(44.dp)
                        .background(palette.border)
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onOpenLooks)
                ) {
                    Text(text = looksCount.toString(), style = AttiraTypography.DisplayLarge, color = palette.ink)
                    Text(text = "LOOKS", style = AttiraTypography.MicroLabel, color = palette.inkMuted)
                }
            }
        }

        // YOUR COLOURS — FIX #2: FloorLine sits cleanly BELOW the swatches + reflection gap
        item {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "YOUR COLOURS",
                    style = AttiraTypography.MicroLabel,
                    color = palette.inkMuted
                )
                Spacer(modifier = Modifier.height(14.dp))

                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        AttiraSampleData.profileSwatches.forEach { (name, color) ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(color)
                                        .border(1.dp, palette.border, CircleShape)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                // Soft reflection fade under swatch
                                Box(
                                    modifier = Modifier
                                        .size(width = 24.dp, height = 8.dp)
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(color.copy(alpha = 0.25f), Color.Transparent)
                                            )
                                        )
                                )
                            }
                        }
                    }

                    if (!fixesEnabled) {
                        // Simulates Bug #2: FloorLine slicing directly across the circles
                        ScopedFloorLine(
                            modifier = Modifier
                                .padding(horizontal = 24.dp)
                                .offset(y = (-6).dp)
                        )
                    }
                }

                if (fixesEnabled) {
                    Spacer(modifier = Modifier.height(4.dp))
                    ScopedFloorLine(
                        modifier = Modifier.padding(horizontal = 24.dp),
                        alpha = 0.65f
                    )
                }
            }
        }

        // WHAT AIRA KNOWS — FIX #3: Fixed grammar + wrapped FlowRow chips instead of truncated 1-liner
        item {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "WHAT AIRA KNOWS",
                    style = AttiraTypography.MicroLabel,
                    color = palette.inkMuted
                )
                Spacer(modifier = Modifier.height(12.dp))

                if (fixesEnabled) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        knownFacts.forEach { fact ->
                            PreferenceChip(text = fact, singleLineTruncate = false)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(palette.surfaceElevated)
                                .border(1.dp, palette.border, RoundedCornerShape(20.dp))
                                .clickable { showAddFactDialog = true }
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Tell AIRA something",
                                tint = palette.ink,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                } else {
                    // Simulates Bug #3 when fixes toggle is OFF
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PreferenceChip(text = "Womenswear", singleLineTruncate = true)
                        PreferenceChip(text = "Prefers a somewhere between fit", singleLineTruncate = true)
                        PreferenceChip(
                            text = "Loves black; Avoids bright colours; Avoids bold prints; Loves neutrals",
                            singleLineTruncate = true
                        )
                        PreferenceChip(text = "Typical week: casual", singleLineTruncate = true)
                    }
                }
            }
        }

        // Settings rows
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surface)
                    .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                    .then(if (fixesEnabled) Modifier.navigationBarsPadding() else Modifier)
            ) {
                ProfileSettingRow(
                    title = "App language",
                    value = language,
                    onClick = onToggleLanguage
                )
                ScopedFloorLine(alpha = 0.4f)
                ProfileSettingRow(
                    title = "Appearance",
                    value = if (darkTheme) "Studio Dark" else "Editorial Paper",
                    onClick = onToggleTheme
                )
                ScopedFloorLine(alpha = 0.4f)
                ProfileSettingRow(
                    title = "Try-on photo",
                    value = tryOnStatus,
                    onClick = onPickTryOnPhoto
                )
            }
        }
    }

    if (showAddFactDialog) {
        AlertDialog(
            onDismissRequest = { showAddFactDialog = false },
            containerColor = palette.surface,
            title = {
                Text("Tell AIRA something", style = AttiraTypography.CardTitle, color = palette.ink)
            },
            text = {
                OutlinedTextField(
                    value = newFactText,
                    onValueChange = { newFactText = it },
                    placeholder = { Text("e.g., Prefers linen in summer") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val trimmed = newFactText.trim()
                    if (trimmed.isNotEmpty()) onAddKnownFact(trimmed)
                    newFactText = ""
                    showAddFactDialog = false
                }) {
                    Text("Save", color = palette.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddFactDialog = false }) {
                    Text("Cancel", color = palette.inkMuted)
                }
            }
        )
    }
}

@Composable
private fun PreferenceChip(
    text: String,
    singleLineTruncate: Boolean
) {
    val palette = LocalAttiraPalette.current
    Text(
        text = text,
        style = AttiraTypography.Body.copy(fontSize = 14.sp),
        color = palette.ink,
        textAlign = TextAlign.Center,
        maxLines = if (singleLineTruncate) 1 else 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(palette.surfaceElevated)
            .border(1.dp, palette.border, RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 9.dp)
    )
}

@Composable
private fun ProfileSettingRow(
    title: String,
    value: String,
    onClick: () -> Unit
) {
    val palette = LocalAttiraPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = AttiraTypography.Body.copy(fontWeight = FontWeight.Medium),
            color = palette.ink,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = AttiraTypography.Body.copy(fontSize = 14.sp),
            color = palette.inkMuted
        )
        Spacer(modifier = Modifier.width(6.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = palette.inkMuted,
            modifier = Modifier.size(18.dp)
        )
    }
}
