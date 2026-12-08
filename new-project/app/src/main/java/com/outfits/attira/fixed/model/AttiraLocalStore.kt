package com.outfits.attira.fixed.model

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class PersistedAppState(
    val darkTheme: Boolean = true,
    val language: String = "English",
    val tryOnPhotoUri: String? = null,
    val knownFacts: List<String> = AttiraSampleData.initialKnownFacts,
    val savedOutfits: List<SavedOutfit> = AttiraSampleData.savedOutfits
)

object AttiraLocalStore {
    private const val STATE_FILE = "attira_app_state.json"

    fun load(context: Context, availableGarments: List<GarmentItem>): PersistedAppState {
        return runCatching {
            val dir = File(context.filesDir, "wardrobe")
            val file = File(dir, STATE_FILE)
            if (!file.exists()) return PersistedAppState()

            val root = JSONObject(file.readText())
            val darkTheme = root.optBoolean("darkTheme", true)
            val language = root.optString("language", "English")
            val tryOnUri = root.optString("tryOnPhotoUri", "").takeIf {
                it.isNotBlank() && File(it).exists()
            }

            val facts = mutableListOf<String>()
            val factsArr = root.optJSONArray("knownFacts")
            if (factsArr != null) {
                for (i in 0 until factsArr.length()) {
                    val v = factsArr.optString(i, "")
                    if (v.isNotBlank()) facts.add(v)
                }
            }

            val byId = availableGarments.associateBy { it.id }
            val outfits = mutableListOf<SavedOutfit>()
            val outfitsArr = root.optJSONArray("savedOutfits")
            if (outfitsArr != null) {
                for (i in 0 until outfitsArr.length()) {
                    val obj = outfitsArr.getJSONObject(i)
                    val pieceIds = obj.optJSONArray("pieceIds")
                    val pieces = mutableListOf<GarmentItem>()
                    if (pieceIds != null) {
                        for (j in 0 until pieceIds.length()) {
                            byId[pieceIds.optString(j)]?.let { pieces.add(it) }
                        }
                    }
                    if (pieces.isNotEmpty()) {
                        outfits.add(
                            SavedOutfit(
                                id = obj.optString("id", "saved_$i"),
                                title = obj.optString("title", "Saved Look"),
                                occasion = obj.optString("occasion", "Casual"),
                                dateLabel = obj.optString("dateLabel", "Today"),
                                pieces = pieces
                            )
                        )
                    }
                }
            }

            PersistedAppState(
                darkTheme = darkTheme,
                language = language,
                tryOnPhotoUri = tryOnUri,
                knownFacts = if (facts.isNotEmpty()) facts else AttiraSampleData.initialKnownFacts,
                savedOutfits = if (outfitsArr != null) outfits else AttiraSampleData.savedOutfits
            )
        }.getOrElse { PersistedAppState() }
    }

    fun save(context: Context, state: PersistedAppState) {
        runCatching {
            val dir = File(context.filesDir, "wardrobe").apply { mkdirs() }
            val file = File(dir, STATE_FILE)
            val root = JSONObject().apply {
                put("darkTheme", state.darkTheme)
                put("language", state.language)
                state.tryOnPhotoUri?.let { put("tryOnPhotoUri", it) }

                put("knownFacts", JSONArray().apply {
                    state.knownFacts.forEach { put(it) }
                })

                put("savedOutfits", JSONArray().apply {
                    state.savedOutfits.forEach { outfit ->
                        put(JSONObject().apply {
                            put("id", outfit.id)
                            put("title", outfit.title)
                            put("occasion", outfit.occasion)
                            put("dateLabel", outfit.dateLabel)
                            put("pieceIds", JSONArray().apply {
                                outfit.pieces.forEach { put(it.id) }
                            })
                        })
                    }
                })
            }
            file.writeText(root.toString())
        }
    }
}
