package com.outfits.attira.fixed.model

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import com.outfits.attira.fixed.R

enum class AttiraTab(val label: String) {
    WARDROBE("WARDROBE"),
    STYLIST("STYLIST"),
    SAVED("SAVED"),
    PROFILE("PROFILE")
}

enum class GarmentCategory(val label: String) {
    TOPS("TOPS"),
    BOTTOMS("BOTTOMS"),
    SHOES("SHOES")
}

enum class GarmentShape {
    TSHIRT,
    TANK_TOP,
    DRESS,
    SKIRT,
    JEANS,
    SANDAL
}

enum class WardrobeColor(val displayName: String, val swatch: Color, val count: Int) {
    BLACK("Black", Color(0xFF1E1D20), 5),
    BLUE("Blue", Color(0xFF3E618C), 2),
    RED("Red", Color(0xFFB52B3A), 2),
    BROWN("Brown", Color(0xFF7D5438), 1),
    WHITE("White", Color(0xFFEAE6DF), 0)
}

data class GarmentItem(
    val id: String,
    val name: String,
    val category: GarmentCategory,
    val colorName: WardrobeColor,
    val fabricColor: Color,
    val shape: GarmentShape,
    @param:DrawableRes val drawableRes: Int,
    val photoUri: String? = null,
    val originalPhotoUri: String? = null,
    val useOriginalAsDefault: Boolean = false,
    val isHangingUp: Boolean = false,
    val isNew: Boolean = true,
    val season: String = "All-season",
    val styleTag: String = "Casual",
    val fabricTag: String = "Cotton"
) {
    val activePhotoPath: String?
        get() = if (useOriginalAsDefault) originalPhotoUri ?: photoUri else photoUri
}

data class SavedOutfit(
    val id: String,
    val title: String,
    val occasion: String,
    val dateLabel: String,
    val pieces: List<GarmentItem>
)

data class ChatTurn(
    val id: String,
    val fromUser: Boolean,
    val text: String,
    val verdict: String? = null,
    val lookTitle: String? = null,
    val lookPieces: List<GarmentItem> = emptyList(),
    val nextSteps: List<String> = emptyList()
)

data class PendingPhotoBatch(
    val origPhotoPath: String,
    val detectedPieces: List<com.outfits.attira.fixed.ml.ExtractedPiece>
)

data class BugFixSummary(
    val id: Int,
    val title: String,
    val screen: String,
    val rootCause: String,
    val fixApplied: String
)

object AttiraSampleData {
    val garments: List<GarmentItem> = listOf(
        GarmentItem(
            id = "g1",
            name = "Red t-shirt",
            category = GarmentCategory.TOPS,
            colorName = WardrobeColor.RED,
            fabricColor = Color(0xFFB62A38),
            shape = GarmentShape.TSHIRT,
            drawableRes = R.drawable.garment_red_tshirt
        ),
        GarmentItem(
            id = "g2",
            name = "Black tank top",
            category = GarmentCategory.TOPS,
            colorName = WardrobeColor.BLACK,
            fabricColor = Color(0xFF232226),
            shape = GarmentShape.TANK_TOP,
            drawableRes = R.drawable.garment_black_tank
        ),
        GarmentItem(
            id = "g3",
            name = "Maroon top",
            category = GarmentCategory.TOPS,
            colorName = WardrobeColor.RED,
            fabricColor = Color(0xFF7A2834),
            shape = GarmentShape.TSHIRT,
            drawableRes = R.drawable.garment_maroon_top
        ),
        GarmentItem(
            id = "g4",
            name = "Black dress",
            category = GarmentCategory.TOPS,
            colorName = WardrobeColor.BLACK,
            fabricColor = Color(0xFF1F1E22),
            shape = GarmentShape.DRESS,
            drawableRes = R.drawable.garment_black_dress
        ),
        GarmentItem(
            id = "g5",
            name = "Brown tank top",
            category = GarmentCategory.TOPS,
            colorName = WardrobeColor.BROWN,
            fabricColor = Color(0xFF7B5237),
            shape = GarmentShape.TANK_TOP,
            drawableRes = R.drawable.garment_black_tank
        ),
        GarmentItem(
            id = "g6",
            name = "Black t-shirt",
            category = GarmentCategory.TOPS,
            colorName = WardrobeColor.BLACK,
            fabricColor = Color(0xFF1F1E22),
            shape = GarmentShape.TSHIRT,
            drawableRes = R.drawable.garment_black_tank
        ),
        GarmentItem(
            id = "g7",
            name = "Black skirt",
            category = GarmentCategory.BOTTOMS,
            colorName = WardrobeColor.BLACK,
            fabricColor = Color(0xFF222126),
            shape = GarmentShape.SKIRT,
            drawableRes = R.drawable.garment_black_skirt
        ),
        GarmentItem(
            id = "g8",
            name = "Blue jeans",
            category = GarmentCategory.BOTTOMS,
            colorName = WardrobeColor.BLUE,
            fabricColor = Color(0xFF3E618C),
            shape = GarmentShape.JEANS,
            drawableRes = R.drawable.garment_blue_jeans
        ),
        GarmentItem(
            id = "g9",
            name = "Blue slim jeans",
            category = GarmentCategory.BOTTOMS,
            colorName = WardrobeColor.BLUE,
            fabricColor = Color(0xFF3E618C),
            shape = GarmentShape.JEANS,
            drawableRes = R.drawable.garment_blue_jeans
        ),
        GarmentItem(
            id = "g10",
            name = "Black sandal",
            category = GarmentCategory.SHOES,
            colorName = WardrobeColor.BLACK,
            fabricColor = Color(0xFF222024),
            shape = GarmentShape.SANDAL,
            drawableRes = R.drawable.garment_black_sandal
        )
    )

    val savedOutfits: List<SavedOutfit> = listOf(
        SavedOutfit(
            id = "outfit_1",
            title = "Effortlessly relaxed",
            occasion = "Casual",
            dateLabel = "3 Dec",
            pieces = listOf(garments[0], garments[7], garments[9])
        )
    )

    val initialConversation: List<ChatTurn> = listOf(
        ChatTurn(
            id = "t1",
            fromUser = true,
            text = "Help me put together an easy casual outfit for tomorrow."
        ),
        ChatTurn(
            id = "t2",
            fromUser = false,
            text = "Here is a balanced 3-piece casual look using your red tee, relaxed blue denim, and black sandals.",
            lookTitle = "Effortlessly relaxed",
            lookPieces = listOf(garments[0], garments[7], garments[9])
        )
    )

    val profileSwatches: List<Pair<String, Color>> = listOf(
        "Black" to Color(0xFF1F1E22),
        "Blue" to Color(0xFF3E618C),
        "Brown" to Color(0xFF7B5237),
        "Maroon" to Color(0xFF722436),
        "Red" to Color(0xFFC5123F)
    )

    // FIX #3: Split combined preferences into clean, readable items instead of truncating with ';'
    val initialKnownFacts: List<String> = listOf(
        "Womenswear",
        "Prefers a balanced fit",
        "Loves black",
        "Avoids bright colours",
        "Avoids bold prints",
        "Loves neutrals",
        "Typical week: casual"
    )

    val bugFixes: List<BugFixSummary> = listOf(
        BugFixSummary(
            id = 1,
            title = "Bottom outfit cards hid behind the typing bar",
            screen = "Stylist Home",
            rootCause = "In Attira Dev, the bottom cards used a fixed size and slid right underneath the 'Ask AIRA' typing bar.",
            fixApplied = "We made the cards resize automatically to your screen so they always sit cleanly above the typing bar."
        ),
        BugFixSummary(
            id = 2,
            title = "Random grey lines cutting through cards and colour dots",
            screen = "Stylist Home & Profile",
            rootCause = "Attira Dev drew thin shelf lines straight across text cards and right through the middle of your colour circles.",
            fixApplied = "We moved the shelf lines so they only appear neatly under clothes and cleanly below the colour dots."
        ),
        BugFixSummary(
            id = 3,
            title = "Awkward profile text & cut-off bottom settings",
            screen = "Profile Page",
            rootCause = "Profile showed weird phrasing like 'Prefers a somewhere between fit', squished preferences onto one line, and hid bottom buttons behind your phone's nav bar.",
            fixApplied = "Changed it to 'Prefers a balanced fit', split preferences into neat pills, and added proper space at the bottom."
        ),
        BugFixSummary(
            id = 4,
            title = "Heavy app lag when scrolling and loading clothes",
            screen = "Wardrobe & Stylist",
            rootCause = "Attira Dev used to lag a lot when scrolling or opening outfits because it loaded and decoded every clothes picture up to 10 times over.",
            fixApplied = "Now each picture is loaded once in the background and cached in memory, so scrolling feels smooth and lag-free."
        ),
        BugFixSummary(
            id = 5,
            title = "Laggy & glitchy tab switching",
            screen = "Bottom Navigation",
            rootCause = "Switching tabs quickly in Attira Dev caused lag and screen crashes because old animations kept trying to run on closed screens.",
            fixApplied = "Animations now stop right away when you switch tabs, keeping navigation fast and glitch-free."
        ),
        BugFixSummary(
            id = 6,
            title = "Clipped chat title & pop-up hiding reply buttons",
            screen = "AIRA Chat",
            rootCause = "The top text got cut off at the edge of the screen and the 'Saved' pop-up floated straight on top of your quick-reply chips.",
            fixApplied = "Added a proper top bar with a back button and placed alerts cleanly above the quick-reply buttons."
        ),
        BugFixSummary(
            id = 7,
            title = "Hanger bar cutting across pants & messy shoulder edges",
            screen = "Wardrobe Rack",
            rootCause = "On the rack, the metal bar sliced right through pants and skirts, and tops showed bright white smudges around the neck and shoulders.",
            fixApplied = "Lined up the hangers cleanly on the rail bar and gave clothes studio-hung lighting that blends into the dark rack."
        ),
        BugFixSummary(
            id = 8,
            title = "Extra unused permissions & unsafe app backups",
            screen = "App Settings",
            rootCause = "Attira Dev left backups unlocked and asked for extra phone permissions it didn't even need (like drawing over other apps).",
            fixApplied = "Locked unsafe backups and removed all unnecessary permissions so the app stays private and lightweight."
        )
    )
}
