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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.outfits.attira.fixed.model.GarmentCategory
import com.outfits.attira.fixed.model.GarmentItem
import com.outfits.attira.fixed.model.WardrobeColor
import com.outfits.attira.fixed.ui.components.GarmentWithReflection
import com.outfits.attira.fixed.ui.components.ScopedFloorLine
import com.outfits.attira.fixed.ui.theme.AttiraTypography
import com.outfits.attira.fixed.ui.theme.LocalAttiraPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WardrobeScreen(
    fixesEnabled: Boolean,
    garments: List<GarmentItem>,
    onMixALook: () -> Unit,
    onMixWithPiece: (GarmentItem) -> Unit = { onMixALook() },
    onStylePiece: (GarmentItem) -> Unit = { onMixALook() },
    onTakePhotoClick: () -> Unit = {},
    onUpdatePiece: (GarmentItem) -> Unit = {},
    onDeletePiece: (GarmentItem) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = LocalAttiraPalette.current
    var isGridView by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedColor by remember { mutableStateOf<WardrobeColor?>(null) }
    var inspectedPieceId by remember { mutableStateOf<String?>(null) }

    val orderedSwatches by remember {
        derivedStateOf {
            WardrobeColor.entries.sortedByDescending { color ->
                garments.count { !it.isHangingUp && it.colorName == color }
            }
        }
    }

    val hangingCount by remember {
        derivedStateOf { garments.count { it.isHangingUp } }
    }

    val filtered by remember(searchQuery, selectedColor) {
        derivedStateOf {
            garments.filter { item ->
                val matchesColor = selectedColor == null || item.colorName == selectedColor
                val matchesText = searchQuery.isBlank() ||
                    item.name.contains(searchQuery, ignoreCase = true) ||
                    item.category.label.contains(searchQuery, ignoreCase = true)
                matchesColor && matchesText
            }
        }
    }

    val browsablePieces by remember {
        derivedStateOf { filtered.filter { !it.isHangingUp } }
    }
    val inspectedIndex by remember(inspectedPieceId) {
        derivedStateOf {
            inspectedPieceId?.let { id -> browsablePieces.indexOfFirst { it.id == id } } ?: -1
        }
    }
    val inspectedPiece = browsablePieces.getOrNull(inspectedIndex)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) searchQuery = ""
                    }) {
                        Icon(
                            imageVector = if (searchOpen) Icons.Default.Close else Icons.Default.Search,
                            contentDescription = "Search wardrobe",
                            tint = palette.ink
                        )
                    }
                    IconButton(onClick = onTakePhotoClick) {
                        Icon(
                            imageVector = Icons.Default.PhotoCamera,
                            contentDescription = "Take outfit photo",
                            tint = palette.inkMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Text(
                    text = "N°${garments.size} · MADE FOR ONE",
                    style = AttiraTypography.MicroLabel,
                    color = palette.inkMuted
                )

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.border, RoundedCornerShape(18.dp))
                        .padding(3.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(15.dp))
                            .background(if (!isGridView) palette.ink else palette.surfaceElevated)
                            .clickable { isGridView = false }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Checkroom,
                            contentDescription = "Closet view",
                            tint = if (!isGridView) palette.paper else palette.inkMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(15.dp))
                            .background(if (isGridView) palette.ink else palette.surfaceElevated)
                            .clickable { isGridView = true }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.GridView,
                            contentDescription = "Grid view",
                            tint = if (isGridView) palette.paper else palette.inkMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        if (searchOpen) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        textStyle = AttiraTypography.Body.copy(color = palette.ink),
                        cursorBrush = SolidColor(palette.accent),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { inner ->
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search tops, jeans, sandals…",
                                    style = AttiraTypography.Body,
                                    color = palette.inkMuted
                                )
                            }
                            inner()
                        }
                    )
                }
            }
        }

        item {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 14.dp)
            ) {
                Text(
                    text = "Your rail",
                    style = AttiraTypography.DisplayLarge.copy(fontStyle = FontStyle.Italic),
                    color = palette.ink
                )
                if (hangingCount > 0) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (hangingCount == 1) "1 piece being hung up…" else "$hangingCount pieces being hung up…",
                        style = AttiraTypography.MicroLabel.copy(fontSize = 11.sp),
                        color = palette.accent
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))

                // Square color swatches dynamically ordered by wardrobe count (Attira Dev Page 2)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    orderedSwatches.forEach { color ->
                        val isSelected = selectedColor == color
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(color.swatch)
                                    .border(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) palette.ink else palette.border,
                                        shape = RoundedCornerShape(6.dp)
                                    )
                                    .clickable {
                                        selectedColor = if (isSelected) null else color
                                    }
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Box(
                                modifier = Modifier
                                    .size(width = 22.dp, height = 5.dp)
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(color.swatch.copy(alpha = 0.28f), Color.Transparent)
                                        )
                                    )
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Crimson "Mix a look" pill with ambient glow -> opens Fitting Room
                Row(
                    modifier = Modifier
                        .shadow(12.dp, RoundedCornerShape(24.dp), ambientColor = palette.accent, spotColor = palette.accent)
                        .clip(RoundedCornerShape(24.dp))
                        .background(palette.accent)
                        .clickable(onClick = onMixALook)
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.SwapHoriz,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Mix a look",
                        style = AttiraTypography.Body.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White
                    )
                }
            }
        }

        if (isGridView) {
            val rows = filtered.chunked(2)
            items(
                count = rows.size,
                key = { rowIdx -> rows[rowIdx].joinToString("|") { it.id } }
            ) { rowIdx ->
                val pair = rows[rowIdx]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    pair.forEach { piece ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(palette.surface)
                                .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                                .clickable { if (!piece.isHangingUp) inspectedPieceId = piece.id }
                                .padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            GarmentWithReflection(
                                garment = piece,
                                size = 90.dp,
                                reflectionHeight = 16.dp,
                                buggyReflectionHalo = !fixesEnabled
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = piece.name,
                                style = AttiraTypography.Body.copy(fontWeight = FontWeight.Medium),
                                color = palette.ink,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = if (piece.isHangingUp) "Hanging it up…" else piece.category.label,
                                style = AttiraTypography.MicroLabel.copy(fontSize = 10.sp),
                                color = if (piece.isHangingUp) palette.accent else palette.inkMuted
                            )
                        }
                    }
                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }
        } else {
            GarmentCategory.entries.forEach { category ->
                val categoryItems = filtered.filter { it.category == category }
                if (categoryItems.isNotEmpty()) {
                    item(key = category.name) {
                        ClosetRailSection(
                            category = category,
                            items = categoryItems,
                            fixesEnabled = fixesEnabled,
                            onPieceClick = {
                                if (!it.isHangingUp) inspectedPieceId = it.id
                            }
                        )
                    }
                }
            }
        }
    }

    if (inspectedPiece != null && inspectedIndex >= 0) {
        WardrobePieceDetailSheet(
            piece = inspectedPiece,
            pieceIndex = inspectedIndex,
            totalCount = browsablePieces.size,
            fixesEnabled = fixesEnabled,
            onDismiss = { inspectedPieceId = null },
            onPrevPiece = {
                if (browsablePieces.size > 1) {
                    val prev = (inspectedIndex - 1 + browsablePieces.size) % browsablePieces.size
                    inspectedPieceId = browsablePieces[prev].id
                }
            },
            onNextPiece = {
                if (browsablePieces.size > 1) {
                    val next = (inspectedIndex + 1) % browsablePieces.size
                    inspectedPieceId = browsablePieces[next].id
                }
            },
            onMixWithIt = {
                inspectedPieceId = null
                onMixWithPiece(inspectedPiece)
            },
            onStylePiece = {
                inspectedPieceId = null
                onStylePiece(inspectedPiece)
            },
            onUpdatePiece = onUpdatePiece,
            onDeletePiece = { target ->
                inspectedPieceId = null
                onDeletePiece(target)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WardrobePieceDetailSheet(
    piece: GarmentItem,
    pieceIndex: Int,
    totalCount: Int,
    fixesEnabled: Boolean,
    onDismiss: () -> Unit,
    onPrevPiece: () -> Unit,
    onNextPiece: () -> Unit,
    onMixWithIt: () -> Unit,
    onStylePiece: () -> Unit,
    onUpdatePiece: (GarmentItem) -> Unit,
    onDeletePiece: (GarmentItem) -> Unit
) {
    val palette = LocalAttiraPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showingUserPhoto by remember(piece.id) { mutableStateOf(piece.useOriginalAsDefault) }
    var editing by remember(piece.id) { mutableStateOf(false) }
    var draftName by remember(piece.id, piece.name) { mutableStateOf(piece.name) }
    var draftCategory by remember(piece.id, piece.category) { mutableStateOf(piece.category) }
    var draftColor by remember(piece.id, piece.colorName) { mutableStateOf(piece.colorName) }

    val hasOriginalPhoto = piece.originalPhotoUri != null
    val previewPiece = remember(piece, showingUserPhoto) {
        piece.copy(useOriginalAsDefault = showingUserPhoto)
    }
    val showHanger = piece.category != GarmentCategory.SHOES

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.surface,
        contentColor = palette.ink
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Attira Dev Page 6 Header: CLOSE | THE RAIL · 1 OF N
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "CLOSE",
                    style = AttiraTypography.MicroLabel,
                    color = palette.inkMuted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss)
                        .padding(vertical = 4.dp, horizontal = 2.dp)
                )
                Text(
                    text = "THE RAIL · ${pieceIndex + 1} OF $totalCount",
                    style = AttiraTypography.MicroLabel,
                    color = palette.inkMuted
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (hasOriginalPhoto) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .clickable { showingUserPhoto = false }
                            .padding(vertical = 6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Wardrobe image",
                                style = AttiraTypography.Body.copy(fontWeight = FontWeight.Medium),
                                color = if (!showingUserPhoto) palette.ink else palette.inkMuted
                            )
                            if (!piece.useOriginalAsDefault) {
                                Text(
                                    text = "Default",
                                    style = AttiraTypography.MicroLabel.copy(fontSize = 9.sp),
                                    color = palette.inkMuted,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(palette.surfaceElevated)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .width(120.dp)
                                .height(2.dp)
                                .background(if (!showingUserPhoto) palette.accent else palette.surface)
                        )
                    }

                    Column(
                        modifier = Modifier
                            .clickable { showingUserPhoto = true }
                            .padding(vertical = 6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Your photo",
                                style = AttiraTypography.Body.copy(fontWeight = FontWeight.Medium),
                                color = if (showingUserPhoto) palette.ink else palette.inkMuted
                            )
                            if (piece.useOriginalAsDefault) {
                                Text(
                                    text = "Default",
                                    style = AttiraTypography.MicroLabel.copy(fontSize = 9.sp),
                                    color = palette.inkMuted,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(palette.surfaceElevated)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .width(84.dp)
                                .height(2.dp)
                                .background(if (showingUserPhoto) palette.accent else palette.surface)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            // Stage with brass rail, `<` / `>` piece switchers, mirrored reflection, and color accent bar
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (showHanger) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .offset(y = 2.5.dp)
                            .height(4.dp)
                            .background(
                                Brush.verticalGradient(
                                    listOf(palette.inkMuted.copy(alpha = 0.5f), palette.railBar, palette.border)
                                )
                            )
                    )
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.border, CircleShape)
                        .clickable(enabled = totalCount > 1, onClick = onPrevPiece)
                        .alpha(if (totalCount > 1) 1f else 0.35f),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.ChevronLeft,
                        contentDescription = "Previous piece",
                        tint = palette.ink,
                        modifier = Modifier.size(20.dp)
                    )
                }

                GarmentWithReflection(
                    garment = previewPiece,
                    size = 180.dp,
                    reflectionHeight = 28.dp,
                    showHanger = showHanger,
                    buggyReflectionHalo = !fixesEnabled
                )

                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.border, CircleShape)
                        .clickable(enabled = totalCount > 1, onClick = onNextPiece)
                        .alpha(if (totalCount > 1) 1f else 0.35f),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = "Next piece",
                        tint = palette.ink,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            ScopedFloorLine(alpha = 0.65f)
            // Colored accent bar matching garment color (Attira Dev Page 6)
            Box(
                modifier = Modifier
                    .padding(top = 6.dp)
                    .width(42.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(piece.fabricColor)
            )

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = piece.name,
                style = AttiraTypography.DisplayLarge.copy(
                    fontSize = 26.sp,
                    fontStyle = FontStyle.Italic
                ),
                color = palette.ink,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Added to rail · ${piece.category.label.lowercase().replaceFirstChar { it.uppercase() }}",
                style = AttiraTypography.Body.copy(fontSize = 13.sp),
                color = palette.inkMuted
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "WHAT AIRA SEES",
                style = AttiraTypography.MicroLabel,
                color = palette.inkMuted
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(piece.colorName.swatch)
                        .border(1.dp, palette.border, RoundedCornerShape(4.dp))
                )
                Text(
                    text = "${piece.colorName.displayName} · " +
                        "${piece.category.label.lowercase().replaceFirstChar { it.uppercase() }} · " +
                        "${piece.styleTag} · ${piece.fabricTag}",
                    style = AttiraTypography.Body.copy(fontSize = 14.sp),
                    color = palette.ink
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Dual Pills: Crimson "Mix with it" + Outlined "Style with AIRA"
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .shadow(10.dp, RoundedCornerShape(26.dp), ambientColor = palette.accent, spotColor = palette.accent)
                        .clip(RoundedCornerShape(26.dp))
                        .background(palette.accent)
                        .clickable(onClick = onMixWithIt)
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Mix with it",
                        style = AttiraTypography.Body.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(26.dp))
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.border, RoundedCornerShape(26.dp))
                        .clickable(onClick = onStylePiece)
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Style with AIRA",
                        style = AttiraTypography.Body.copy(fontWeight = FontWeight.Medium),
                        color = palette.ink
                    )
                }
            }

            if (editing) {
                Spacer(modifier = Modifier.height(14.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = draftName,
                        onValueChange = { draftName = it },
                        label = { Text("Piece name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GarmentCategory.entries.forEach { cat ->
                            val selected = draftCategory == cat
                            Text(
                                text = cat.label,
                                style = AttiraTypography.MicroLabel.copy(fontSize = 10.sp),
                                color = if (selected) palette.paper else palette.ink,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) palette.ink else palette.surface)
                                    .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                                    .clickable { draftCategory = cat }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WardrobeColor.entries.forEach { c ->
                            val selected = draftColor == c
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(c.swatch)
                                    .border(
                                        width = if (selected) 2.5.dp else 1.dp,
                                        color = if (selected) palette.accent else palette.border,
                                        shape = RoundedCornerShape(6.dp)
                                    )
                                    .clickable { draftColor = c }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
                    ) {
                        if (hasOriginalPhoto) {
                            Text(
                                text = if (piece.useOriginalAsDefault) "Use cutout" else "Use my photo",
                                style = AttiraTypography.Body.copy(fontSize = 13.sp),
                                color = palette.inkMuted,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(palette.surface)
                                    .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                                    .clickable {
                                        val nextDefault = !piece.useOriginalAsDefault
                                        showingUserPhoto = nextDefault
                                        onUpdatePiece(piece.copy(useOriginalAsDefault = nextDefault))
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                        Text(
                            text = "Save details",
                            style = AttiraTypography.Body.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.paper,
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(palette.ink)
                                .clickable {
                                    onUpdatePiece(
                                        piece.copy(
                                            name = draftName.ifBlank { piece.name },
                                            category = draftCategory,
                                            colorName = draftColor,
                                            fabricColor = draftColor.swatch
                                        )
                                    )
                                    editing = false
                                }
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 3 editorial action rows matching Attira Dev Page 6
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surfaceElevated)
                    .border(1.dp, palette.border, RoundedCornerShape(16.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { editing = !editing }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Picture and details",
                        style = AttiraTypography.Body.copy(fontWeight = FontWeight.Medium),
                        color = palette.ink,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = palette.inkMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
                ScopedFloorLine(alpha = 0.4f)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (hasOriginalPhoto) {
                                val nextDefault = !piece.useOriginalAsDefault
                                showingUserPhoto = nextDefault
                                onUpdatePiece(piece.copy(useOriginalAsDefault = nextDefault))
                            } else {
                                editing = true
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Something wrong with this piece?",
                        style = AttiraTypography.Body,
                        color = palette.inkMuted,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (hasOriginalPhoto) "Switch photo" else "Fix",
                        style = AttiraTypography.MicroLabel.copy(fontSize = 10.sp),
                        color = palette.ink
                    )
                }
                ScopedFloorLine(alpha = 0.4f)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onDeletePiece(piece) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Remove from closet",
                        style = AttiraTypography.Body.copy(fontWeight = FontWeight.Medium),
                        color = palette.accent
                    )
                }
            }
        }
    }
}

@Composable
private fun ClosetRailSection(
    category: GarmentCategory,
    items: List<GarmentItem>,
    fixesEnabled: Boolean,
    onPieceClick: (GarmentItem) -> Unit
) {
    val palette = LocalAttiraPalette.current
    val showHangers = category != GarmentCategory.SHOES

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = category.label, style = AttiraTypography.MicroLabel, color = palette.inkMuted)
            Text(text = items.size.toString(), style = AttiraTypography.MicroLabel, color = palette.inkMuted)
        }

        Spacer(modifier = Modifier.height(8.dp))

        Box(modifier = Modifier.fillMaxWidth()) {
            if (showHangers) {
                val railYOffset = if (!fixesEnabled && category == GarmentCategory.BOTTOMS) 14.dp else 2.5.dp
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset(y = railYOffset)
                        .height(4.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    palette.inkMuted.copy(alpha = 0.55f),
                                    palette.railBar,
                                    palette.border
                                )
                            )
                        )
                )
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(items, key = { it.id }) { piece ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(106.dp)
                            .clickable { onPieceClick(piece) }
                    ) {
                        GarmentWithReflection(
                            garment = piece,
                            size = 92.dp,
                            reflectionHeight = 16.dp,
                            showHanger = showHangers,
                            buggyReflectionHalo = !fixesEnabled
                        )
                    }
                }
            }
        }

        ScopedFloorLine(alpha = 0.7f)
    }
}
