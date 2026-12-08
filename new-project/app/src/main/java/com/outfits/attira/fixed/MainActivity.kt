package com.outfits.attira.fixed

import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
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
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.outfits.attira.fixed.ml.GarmentExtractor
import com.outfits.attira.fixed.model.AiraStylistEngine
import com.outfits.attira.fixed.model.AttiraLocalStore
import com.outfits.attira.fixed.model.AttiraSampleData
import com.outfits.attira.fixed.model.AttiraTab
import com.outfits.attira.fixed.model.ChatTurn
import com.outfits.attira.fixed.model.GarmentCategory
import com.outfits.attira.fixed.model.GarmentItem
import com.outfits.attira.fixed.model.GarmentShape
import com.outfits.attira.fixed.model.PendingPhotoBatch
import com.outfits.attira.fixed.model.PersistedAppState
import com.outfits.attira.fixed.model.SavedOutfit
import com.outfits.attira.fixed.model.WardrobeColor
import com.outfits.attira.fixed.ui.components.AttiraTabDock
import com.outfits.attira.fixed.ui.components.ScopedFloorLine
import com.outfits.attira.fixed.ui.screens.AttachWardrobeSheet
import com.outfits.attira.fixed.ui.screens.BugFixInspectorSheet
import com.outfits.attira.fixed.ui.screens.ChoosePhotoSheet
import com.outfits.attira.fixed.ui.screens.ConversationScreen
import com.outfits.attira.fixed.ui.screens.FittingRoomScreen
import com.outfits.attira.fixed.ui.screens.PhotoStorageHelper
import com.outfits.attira.fixed.ui.screens.PickWhatsYoursScreen
import com.outfits.attira.fixed.ui.screens.ProfileScreen
import com.outfits.attira.fixed.ui.screens.SavedScreen
import com.outfits.attira.fixed.ui.screens.StylistScreen
import com.outfits.attira.fixed.ui.screens.TryOnScreen
import com.outfits.attira.fixed.ui.screens.WardrobeScreen
import com.outfits.attira.fixed.ui.screens.buildUserGarmentItem
import com.outfits.attira.fixed.ui.theme.AttiraTypography
import com.outfits.attira.fixed.ui.theme.LocalAttiraPalette
import com.outfits.attira.fixed.ui.theme.AttiraTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private data class FittingRoomRequest(
    val anchorPiece: GarmentItem? = null,
    val initialPieces: List<GarmentItem> = emptyList()
)

class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            var darkTheme by remember { mutableStateOf(true) }
            var language by remember { mutableStateOf("English") }
            var tryOnPhotoUri by remember { mutableStateOf<String?>(null) }
            var fixesEnabled by remember { mutableStateOf(true) }
            var showInspector by remember { mutableStateOf(false) }
            var showChoosePhotoSheet by remember { mutableStateOf(false) }
            var showAttachWardrobeSheet by remember { mutableStateOf(false) }
            var showStylistDrawer by remember { mutableStateOf(false) }
            var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
            var selectedTab by remember { mutableStateOf(AttiraTab.STYLIST) }
            var inConversation by remember { mutableStateOf(false) }
            var attachedPiece by remember { mutableStateOf<GarmentItem?>(null) }
            var pendingReviewBatches by remember { mutableStateOf<List<PendingPhotoBatch>?>(null) }
            var fittingRoomRequest by remember { mutableStateOf<FittingRoomRequest?>(null) }
            var tryOnPieces by remember { mutableStateOf<List<GarmentItem>?>(null) }

            val garments = remember {
                mutableStateListOf(*AttiraSampleData.garments.toTypedArray())
            }
            val savedOutfits = remember { mutableStateListOf(*AttiraSampleData.savedOutfits.toTypedArray()) }
            val knownFacts = remember { mutableStateListOf(*AttiraSampleData.initialKnownFacts.toTypedArray()) }
            val conversationTurns = remember {
                mutableStateListOf(*AttiraSampleData.initialConversation.toTypedArray())
            }

            fun persistAppState() {
                val snapshot = PersistedAppState(
                    darkTheme = darkTheme,
                    language = language,
                    tryOnPhotoUri = tryOnPhotoUri,
                    knownFacts = knownFacts.toList(),
                    savedOutfits = savedOutfits.toList()
                )
                scope.launch(Dispatchers.IO) {
                    AttiraLocalStore.save(context, snapshot)
                }
            }

            LaunchedEffect(Unit) {
                val (savedPieces, appState) = withContext(Dispatchers.IO) {
                    val userPieces = GarmentExtractor.loadSavedUserPieces(context)
                    val combined = userPieces + AttiraSampleData.garments
                    val loadedState = AttiraLocalStore.load(context, combined)
                    userPieces to loadedState
                }
                if (savedPieces.isNotEmpty()) {
                    garments.addAll(0, savedPieces)
                }
                darkTheme = appState.darkTheme
                language = appState.language
                tryOnPhotoUri = appState.tryOnPhotoUri
                knownFacts.clear()
                knownFacts.addAll(appState.knownFacts)
                savedOutfits.clear()
                savedOutfits.addAll(appState.savedOutfits)
            }

            val uploadMutex = remember { Mutex() }
            var isAiraThinking by remember { mutableStateOf(false) }

            fun askAira(prompt: String, anchorPiece: GarmentItem? = null) {
                val lastLook = conversationTurns.lastOrNull { !it.fromUser && it.lookPieces.isNotEmpty() }?.lookPieces
                    ?: emptyList()
                val snapshotGarments = garments.filter { !it.isHangingUp }
                val snapshotFacts = knownFacts.toList()
                val recentHistory = conversationTurns.toList()
                conversationTurns.add(
                    ChatTurn(
                        id = "u_${System.currentTimeMillis()}",
                        fromUser = true,
                        text = prompt
                    )
                )
                inConversation = true
                isAiraThinking = true
                scope.launch {
                    try {
                        val generated = AiraStylistEngine.generateLookAsync(
                            prompt = prompt,
                            garments = snapshotGarments,
                            knownFacts = snapshotFacts,
                            language = language,
                            anchorPiece = anchorPiece,
                            basePieces = lastLook,
                            recentTurns = recentHistory
                        )
                        conversationTurns.add(
                            ChatTurn(
                                id = "a_${System.currentTimeMillis()}",
                                fromUser = false,
                                text = generated.replyText,
                                verdict = generated.verdict,
                                lookTitle = generated.lookTitle,
                                lookPieces = generated.pieces,
                                nextSteps = generated.nextSteps
                            )
                        )
                    } finally {
                        isAiraThinking = false
                    }
                }
            }

            fun saveLookFromPieces(pieces: List<GarmentItem>, customTitle: String? = null) {
                val title = customTitle ?: pieces.firstOrNull()?.let {
                    "Styled ${it.name}"
                } ?: "My look"
                val outfit = SavedOutfit(
                    id = "outfit_${System.currentTimeMillis()}",
                    title = title,
                    occasion = "Casual",
                    dateLabel = "Today",
                    pieces = pieces
                )
                savedOutfits.add(0, outfit)
                persistAppState()
                Toast.makeText(context, "Saved to your looks", Toast.LENGTH_SHORT).show()
            }

            fun processSelectedUris(uris: List<Uri>) {
                if (uris.isEmpty()) return
                selectedTab = AttiraTab.WARDROBE
                val batchBase = System.currentTimeMillis()
                val tempIds = uris.indices.map { idx -> "hanging_${batchBase}_$idx" }

                tempIds.reversed().forEach { tempId ->
                    garments.add(
                        0,
                        GarmentItem(
                            id = tempId,
                            name = "Hanging it up…",
                            category = GarmentCategory.TOPS,
                            colorName = WardrobeColor.BLACK,
                            fabricColor = WardrobeColor.BLACK.swatch,
                            shape = GarmentShape.TSHIRT,
                            drawableRes = R.drawable.garment_maroon_top,
                            isHangingUp = true
                        )
                    )
                }

                scope.launch {
                    val collectedBatches = mutableListOf<PendingPhotoBatch>()
                    uris.forEachIndexed { idx, uri ->
                        val tempId = tempIds[idx]
                        val prepared = GarmentExtractor.prepareUploadSource(context, uri, idx)
                        if (prepared != null) {
                            val idxInList = garments.indexOfFirst { it.id == tempId }
                            if (idxInList >= 0) {
                                garments[idxInList] = garments[idxInList].copy(
                                    originalPhotoUri = prepared.origPath
                                )
                            }
                        }

                        val result = if (prepared != null) {
                            uploadMutex.withLock {
                                GarmentExtractor.renderPreparedOnServer(context, prepared, idx)
                            }
                        } else {
                            com.outfits.attira.fixed.ml.ServerRenderResult(
                                pieces = emptyList(),
                                errorMessage = "Could not read selected image."
                            )
                        }

                        val placeholderIndex = garments.indexOfFirst { it.id == tempId }
                        if (placeholderIndex >= 0) {
                            garments.removeAt(placeholderIndex)
                        }

                        if (result.pieces.isNotEmpty() && prepared != null) {
                            collectedBatches.add(
                                PendingPhotoBatch(
                                    origPhotoPath = prepared.origPath,
                                    detectedPieces = result.pieces
                                )
                            )
                            if (!result.errorMessage.isNullOrBlank()) {
                                Toast.makeText(context, result.errorMessage, Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            Toast.makeText(
                                context,
                                result.errorMessage ?: "Could not process photo.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }

                    if (collectedBatches.isNotEmpty()) {
                        // Show Attira Dev Page 4 "Pick what's yours" review screen
                        pendingReviewBatches = collectedBatches
                    }
                }
            }

            val takePictureLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.TakePicture()
            ) { success ->
                val uri = pendingCameraUri
                pendingCameraUri = null
                if (success && uri != null) {
                    processSelectedUris(listOf(uri))
                }
            }

            val pickMultipleMediaLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 6)
            ) { uris ->
                processSelectedUris(uris)
            }

            val pickTryOnPhotoLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.PickVisualMedia()
            ) { uri ->
                if (uri != null) {
                    scope.launch {
                        val savedPath = GarmentExtractor.saveTryOnPhoto(context, uri)
                        if (savedPath != null) {
                            tryOnPhotoUri = savedPath
                            persistAppState()
                            Toast.makeText(context, "Try-on photo saved", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }

            // Predictable system Back navigation across layered Attira Dev screens
            BackHandler(
                enabled = tryOnPieces != null || fittingRoomRequest != null ||
                    pendingReviewBatches != null || inConversation
            ) {
                when {
                    tryOnPieces != null -> tryOnPieces = null
                    pendingReviewBatches != null -> pendingReviewBatches = null
                    fittingRoomRequest != null -> fittingRoomRequest = null
                    inConversation -> inConversation = false
                }
            }

            AttiraTheme(darkTheme = darkTheme) {
                val palette = LocalAttiraPalette.current

                when {
                    pendingReviewBatches != null -> {
                        PickWhatsYoursScreen(
                            batches = pendingReviewBatches!!,
                            onConfirmAdd = { chosenPieces ->
                                pendingReviewBatches = null
                                chosenPieces.reversed().forEachIndexed { idx, piece ->
                                    garments.add(0, buildUserGarmentItem(piece, idx))
                                }
                                val snapshot = garments.toList()
                                scope.launch(Dispatchers.IO) {
                                    GarmentExtractor.saveUserPieces(context, snapshot)
                                }
                                selectedTab = AttiraTab.WARDROBE
                                Toast.makeText(
                                    context,
                                    if (chosenPieces.size == 1) "Added 1 piece to your rail"
                                    else "Added ${chosenPieces.size} pieces to your rail",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            onCancel = { pendingReviewBatches = null }
                        )
                    }

                    tryOnPieces != null -> {
                        TryOnScreen(
                            pieces = tryOnPieces!!,
                            tryOnPhotoUri = tryOnPhotoUri,
                            onBack = { tryOnPieces = null },
                            onPickYourPhoto = {
                                pickTryOnPhotoLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onSaveLook = { pieces -> saveLookFromPieces(pieces) }
                        )
                    }

                    fittingRoomRequest != null -> {
                        FittingRoomScreen(
                            garments = garments,
                            anchorPiece = fittingRoomRequest!!.anchorPiece,
                            initialPieces = fittingRoomRequest!!.initialPieces,
                            onClose = { fittingRoomRequest = null },
                            onSaveLook = { look -> saveLookFromPieces(look) },
                            onTryOn = { look -> tryOnPieces = look },
                            onAskAiraAboutLook = { look ->
                                fittingRoomRequest = null
                                val names = look.joinToString(", ") { it.name.lowercase() }
                                askAira("What do you think of this look: $names?", anchorPiece = look.firstOrNull())
                            }
                        )
                    }

                    inConversation -> {
                        ConversationScreen(
                            fixesEnabled = fixesEnabled,
                            turns = conversationTurns,
                            isThinking = isAiraThinking,
                            attachedPiece = attachedPiece,
                            onClearAttachedPiece = { attachedPiece = null },
                            onAttachClick = { showAttachWardrobeSheet = true },
                            onBack = { inConversation = false },
                            onSaveOutfit = { outfit ->
                                if (savedOutfits.none { it.title == outfit.title }) {
                                    savedOutfits.add(0, outfit)
                                    persistAppState()
                                }
                            },
                            onSwapPiece = { turnId ->
                                val tIdx = conversationTurns.indexOfFirst { it.id == turnId }
                                if (tIdx >= 0) {
                                    val turn = conversationTurns[tIdx]
                                    val (swappedPieces, message) = AiraStylistEngine.swapOnePiece(
                                        currentPieces = turn.lookPieces,
                                        garments = garments.toList()
                                    )
                                    conversationTurns[tIdx] = turn.copy(lookPieces = swappedPieces)
                                    message
                                } else {
                                    "Swapped piece"
                                }
                            },
                            onTryOnLook = { look -> tryOnPieces = look },
                            onOpenFittingRoom = { look ->
                                fittingRoomRequest = FittingRoomRequest(initialPieces = look)
                            },
                            onViewSaved = {
                                inConversation = false
                                selectedTab = AttiraTab.SAVED
                            },
                            onSendFollowUp = { prompt, piece ->
                                askAira(prompt, anchorPiece = piece)
                            }
                        )
                    }

                    else -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(palette.paper)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .statusBarsPadding()
                                    .padding(horizontal = 18.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "STYLI · AI WARDROBE",
                                    style = AttiraTypography.MicroLabel.copy(fontSize = 10.sp),
                                    color = palette.inkMuted
                                )
                                Text(
                                    text = if (fixesEnabled) "8 FIXES: ON" else "BUGGY MODE",
                                    style = AttiraTypography.MicroLabel.copy(fontSize = 10.sp),
                                    color = if (fixesEnabled) palette.success else palette.accent,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(palette.surfaceElevated)
                                        .border(
                                            1.dp,
                                            if (fixesEnabled) palette.success else palette.accent,
                                            RoundedCornerShape(14.dp)
                                        )
                                        .clickable { showInspector = true }
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }

                            Crossfade(
                                targetState = selectedTab,
                                label = "tabCrossfade",
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            ) { tab ->
                                when (tab) {
                                    AttiraTab.STYLIST -> StylistScreen(
                                        fixesEnabled = fixesEnabled,
                                        savedCount = savedOutfits.size,
                                        wardrobeCount = garments.size,
                                        wardrobePreviewPieces = garments.filter { !it.isHangingUp }.take(3),
                                        savedPreviewPieces = savedOutfits.firstOrNull()?.pieces?.take(3)
                                            ?: garments.take(3),
                                        lastChatPreviewPieces = conversationTurns
                                            .lastOrNull { !it.fromUser && it.lookPieces.isNotEmpty() }
                                            ?.lookPieces?.take(3) ?: garments.take(3),
                                        latestSavedTitle = savedOutfits.firstOrNull()?.title,
                                        attachedPiece = attachedPiece,
                                        onClearAttachedPiece = { attachedPiece = null },
                                        onOpenDrawer = { showStylistDrawer = true },
                                        onOpenLastChat = { inConversation = true },
                                        onOpenSaved = { selectedTab = AttiraTab.SAVED },
                                        onOpenWardrobe = { selectedTab = AttiraTab.WARDROBE },
                                        onAttachClick = { showAttachWardrobeSheet = true },
                                        onSendPrompt = { prompt, piece ->
                                            askAira(prompt, anchorPiece = piece)
                                        }
                                    )

                                    AttiraTab.WARDROBE -> WardrobeScreen(
                                        fixesEnabled = fixesEnabled,
                                        garments = garments,
                                        onMixALook = {
                                            fittingRoomRequest = FittingRoomRequest()
                                        },
                                        onMixWithPiece = { piece ->
                                            fittingRoomRequest = FittingRoomRequest(anchorPiece = piece)
                                        },
                                        onStylePiece = { piece ->
                                            attachedPiece = piece
                                            selectedTab = AttiraTab.STYLIST
                                        },
                                        onTakePhotoClick = {
                                            val cameraUri = PhotoStorageHelper.createTempCameraUri(context)
                                            pendingCameraUri = cameraUri
                                            takePictureLauncher.launch(cameraUri)
                                        },
                                        onUpdatePiece = { updated ->
                                            val idx = garments.indexOfFirst { it.id == updated.id }
                                            if (idx >= 0) {
                                                garments[idx] = updated
                                                val snapshot = garments.toList()
                                                scope.launch(Dispatchers.IO) {
                                                    GarmentExtractor.saveUserPieces(context, snapshot)
                                                }
                                            }
                                        },
                                        onDeletePiece = { target ->
                                            garments.removeAll { it.id == target.id }
                                            val snapshot = garments.toList()
                                            scope.launch(Dispatchers.IO) {
                                                GarmentExtractor.saveUserPieces(context, snapshot)
                                            }
                                        }
                                    )

                                    AttiraTab.SAVED -> SavedScreen(
                                        fixesEnabled = fixesEnabled,
                                        outfits = savedOutfits,
                                        onOpenOutfit = { outfit ->
                                            fittingRoomRequest = FittingRoomRequest(initialPieces = outfit.pieces)
                                        },
                                        onRemoveOutfit = { target ->
                                            savedOutfits.removeAll { it.id == target.id }
                                            persistAppState()
                                        }
                                    )

                                    AttiraTab.PROFILE -> ProfileScreen(
                                        fixesEnabled = fixesEnabled,
                                        darkTheme = darkTheme,
                                        language = language,
                                        tryOnPhotoUri = tryOnPhotoUri,
                                        piecesCount = garments.size,
                                        looksCount = savedOutfits.size,
                                        knownFacts = knownFacts,
                                        onAddKnownFact = { fact ->
                                            knownFacts.add(fact)
                                            persistAppState()
                                        },
                                        onToggleTheme = {
                                            darkTheme = !darkTheme
                                            persistAppState()
                                        },
                                        onToggleLanguage = {
                                            language = if (language == "English") "English (UK)" else "English"
                                            persistAppState()
                                        },
                                        onPickTryOnPhoto = {
                                            pickTryOnPhotoLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        onOpenPieces = { selectedTab = AttiraTab.WARDROBE },
                                        onOpenLooks = { selectedTab = AttiraTab.SAVED }
                                    )
                                }
                            }

                            AttiraTabDock(
                                selectedTab = selectedTab,
                                onSelectTab = { selectedTab = it },
                                onCenterAction = {
                                    when (selectedTab) {
                                        AttiraTab.STYLIST -> selectedTab = AttiraTab.WARDROBE
                                        AttiraTab.WARDROBE -> showChoosePhotoSheet = true
                                        AttiraTab.SAVED, AttiraTab.PROFILE -> inConversation = true
                                    }
                                }
                            )
                        }
                    }
                }

                if (showChoosePhotoSheet) {
                    ChoosePhotoSheet(
                        onTakePhoto = {
                            showChoosePhotoSheet = false
                            val cameraUri = PhotoStorageHelper.createTempCameraUri(context)
                            pendingCameraUri = cameraUri
                            takePictureLauncher.launch(cameraUri)
                        },
                        onChooseFromLibrary = {
                            showChoosePhotoSheet = false
                            pickMultipleMediaLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onDismiss = { showChoosePhotoSheet = false }
                    )
                }

                if (showAttachWardrobeSheet) {
                    AttachWardrobeSheet(
                        garments = garments.filter { !it.isHangingUp },
                        onPickPiece = { piece ->
                            showAttachWardrobeSheet = false
                            attachedPiece = piece
                        },
                        onAddNewPhoto = {
                            showAttachWardrobeSheet = false
                            showChoosePhotoSheet = true
                        },
                        onDismiss = { showAttachWardrobeSheet = false }
                    )
                }

                if (showStylistDrawer) {
                    ModalBottomSheet(
                        onDismissRequest = { showStylistDrawer = false },
                        containerColor = palette.surface,
                        contentColor = palette.ink
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                                .navigationBarsPadding()
                                .padding(bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "AIRA MENU",
                                    style = AttiraTypography.MicroLabel,
                                    color = palette.inkMuted
                                )
                                IconButton(onClick = { showStylistDrawer = false }) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Close",
                                        tint = palette.ink
                                    )
                                }
                            }
                            Text(
                                text = "Quick actions",
                                style = AttiraTypography.DisplayMedium.copy(fontStyle = FontStyle.Italic),
                                color = palette.ink
                            )
                            ScopedFloorLine(alpha = 0.5f)
                            DrawerActionRow(
                                icon = Icons.Default.AddComment,
                                title = "Start fresh chat",
                                subtitle = "Ask AIRA to build a brand-new look",
                                onClick = {
                                    showStylistDrawer = false
                                    attachedPiece = null
                                    inConversation = true
                                }
                            )
                            DrawerActionRow(
                                icon = Icons.Default.SwapHoriz,
                                title = "Open Fitting room",
                                subtitle = "Mix & shuffle tops, bottoms, and shoes",
                                onClick = {
                                    showStylistDrawer = false
                                    fittingRoomRequest = FittingRoomRequest()
                                }
                            )
                            DrawerActionRow(
                                icon = Icons.Default.Bookmark,
                                title = "Saved looks (${savedOutfits.size})",
                                subtitle = "Reopen or try on saved outfits",
                                onClick = {
                                    showStylistDrawer = false
                                    selectedTab = AttiraTab.SAVED
                                }
                            )
                        }
                    }
                }

                if (showInspector) {
                    BugFixInspectorSheet(
                        fixesEnabled = fixesEnabled,
                        onToggleFixes = { fixesEnabled = it },
                        onDismiss = { showInspector = false }
                    )
                }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun DrawerActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val palette = LocalAttiraPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surfaceElevated)
            .border(1.dp, palette.border, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.surface),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = palette.ink,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = AttiraTypography.Body.copy(fontWeight = FontWeight.SemiBold),
                color = palette.ink
            )
            Text(
                text = subtitle,
                style = AttiraTypography.Body.copy(fontSize = 12.sp),
                color = palette.inkMuted
            )
        }
    }
}
