package com.outfits.attira.fixed.ui.screens

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.outfits.attira.fixed.R
import com.outfits.attira.fixed.ml.ExtractedPiece
import com.outfits.attira.fixed.model.GarmentCategory
import com.outfits.attira.fixed.model.GarmentItem
import com.outfits.attira.fixed.model.GarmentShape
import com.outfits.attira.fixed.model.WardrobeColor
import com.outfits.attira.fixed.ui.components.GarmentWithReflection
import com.outfits.attira.fixed.ui.theme.AttiraTypography
import com.outfits.attira.fixed.ui.theme.LocalAttiraPalette
import java.io.File

object PhotoStorageHelper {
    fun createTempCameraUri(context: Context): Uri {
        val cameraDir = File(context.cacheDir, "camera").apply { mkdirs() }
        val photoFile = File(cameraDir, "capture_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            photoFile
        )
    }
}

/**
 * Matches Attira Dev's "Choose a photo" bottom sheet opened from the bottom `+` button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChoosePhotoSheet(
    onTakePhoto: () -> Unit,
    onChooseFromLibrary: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAttiraPalette.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        contentColor = palette.ink
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
        ) {
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(palette.surfaceElevated)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close",
                    tint = palette.ink
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "Choose a photo",
                style = AttiraTypography.DisplayMedium,
                color = palette.ink
            )

            Spacer(modifier = Modifier.height(18.dp))

            PhotoOptionCard(
                icon = Icons.Default.CameraAlt,
                title = "Take photo",
                subtitle = null,
                onClick = onTakePhoto
            )

            Spacer(modifier = Modifier.height(12.dp))

            PhotoOptionCard(
                icon = Icons.Default.PhotoLibrary,
                title = "Choose from library",
                subtitle = "Up to 6 photos at a time",
                onClick = onChooseFromLibrary
            )

            Spacer(modifier = Modifier.height(16.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(palette.surfaceElevated)
                    .border(1.dp, palette.border, RoundedCornerShape(24.dp))
                    .clickable(onClick = onDismiss)
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Cancel",
                    style = AttiraTypography.Body.copy(fontWeight = FontWeight.Medium),
                    color = palette.ink
                )
            }

            Spacer(modifier = Modifier.height(18.dp))
        }
    }
}

@Composable
private fun PhotoOptionCard(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    onClick: () -> Unit
) {
    val palette = LocalAttiraPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(palette.surfaceElevated)
            .border(1.dp, palette.border, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(palette.surface),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = palette.ink,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column {
            Text(
                text = title,
                style = AttiraTypography.Body.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium),
                color = palette.ink
            )
            if (subtitle != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = AttiraTypography.Body.copy(fontSize = 13.sp),
                    color = palette.inkMuted
                )
            }
        }
    }
}

@Composable
fun ExtractingGarmentsDialog() {
    val palette = LocalAttiraPalette.current
    AlertDialog(
        onDismissRequest = {},
        containerColor = palette.surface,
        title = {
            Text(
                text = "Extracting garments…",
                style = AttiraTypography.CardTitle,
                color = palette.ink
            )
        },
        text = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                CircularProgressIndicator(
                    color = palette.accent,
                    modifier = Modifier.size(28.dp),
                    strokeWidth = 2.6.dp
                )
                Text(
                    text = "Removing background & isolating clothing pieces cleanly for your rail.",
                    style = AttiraTypography.Body.copy(fontSize = 14.sp),
                    color = palette.inkMuted
                )
            }
        },
        confirmButton = {}
    )
}

/**
 * Review sheet showing the background-removed garment cutouts before hanging them on the rail.
 */
@Composable
fun ConfirmExtractedPiecesDialog(
    extractedPieces: List<ExtractedPiece>,
    onConfirm: (List<ExtractedPiece>) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAttiraPalette.current

    val editableList = remember(extractedPieces) {
        mutableStateListOf(*extractedPieces.toTypedArray())
    }
    val selectedFlags = remember(extractedPieces) {
        mutableStateListOf(*Array(extractedPieces.size) { true })
    }

    val studioBitmaps: List<ImageBitmap?> = remember(extractedPieces) {
        extractedPieces.map { piece ->
            runCatching {
                BitmapFactory.decodeFile(piece.pngPath)?.asImageBitmap()
            }.getOrNull()
        }
    }
    val rawBitmaps: List<ImageBitmap?> = remember(extractedPieces) {
        extractedPieces.map { piece ->
            runCatching {
                BitmapFactory.decodeFile(piece.originalCropPath)?.asImageBitmap()
            }.getOrNull()
        }
    }

    var previewOriginalIndex by remember(extractedPieces) { mutableStateOf<Int?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = {
            Text(
                text = if (extractedPieces.size == 1) "Extracted studio piece"
                else "${extractedPieces.size} studio pieces extracted",
                style = AttiraTypography.CardTitle,
                color = palette.ink
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                editableList.forEachIndexed { index, piece ->
                    val included = selectedFlags[index]
                    val activeBitmap = if (previewOriginalIndex == index) {
                        rawBitmaps.getOrNull(index)
                    } else {
                        studioBitmaps.getOrNull(index)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.surfaceElevated)
                            .border(
                                1.dp,
                                if (included) palette.accent else palette.border,
                                RoundedCornerShape(14.dp)
                            )
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(76.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.paper),
                                contentAlignment = Alignment.Center
                            ) {
                                activeBitmap?.let { bmp ->
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = piece.suggestedName,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .size(68.dp)
                                            .padding(4.dp)
                                    )
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                OutlinedTextField(
                                    value = piece.suggestedName,
                                    onValueChange = { updated ->
                                        editableList[index] = piece.copy(suggestedName = updated)
                                    },
                                    label = { Text("Piece name") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(if (included) palette.accent else palette.surface)
                                    .border(1.dp, palette.border, CircleShape)
                                    .clickable { selectedFlags[index] = !included },
                                contentAlignment = Alignment.Center
                            ) {
                                if (included) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Include",
                                        tint = palette.ink,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GarmentCategory.entries.forEach { cat ->
                                val selected = piece.category == cat
                                Text(
                                    text = cat.label,
                                    style = AttiraTypography.MicroLabel.copy(fontSize = 10.sp),
                                    color = if (selected) palette.paper else palette.ink,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (selected) palette.ink else palette.surface)
                                        .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                                        .clickable { editableList[index] = piece.copy(category = cat) }
                                        .padding(horizontal = 9.dp, vertical = 5.dp)
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            WardrobeColor.entries.forEach { c ->
                                val selected = piece.color == c
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(c.swatch)
                                        .border(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) palette.ink else palette.border,
                                            shape = CircleShape
                                        )
                                        .clickable { editableList[index] = piece.copy(color = c) }
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(false to "Studio Cutout", true to "Your Photo").forEach { (isOrig, label) ->
                                val selected = (previewOriginalIndex == index) == isOrig
                                Text(
                                    text = label,
                                    style = AttiraTypography.Body.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                                    color = if (selected) palette.paper else palette.inkMuted,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) palette.ink else palette.surface)
                                        .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                                        .clickable { previewOriginalIndex = if (isOrig) index else null }
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val chosen = editableList.filterIndexed { idx, _ -> selectedFlags.getOrElse(idx) { true } }
                onConfirm(chosen)
            }) {
                Text("Add to Wardrobe", color = palette.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = palette.inkMuted)
            }
        }
    )
}

/**
 * Matches Attira Dev's "Add from wardrobe" modal triggered by the `+` inside `Ask AIRA anything`,
 * plus quick button to take or pick a new photo directly.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttachWardrobeSheet(
    garments: List<GarmentItem>,
    onPickPiece: (GarmentItem) -> Unit,
    onAddNewPhoto: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAttiraPalette.current
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<GarmentCategory?>(null) }

    val filtered by remember(query, selectedCategory) {
        derivedStateOf {
            garments.filter { item ->
                val matchesCat = selectedCategory == null || item.category == selectedCategory
                val matchesText = query.isBlank() || item.name.contains(query, ignoreCase = true)
                matchesCat && matchesText
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        contentColor = palette.ink
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(palette.surfaceElevated)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = palette.ink
                    )
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(palette.accentSoft)
                        .border(1.dp, palette.accent, RoundedCornerShape(18.dp))
                        .clickable(onClick = onAddNewPhoto)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CameraAlt,
                        contentDescription = "Add photo",
                        tint = palette.ink,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Take / Pick Photo",
                        style = AttiraTypography.Body.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                        color = palette.ink
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Add from wardrobe",
                style = AttiraTypography.DisplayMedium,
                color = palette.ink
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.surfaceElevated)
                    .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = palette.inkMuted,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search your wardrobe",
                            style = AttiraTypography.Body,
                            color = palette.inkMuted
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        textStyle = AttiraTypography.Body.copy(color = palette.ink),
                        cursorBrush = SolidColor(palette.accent),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val allSelected = selectedCategory == null
                Text(
                    text = "All",
                    style = AttiraTypography.Body.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                    color = if (allSelected) palette.paper else palette.ink,
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (allSelected) palette.ink else palette.surfaceElevated)
                        .border(1.dp, palette.border, RoundedCornerShape(18.dp))
                        .clickable { selectedCategory = null }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                )
                GarmentCategory.entries.forEach { cat ->
                    val selected = selectedCategory == cat
                    Text(
                        text = cat.label.lowercase().replaceFirstChar { it.uppercase() },
                        style = AttiraTypography.Body.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                        color = if (selected) palette.paper else palette.ink,
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (selected) palette.ink else palette.surfaceElevated)
                            .border(1.dp, palette.border, RoundedCornerShape(18.dp))
                            .clickable { selectedCategory = cat }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            val rows = filtered.chunked(3)
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(
                    count = rows.size,
                    key = { rowIdx -> rows[rowIdx].joinToString("|") { it.id } }
                ) { rowIdx ->
                    val rowItems = rows[rowIdx]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEach { piece ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(palette.surfaceElevated)
                                    .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                                    .clickable { onPickPiece(piece) }
                                    .padding(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                GarmentWithReflection(
                                    garment = piece,
                                    size = 64.dp,
                                    reflectionHeight = 10.dp
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = piece.name,
                                    style = AttiraTypography.Body.copy(fontSize = 12.sp),
                                    color = palette.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                        repeat(3 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

fun buildUserGarmentItem(
    piece: ExtractedPiece,
    index: Int
): GarmentItem {
    val fallbackRes = when (piece.category) {
        GarmentCategory.TOPS -> R.drawable.garment_maroon_top
        GarmentCategory.BOTTOMS -> R.drawable.garment_blue_jeans
        GarmentCategory.SHOES -> R.drawable.garment_black_sandal
    }
    val shape = when (piece.category) {
        GarmentCategory.TOPS -> if (
            piece.shape in listOf(GarmentShape.TSHIRT, GarmentShape.TANK_TOP, GarmentShape.DRESS)
        ) {
            piece.shape
        } else if (piece.suggestedName.contains("dress", ignoreCase = true)) {
            GarmentShape.DRESS
        } else {
            GarmentShape.TSHIRT
        }
        GarmentCategory.BOTTOMS -> if (piece.shape in listOf(GarmentShape.JEANS, GarmentShape.SKIRT)) {
            piece.shape
        } else {
            GarmentShape.JEANS
        }
        GarmentCategory.SHOES -> GarmentShape.SANDAL
    }
    return GarmentItem(
        id = "photo_${System.currentTimeMillis()}_$index",
        name = piece.suggestedName.ifBlank { "New piece" },
        category = piece.category,
        colorName = piece.color,
        fabricColor = piece.color.swatch,
        shape = shape,
        drawableRes = fallbackRes,
        photoUri = piece.pngPath,
        originalPhotoUri = piece.originalCropPath.takeIf { it != piece.pngPath },
        useOriginalAsDefault = false,
        isHangingUp = false,
        isNew = true,
        styleTag = piece.styleTag,
        fabricTag = piece.fabricTag
    )
}
