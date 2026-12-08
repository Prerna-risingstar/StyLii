package com.outfits.attira.fixed.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.outfits.attira.fixed.model.AttiraSampleData
import com.outfits.attira.fixed.model.GarmentItem
import com.outfits.attira.fixed.ui.components.GarmentWithReflection
import com.outfits.attira.fixed.ui.components.ScopedFloorLine
import com.outfits.attira.fixed.ui.theme.AttiraTypography
import com.outfits.attira.fixed.ui.theme.LocalAttiraPalette
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Composable
fun StylistScreen(
    fixesEnabled: Boolean,
    savedCount: Int,
    wardrobeCount: Int,
    wardrobePreviewPieces: List<GarmentItem> = emptyList(),
    savedPreviewPieces: List<GarmentItem> = emptyList(),
    lastChatPreviewPieces: List<GarmentItem> = emptyList(),
    latestSavedTitle: String? = null,
    attachedPiece: GarmentItem? = null,
    onClearAttachedPiece: () -> Unit = {},
    onOpenDrawer: () -> Unit = {},
    onOpenLastChat: () -> Unit,
    onOpenSaved: () -> Unit,
    onOpenWardrobe: () -> Unit,
    onAttachClick: () -> Unit,
    onSendPrompt: (String, GarmentItem?) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAttiraPalette.current
    var promptText by remember(attachedPiece?.id) {
        mutableStateOf(if (attachedPiece != null) "Style it" else "")
    }

    LaunchedEffect(attachedPiece?.id) {
        if (attachedPiece != null && promptText.isBlank()) {
            promptText = "Style it"
        }
    }

    val liveDateHeader = remember {
        val fmt = SimpleDateFormat("EEEE · d MMMM", Locale.ENGLISH)
        fmt.format(Calendar.getInstance().time).uppercase(Locale.ENGLISH)
    }
    val timeGreeting = remember {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when {
            hour < 12 -> "Good morning,\nPrerna."
            hour < 17 -> "Good afternoon,\nPrerna."
            else -> "Good evening,\nPrerna."
        }
    }

    val topPreviewPieces = remember(lastChatPreviewPieces) {
        if (lastChatPreviewPieces.isNotEmpty()) lastChatPreviewPieces.take(3)
        else AttiraSampleData.garments.take(3)
    }
    val resolvedSavedPreview = remember(savedPreviewPieces) {
        if (savedPreviewPieces.isNotEmpty()) savedPreviewPieces.take(3)
        else AttiraSampleData.garments.take(3)
    }
    val resolvedWardrobePreview = remember(wardrobePreviewPieces) {
        if (wardrobePreviewPieces.isNotEmpty()) {
            wardrobePreviewPieces.take(3)
        } else {
            listOf(
                AttiraSampleData.garments[1],
                AttiraSampleData.garments[7],
                AttiraSampleData.garments[9]
            )
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Editorial top bar with drawer trigger + centered AIRA header
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 2.dp)
        ) {
            IconButton(
                onClick = onOpenDrawer,
                modifier = Modifier.align(Alignment.CenterStart)
            ) {
                Icon(
                    imageVector = Icons.Default.Menu,
                    contentDescription = "Conversation history",
                    tint = palette.ink
                )
            }
            Text(
                text = "AIRA",
                style = AttiraTypography.MicroLabel.copy(
                    fontSize = 13.sp,
                    letterSpacing = 2.2.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = palette.ink,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val composerOverlapOffset = if (fixesEnabled) 0.dp else (-46).dp
            val cardHeight: Dp = if (fixesEnabled) {
                val estimatedGreetingHeight = 148.dp
                val availableForRows = (maxHeight - estimatedGreetingHeight - 28.dp)
                (availableForRows / 2).coerceIn(156.dp, 210.dp)
            } else {
                238.dp
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .offset(y = composerOverlapOffset),
                contentPadding = PaddingValues(
                    start = 18.dp,
                    end = 18.dp,
                    top = 4.dp,
                    bottom = if (fixesEnabled) 14.dp else 0.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        palette.warmGlow.copy(alpha = 0.55f),
                                        Color.Transparent
                                    )
                                )
                            )
                            .padding(top = 4.dp, bottom = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = liveDateHeader,
                                style = AttiraTypography.MicroLabel,
                                color = palette.inkMuted
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = timeGreeting,
                                style = AttiraTypography.DisplayLarge.copy(
                                    fontStyle = FontStyle.Italic,
                                    fontSize = 33.sp,
                                    lineHeight = 38.sp
                                ),
                                color = palette.ink,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "What are we dressing for?",
                                style = AttiraTypography.Body.copy(
                                    fontSize = 15.sp,
                                    fontStyle = FontStyle.Italic
                                ),
                                color = palette.inkMuted,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                // Row 1: Continue (3-piece shelf) + From Saved (3-piece shelf, matching Attira Dev)
                item {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            ShelfStartCard(
                                eyebrow = "CONTINUE",
                                title = "Your last chat",
                                subtitle = "Today · 3 looks",
                                pieces = topPreviewPieces,
                                showScopedFloorLine = fixesEnabled,
                                buggyHalo = !fixesEnabled,
                                height = cardHeight,
                                onClick = onOpenLastChat,
                                modifier = Modifier.weight(1f)
                            )
                            ShelfStartCard(
                                eyebrow = "FROM SAVED",
                                title = latestSavedTitle ?: "My look",
                                subtitle = "$savedCount saved",
                                pieces = resolvedSavedPreview,
                                showScopedFloorLine = fixesEnabled,
                                buggyHalo = !fixesEnabled,
                                height = cardHeight,
                                onClick = onOpenSaved,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (!fixesEnabled) {
                            ScopedFloorLine(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .offset(y = (-8).dp)
                            )
                        }
                    }
                }

                // Row 2: Your Wardrobe (3-piece shelf) + Dynamic Starter Card
                item {
                    val newestPiece = wardrobePreviewPieces.firstOrNull { it.photoUri != null }
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            ShelfStartCard(
                                eyebrow = "YOUR WARDROBE",
                                title = "Start from a piece",
                                subtitle = "$wardrobeCount pieces · $wardrobeCount new",
                                pieces = resolvedWardrobePreview,
                                showScopedFloorLine = fixesEnabled,
                                buggyHalo = !fixesEnabled,
                                height = cardHeight,
                                onClick = onOpenWardrobe,
                                modifier = Modifier.weight(1f)
                            )
                            PromptStartCard(
                                eyebrow = if (newestPiece != null) "NEW THIS WEEK" else "ANY TIME",
                                prompt = if (newestPiece != null) {
                                    "Style the piece I just added."
                                } else {
                                    "Help me wear something I own in a new way."
                                },
                                height = cardHeight,
                                onClick = {
                                    if (newestPiece != null) {
                                        onSendPrompt("Style my ${newestPiece.name.lowercase()}", newestPiece)
                                    } else {
                                        onSendPrompt("Help me wear something I own in a new way.", null)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (!fixesEnabled) {
                            ScopedFloorLine(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .offset(y = (-8).dp)
                            )
                        }
                    }
                }
            }
        }

        // Composer docked cleanly above TabDock with optional Attached Piece Chip (`aira-wardrobe-context`)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(palette.surfaceElevated)
                .border(1.dp, palette.border, RoundedCornerShape(26.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            if (attachedPiece != null) {
                Row(
                    modifier = Modifier
                        .padding(start = 4.dp, bottom = 8.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.surface)
                        .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GarmentWithReflection(
                        garment = attachedPiece,
                        size = 28.dp,
                        reflectionHeight = 0.dp
                    )
                    Text(
                        text = attachedPiece.name,
                        style = AttiraTypography.Body.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                        color = palette.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Remove ${attachedPiece.name}",
                        tint = palette.inkMuted,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable(onClick = onClearAttachedPiece)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(palette.surface)
                        .clickable { onAttachClick() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Attach piece",
                        tint = palette.ink,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Box(modifier = Modifier.weight(1f)) {
                    if (promptText.isEmpty()) {
                        Text(
                            text = if (attachedPiece != null) {
                                "Ask AIRA about your ${attachedPiece.name.lowercase()}"
                            } else {
                                "Ask AIRA anything"
                            },
                            style = AttiraTypography.Body,
                            color = palette.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = promptText,
                        onValueChange = { promptText = it },
                        textStyle = AttiraTypography.Body.copy(color = palette.ink),
                        cursorBrush = SolidColor(palette.accent),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                val canSend = promptText.isNotBlank() || attachedPiece != null
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(if (canSend) palette.accent else palette.railBar.copy(alpha = 0.55f))
                        .clickable {
                            val query = promptText.trim().ifEmpty {
                                attachedPiece?.let { "Style my ${it.name.lowercase()}" }
                                    ?: "Help me plan tomorrow's outfit."
                            }
                            promptText = ""
                            onSendPrompt(query, attachedPiece)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.ArrowUpward,
                        contentDescription = "Send to AIRA",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ShelfStartCard(
    eyebrow: String,
    title: String,
    subtitle: String,
    pieces: List<GarmentItem>,
    showScopedFloorLine: Boolean,
    buggyHalo: Boolean,
    height: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAttiraPalette.current

    Column(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(18.dp))
            .background(palette.surface)
            .border(1.dp, palette.border, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Bottom
            ) {
                pieces.forEach { piece ->
                    GarmentWithReflection(
                        garment = piece,
                        size = 44.dp,
                        reflectionHeight = 12.dp,
                        buggyReflectionHalo = buggyHalo
                    )
                }
            }
            if (showScopedFloorLine) {
                ScopedFloorLine(alpha = 0.6f)
            }
        }

        Column {
            Text(
                text = eyebrow,
                style = AttiraTypography.MicroLabel.copy(fontSize = 10.sp),
                color = palette.inkMuted,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = title,
                style = AttiraTypography.CardTitle.copy(fontSize = 16.sp, lineHeight = 20.sp),
                color = palette.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = AttiraTypography.Body.copy(fontSize = 12.sp),
                color = palette.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PromptStartCard(
    eyebrow: String,
    prompt: String,
    height: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAttiraPalette.current

    Column(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(18.dp))
            .background(palette.surface)
            .border(1.dp, palette.border, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Text(
                text = eyebrow,
                style = AttiraTypography.MicroLabel.copy(fontSize = 10.sp),
                color = palette.inkMuted,
                maxLines = 2
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = prompt,
                style = AttiraTypography.CardTitle.copy(
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    fontStyle = FontStyle.Italic
                ),
                color = palette.ink,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Ask AIRA",
                style = AttiraTypography.Body.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                color = palette.inkMuted
            )
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(palette.accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowUpward,
                    contentDescription = "Ask AIRA",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
