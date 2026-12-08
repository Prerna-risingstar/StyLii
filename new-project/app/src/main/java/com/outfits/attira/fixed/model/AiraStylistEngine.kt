package com.outfits.attira.fixed.model

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object AiraStylistEngine {

    private const val TAG = "AiraStylistEngine"
    private val SERVER_ENDPOINTS = listOf(
        "http://127.0.0.1:8787",
        "http://192.168.1.41:8787",
        "http://10.0.2.2:8787"
    )

    data class GeneratedLook(
        val replyText: String,
        val lookTitle: String,
        val pieces: List<GarmentItem>,
        val occasion: String = "Casual",
        val verdict: String = "Works",
        val nextSteps: List<String> = listOf("Put it together", "Add a layer"),
        val poweredByGemini: Boolean = false
    )

    suspend fun generateLookAsync(
        prompt: String,
        garments: List<GarmentItem>,
        knownFacts: List<String>,
        language: String = "English",
        anchorPiece: GarmentItem? = null,
        basePieces: List<GarmentItem> = emptyList(),
        recentTurns: List<ChatTurn> = emptyList()
    ): GeneratedLook = withContext(Dispatchers.IO) {
        if (garments.isNotEmpty()) {
            val payload = JSONObject().apply {
                put("prompt", prompt)
                put("language", language)
                anchorPiece?.let { put("anchorPieceId", it.id) }
                put("lastLookIds", JSONArray(basePieces.map { it.id }))
                put("knownFacts", JSONArray(knownFacts))
                put(
                    "garments",
                    JSONArray().apply {
                        garments.forEach { g ->
                            put(
                                JSONObject().apply {
                                    put("id", g.id)
                                    put("name", g.name)
                                    put("category", g.category.name)
                                    put("shape", g.shape.name)
                                    put("color", g.colorName.name)
                                    put("styleTag", g.styleTag)
                                    put("fabricTag", g.fabricTag)
                                    put("uploaded", g.photoUri != null)
                                }
                            )
                        }
                    }
                )
                put(
                    "history",
                    JSONArray().apply {
                        recentTurns.takeLast(6).forEach { t ->
                            put(
                                JSONObject().apply {
                                    put("fromUser", t.fromUser)
                                    put("text", t.text)
                                }
                            )
                        }
                    }
                )
            }

            val remote = postToStylistServer(payload)
            if (remote != null && remote.optBoolean("ok", false)) {
                val idMap = garments.associateBy { it.id }
                val idsJson = remote.optJSONArray("pieceIds")
                val picked = mutableListOf<GarmentItem>()
                if (idsJson != null) {
                    for (i in 0 until idsJson.length()) {
                        idMap[idsJson.optString(i)]?.let { item ->
                            if (picked.none { it.id == item.id }) picked.add(item)
                        }
                    }
                }
                if (anchorPiece != null && picked.none { it.id == anchorPiece.id }) {
                    picked.add(0, anchorPiece)
                }
                if (picked.isNotEmpty()) {
                    val stepsArr = remote.optJSONArray("nextSteps")
                    val steps = mutableListOf<String>()
                    if (stepsArr != null) {
                        for (j in 0 until stepsArr.length()) {
                            val s = stepsArr.optString(j, "").trim()
                            if (s.isNotBlank()) steps.add(s)
                        }
                    }
                    return@withContext GeneratedLook(
                        replyText = remote.optString("replyText").ifBlank {
                            "Styled ${picked.size} pieces from your closet for \"$prompt\"."
                        },
                        lookTitle = remote.optString("lookTitle").ifBlank { "AIRA Edit" },
                        pieces = picked,
                        occasion = remote.optString("occasion").ifBlank { "Casual" },
                        verdict = remote.optString("verdict").ifBlank { "Works" },
                        nextSteps = if (steps.isNotEmpty()) steps else listOf("Put it together", "Add a layer"),
                        poweredByGemini = true
                    )
                }
            }
        }

        buildLookForPrompt(
            prompt = prompt,
            garments = garments,
            knownFacts = knownFacts,
            anchorPiece = anchorPiece,
            basePieces = basePieces
        )
    }

    private fun postToStylistServer(payload: JSONObject): JSONObject? {
        val bytes = payload.toString().toByteArray(Charsets.UTF_8)
        for (base in SERVER_ENDPOINTS) {
            var conn: HttpURLConnection? = null
            try {
                val url = URL("$base/v3/stylist/chat")
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 1200
                    readTimeout = 22000
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setFixedLengthStreamingMode(bytes.size)
                }
                conn.outputStream.use { it.write(bytes) }
                val code = conn.responseCode
                if (code in 200..299) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(body)
                    Log.d(TAG, "Gemini Stylist replied via $base (${json.optString("poweredBy")})")
                    return json
                } else {
                    Log.w(TAG, "Stylist $base returned HTTP $code")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Stylist $base unreachable: ${e.message}")
            } finally {
                conn?.disconnect()
            }
        }
        return null
    }

    fun buildLookForPrompt(
        prompt: String,
        garments: List<GarmentItem>,
        knownFacts: List<String>,
        anchorPiece: GarmentItem? = null,
        basePieces: List<GarmentItem> = emptyList()
    ): GeneratedLook {
        if (garments.isEmpty()) {
            return GeneratedLook(
                replyText = "Add a few pieces to your rail and I'll style a full look for \"$prompt\".",
                lookTitle = "Starter Look",
                pieces = emptyList()
            )
        }

        val lower = prompt.lowercase()
        val prefersBlack = knownFacts.any { it.contains("black", ignoreCase = true) }
        val wantsEvening = lower.contains("evening") || lower.contains("party") ||
            lower.contains("dinner") || lower.contains("date") || lower.contains("night")
        val wantsCasual = lower.contains("casual") || lower.contains("weekend") ||
            lower.contains("chill") || lower.contains("relaxed")
        val wantsLayer = lower.contains("layer") || lower.contains("jacket") || lower.contains("overshirt")
        val wantsWhiteSandal = lower.contains("white") || lower.contains("sandal")
        val requestedColor = WardrobeColor.entries.firstOrNull {
            lower.contains(it.displayName.lowercase())
        }

        fun score(item: GarmentItem): Int {
            var s = 0
            if (item.photoUri != null) s += 3 // showcase user's uploaded pieces
            if (requestedColor != null && item.colorName == requestedColor) s += 8
            if (wantsEvening && (item.shape == GarmentShape.DRESS || item.shape == GarmentShape.SKIRT || item.styleTag.equals("Evening", true))) s += 6
            if (wantsCasual && (item.shape == GarmentShape.TSHIRT || item.shape == GarmentShape.JEANS)) s += 5
            if (prefersBlack && item.colorName == WardrobeColor.BLACK) s += 2
            if (lower.contains(item.name.lowercase())) s += 12
            if (basePieces.any { it.id == item.id }) s -= 2 // gently vary from previous look
            return s
        }

        val tops = garments.filter { it.category == GarmentCategory.TOPS }.sortedByDescending(::score)
        val bottoms = garments.filter { it.category == GarmentCategory.BOTTOMS }.sortedByDescending(::score)
        val shoes = garments.filter { it.category == GarmentCategory.SHOES }.sortedByDescending(::score)

        val chosen = mutableListOf<GarmentItem>()
        if (anchorPiece != null) {
            chosen.add(anchorPiece)
        }

        val hasTopOrDress = chosen.any { it.category == GarmentCategory.TOPS }
        if (!hasTopOrDress) {
            val top = tops.firstOrNull()
            if (top != null) chosen.add(top)
        }

        val isFullDress = chosen.any { it.shape == GarmentShape.DRESS } && !wantsLayer
        if (!isFullDress && chosen.none { it.category == GarmentCategory.BOTTOMS }) {
            val bottom = bottoms.firstOrNull()
            if (bottom != null) chosen.add(bottom)
        }

        if (wantsLayer && chosen.count { it.category == GarmentCategory.TOPS } < 2) {
            val extraLayer = tops.firstOrNull { top -> chosen.none { it.id == top.id } && top.shape != GarmentShape.DRESS }
            if (extraLayer != null) chosen.add(0, extraLayer)
        }

        if (chosen.none { it.category == GarmentCategory.SHOES }) {
            val shoe = if (wantsWhiteSandal) {
                shoes.firstOrNull { it.colorName == WardrobeColor.WHITE } ?: shoes.firstOrNull()
            } else {
                shoes.firstOrNull()
            }
            if (shoe != null) chosen.add(shoe)
        }

        if (chosen.isEmpty()) {
            chosen.addAll(garments.take(3))
        }

        val title = when {
            anchorPiece != null -> "Styled with ${anchorPiece.name}"
            wantsEvening -> "Evening Ready Edit"
            wantsLayer -> "Layered Street Mix"
            lower.contains("rework") -> "Reworked Closet Classic"
            wantsCasual -> "Effortlessly Casual"
            else -> "Curated for You"
        }

        val pieceSummary = chosen.joinToString(" + ") { it.name.lowercase() }
        val reply = when {
            anchorPiece != null ->
                "Built an outfit centered on your ${anchorPiece.name.lowercase()}: $pieceSummary."
            wantsEvening ->
                "Pulled together an elevated evening combination from your rail: $pieceSummary."
            wantsLayer ->
                "Added an extra top layer to balance proportions: $pieceSummary."
            else ->
                "Styled ${chosen.size} pieces from your wardrobe for \"$prompt\": $pieceSummary."
        }

        return GeneratedLook(replyText = reply, lookTitle = title, pieces = chosen)
    }

    fun swapOnePiece(
        currentPieces: List<GarmentItem>,
        garments: List<GarmentItem>
    ): Pair<List<GarmentItem>, String> {
        if (currentPieces.isEmpty() || garments.isEmpty()) return currentPieces to "No pieces to swap"

        // Prefer swapping bottoms or tops when multiple distinct options exist, or shoes if alternatives exist
        val priorityOrder = listOf(GarmentCategory.BOTTOMS, GarmentCategory.TOPS, GarmentCategory.SHOES)
        for (cat in priorityOrder) {
            val idx = currentPieces.indexOfFirst { it.category == cat }
            if (idx < 0) continue
            val current = currentPieces[idx]
            val distinctNameCandidates = garments.filter {
                it.category == cat && it.id != current.id && !it.name.equals(current.name, ignoreCase = true)
            }
            val candidates = distinctNameCandidates.ifEmpty {
                garments.filter { it.category == cat && it.id != current.id }
            }
            if (candidates.isNotEmpty()) {
                val next = candidates.random()
                val updated = currentPieces.toMutableList().apply { set(idx, next) }
                return updated to "Swapped ${current.name} for ${next.name}"
            }
        }
        return currentPieces to "No alternate piece in that category yet"
    }
}
