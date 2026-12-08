package com.outfits.attira.fixed.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.outfits.attira.fixed.model.SavedOutfit
import com.outfits.attira.fixed.ui.components.GarmentWithReflection
import com.outfits.attira.fixed.ui.components.ScopedFloorLine
import com.outfits.attira.fixed.ui.theme.AttiraTypography
import com.outfits.attira.fixed.ui.theme.LocalAttiraPalette

@Composable
fun SavedScreen(
    fixesEnabled: Boolean,
    outfits: List<SavedOutfit>,
    onOpenOutfit: (SavedOutfit) -> Unit,
    onRemoveOutfit: (SavedOutfit) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = LocalAttiraPalette.current

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = "Saved",
                style = AttiraTypography.DisplayLarge,
                color = palette.ink
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "DECEMBER 2026",
                    style = AttiraTypography.MicroLabel,
                    color = palette.inkMuted
                )
                Text(
                    text = "${outfits.size} ${if (outfits.size == 1) "LOOK" else "LOOKS"}",
                    style = AttiraTypography.MicroLabel,
                    color = palette.inkMuted
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            ScopedFloorLine(alpha = 0.5f)
        }

        if (outfits.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "No saved looks yet",
                        style = AttiraTypography.CardTitle,
                        color = palette.ink
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Ask AIRA to style a look and tap Save to keep it here.",
                        style = AttiraTypography.Body.copy(fontSize = 13.sp),
                        color = palette.inkMuted
                    )
                }
            }
        } else {
            val rows = outfits.chunked(2)
            items(
                count = rows.size,
                key = { idx -> rows[idx].joinToString("|") { it.id } }
            ) { idx ->
                val pair = rows[idx]
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    pair.forEach { outfit ->
                        SavedOutfitCard(
                            outfit = outfit,
                            buggyHalo = !fixesEnabled,
                            onClick = { onOpenOutfit(outfit) },
                            onRemove = { onRemoveOutfit(outfit) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SavedOutfitCard(
    outfit: SavedOutfit,
    buggyHalo: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAttiraPalette.current

    Column(
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(palette.surface)
                .border(1.dp, palette.border, RoundedCornerShape(16.dp))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                outfit.pieces.forEach { piece ->
                    GarmentWithReflection(
                        garment = piece,
                        size = 46.dp,
                        reflectionHeight = 6.dp,
                        buggyReflectionHalo = buggyHalo
                    )
                }
                ScopedFloorLine(alpha = 0.6f)
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(palette.surfaceElevated.copy(alpha = 0.9f))
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Remove saved look",
                    tint = palette.inkMuted,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = outfit.title,
            style = AttiraTypography.CardTitle.copy(fontSize = 17.sp),
            color = palette.ink
        )
        Text(
            text = outfit.dateLabel,
            style = AttiraTypography.Body.copy(fontSize = 13.sp),
            color = palette.inkMuted
        )
    }
}
