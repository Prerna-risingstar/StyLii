package com.outfits.attira.fixed.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.outfits.attira.fixed.model.ChatTurn
import com.outfits.attira.fixed.model.GarmentItem
import com.outfits.attira.fixed.model.SavedOutfit
import com.outfits.attira.fixed.ui.components.GarmentWithReflection
import com.outfits.attira.fixed.ui.components.ScopedFloorLine
import com.outfits.attira.fixed.ui.theme.AttiraTypography
import com.outfits.attira.fixed.ui.theme.LocalAttiraPalette
import kotlinx.coroutines.launch

/**
 * AIRA Stylist Conversation screen upgraded with Attira Dev Page 10 features:
 * - Verdict pill (`● Works` / `● Fresh mix`) above AIRA's editorial headline
 * - 2-column paired garment cards + full look stage (`Save`, `Try on`, `Mix`, `Swap`)
 * - `AIRA's next steps` cream suggestion pill + segmented Thumbs-Up / Thumbs-Down feedback bar
 * - Attached piece context chip inside composer dock
 */
@Composable
fun ConversationScreen(
    fixesEnabled: Boolean,
    turns: List<ChatTurn>,
    isThinking: Boolean = false,
    attachedPiece: GarmentItem? = null,
    onClearAttachedPiece: () -> Unit = {},
    onAttachClick: () -> Unit = {},
    onBack: () -> Unit,
    onSaveOutfit: (SavedOutfit) -> Unit,
    onSwapPiece: (String) -> String,
    onTryOnLook: (List<GarmentItem>) -> Unit = {},
    onOpenFittingRoom: (List<GarmentItem>) -> Unit = {},
    onViewSaved: () -> Unit,
    onSendFollowUp: (String, GarmentItem?) -> Unit
) {
    val palette = LocalAttiraPalette.current
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    val votes = remember { mutableStateMapOf<String, Int>() } // 1 = up, -1 = down

    LaunchedEffect(turns.size, isThinking) {
        if (turns.isNotEmpty()) {
            listState.animateScrollToItem((turns.size + if (isThinking) 1 else 0).coerceAtLeast(1) - 1)
        }
    }

    val latestReply = turns.lastOrNull { !it.fromUser }
    val nextStepChips = remember(latestReply?.id, latestReply?.nextSteps) {
        latestReply?.nextSteps?.takeIf { it.isNotEmpty() }
            ?: listOf("Put it together", "Add a layer", "Make it evening ready")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.paper)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.paper)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = palette.ink
                    )
                }
                Text(
                    text = "AIRA",
                    style = AttiraTypography.CardTitle,
                    color = palette.ink
                )
            }
            Text(
                text = "FOR CASUAL · ${turns.count { !it.fromUser }} LOOKS",
                style = AttiraTypography.MicroLabel,
                color = palette.inkMuted,
                modifier = Modifier
                    .padding(start = 16.dp, bottom = 4.dp)
                    .offset(y = if (fixesEnabled) 0.dp else (-18).dp)
            )
            ScopedFloorLine(alpha = 0.5f)
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(turns, key = { it.id }) { turn ->
                    if (turn.fromUser) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Text(
                                text = turn.text,
                                style = AttiraTypography.Body,
                                color = palette.ink,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(palette.surfaceElevated)
                                    .border(1.dp, palette.border, RoundedCornerShape(18.dp))
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(palette.surface)
                                .border(1.dp, palette.border, RoundedCornerShape(20.dp))
                                .padding(16.dp)
                        ) {
                            // Verdict pill (`● Works`) matching Attira Dev Page 10
                            val verdictLabel = turn.verdict ?: "Works"
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(palette.surfaceElevated)
                                    .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(palette.ink)
                                )
                                Text(
                                    text = verdictLabel,
                                    style = AttiraTypography.Body.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                                    color = palette.ink
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Text(
                                text = turn.text,
                                style = AttiraTypography.Body.copy(fontSize = 15.sp, lineHeight = 22.sp),
                                color = palette.ink
                            )
                            if (turn.lookPieces.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(14.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly
                                ) {
                                    turn.lookPieces.forEach { piece ->
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable { onOpenFittingRoom(turn.lookPieces) }
                                                .padding(vertical = 4.dp)
                                        ) {
                                            GarmentWithReflection(
                                                garment = piece,
                                                size = 70.dp,
                                                reflectionHeight = 14.dp
                                            )
                                        }
                                    }
                                }
                                ScopedFloorLine(alpha = 0.65f)
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = turn.lookTitle ?: "Curated Look",
                                    style = AttiraTypography.CardTitle.copy(fontStyle = FontStyle.Italic),
                                    color = palette.ink
                                )
                                Text(
                                    text = turn.lookPieces.joinToString(" · ") { it.name },
                                    style = AttiraTypography.Body.copy(fontSize = 13.sp),
                                    color = palette.inkMuted
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    LookActionButton(
                                        icon = Icons.Default.Bookmark,
                                        label = "Save",
                                        onClick = {
                                            onSaveOutfit(
                                                SavedOutfit(
                                                    id = "outfit_${System.currentTimeMillis()}",
                                                    title = turn.lookTitle ?: "Casual Look",
                                                    occasion = "Casual",
                                                    dateLabel = "Today",
                                                    pieces = turn.lookPieces
                                                )
                                            )
                                            scope.launch {
                                                val res = snackbarHostState.showSnackbar(
                                                    message = "Saved to your looks",
                                                    actionLabel = "View"
                                                )
                                                if (res == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                                                    onViewSaved()
                                                }
                                            }
                                        }
                                    )
                                    LookActionButton(
                                        icon = Icons.Default.Checkroom,
                                        label = "Try on",
                                        highlighted = true,
                                        onClick = { onTryOnLook(turn.lookPieces) }
                                    )
                                    LookActionButton(
                                        icon = Icons.Default.SwapHoriz,
                                        label = "Mix",
                                        onClick = { onOpenFittingRoom(turn.lookPieces) }
                                    )
                                    LookActionButton(
                                        icon = Icons.Default.SwapHoriz,
                                        label = "Swap",
                                        onClick = {
                                            val swapMsg = onSwapPiece(turn.id)
                                            scope.launch {
                                                snackbarHostState.showSnackbar(swapMsg)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                if (isThinking) {
                    item(key = "aira_thinking") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(palette.surface)
                                .border(1.dp, palette.border, RoundedCornerShape(20.dp))
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = palette.accent
                            )
                            Text(
                                text = "AIRA is styling with Gemini…",
                                style = AttiraTypography.Body.copy(fontSize = 14.sp),
                                color = palette.inkMuted
                            )
                        }
                    }
                }
            }

            if (fixesEnabled) {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        // AIRA's next steps cream chip + segmented Thumbs Up / Thumbs Down vote pill (Attira Dev Page 10)
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    nextStepChips.forEachIndexed { idx, chip ->
                        val isCreamHero = idx == 0
                        Text(
                            text = chip,
                            style = AttiraTypography.Body.copy(
                                fontSize = 13.sp,
                                fontWeight = if (isCreamHero) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (isCreamHero) palette.paper else palette.ink,
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (isCreamHero) palette.ink else palette.surfaceElevated)
                                .border(
                                    1.dp,
                                    if (isCreamHero) palette.ink else palette.border,
                                    RoundedCornerShape(18.dp)
                                )
                                .clickable { onSendFollowUp(chip, attachedPiece) }
                                .padding(horizontal = 13.dp, vertical = 8.dp)
                        )
                    }
                }

                // Segmented Thumbs Up / Thumbs Down pill
                val turnId = latestReply?.id ?: "latest"
                val currentVote = votes[turnId] ?: 0
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.border, RoundedCornerShape(18.dp)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clickable {
                                votes[turnId] = if (currentVote == 1) 0 else 1
                                scope.launch { snackbarHostState.showSnackbar("Feedback noted") }
                            }
                            .padding(horizontal = 11.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = if (currentVote == 1) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                            contentDescription = "Good reply",
                            tint = if (currentVote == 1) palette.success else palette.inkMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(16.dp)
                            .background(palette.border)
                    )
                    Box(
                        modifier = Modifier
                            .clickable {
                                votes[turnId] = if (currentVote == -1) 0 else -1
                                scope.launch { snackbarHostState.showSnackbar("Tell AIRA what to adjust") }
                            }
                            .padding(horizontal = 11.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = if (currentVote == -1) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown,
                            contentDescription = "Something was off",
                            tint = if (currentVote == -1) palette.accent else palette.inkMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (!fixesEnabled) {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }

        // Bottom reply composer dock with optional attached piece chip
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(palette.surfaceElevated)
                .border(1.dp, palette.border, RoundedCornerShape(26.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            if (attachedPiece != null) {
                Row(
                    modifier = Modifier
                        .padding(start = 4.dp, bottom = 6.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.surface)
                        .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GarmentWithReflection(
                        garment = attachedPiece,
                        size = 26.dp,
                        reflectionHeight = 0.dp
                    )
                    Text(
                        text = attachedPiece.name,
                        style = AttiraTypography.Body.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        color = palette.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Remove ${attachedPiece.name}",
                        tint = palette.inkMuted,
                        modifier = Modifier
                            .size(15.dp)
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
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(palette.surface)
                        .clickable(onClick = onAttachClick),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Attach piece",
                        tint = palette.ink,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (input.isEmpty()) {
                        Text(
                            text = if (attachedPiece != null) {
                                "Ask AIRA about your ${attachedPiece.name.lowercase()}"
                            } else {
                                "Reply to AIRA…"
                            },
                            style = AttiraTypography.Body,
                            color = palette.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = input,
                        onValueChange = { input = it },
                        textStyle = AttiraTypography.Body.copy(color = palette.ink),
                        cursorBrush = SolidColor(palette.accent),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(palette.accent)
                        .clickable {
                            val msg = input.trim().ifEmpty {
                                attachedPiece?.let { "Style it" } ?: ""
                            }
                            if (msg.isNotEmpty()) {
                                input = ""
                                onSendFollowUp(msg, attachedPiece)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.ArrowUpward,
                        contentDescription = "Send",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LookActionButton(
    icon: ImageVector,
    label: String,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    val palette = LocalAttiraPalette.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (highlighted) palette.accent else palette.surfaceElevated)
            .border(
                1.dp,
                if (highlighted) palette.accent else palette.border,
                RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (highlighted) Color.White else palette.ink,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = label,
            style = AttiraTypography.Body.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
            color = if (highlighted) Color.White else palette.ink
        )
    }
}
