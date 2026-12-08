package com.outfits.attira.fixed.ml

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.util.Log
import androidx.core.content.ContextCompat
import com.outfits.attira.fixed.R
import com.outfits.attira.fixed.model.GarmentCategory
import com.outfits.attira.fixed.model.GarmentItem
import com.outfits.attira.fixed.model.GarmentShape
import com.outfits.attira.fixed.model.WardrobeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.max

data class ExtractedPiece(
    val pngPath: String,
    val originalCropPath: String,
    val suggestedName: String,
    val category: GarmentCategory,
    val shape: GarmentShape,
    val color: WardrobeColor,
    val styleTag: String = "Casual",
    val fabricTag: String = "Cotton"
)

data class ServerRenderResult(
    val pieces: List<ExtractedPiece>,
    val errorMessage: String? = null
)

data class VirtualTryOnResult(
    val imagePath: String? = null,
    val note: String? = null,
    val renderedBy: String? = null,
    val errorMessage: String? = null
)

/**
 * Server-side wardrobe garment extraction client.
 *
 * Uploads the selected photo to the Attira cutout backend (`/v3/wardrobe/render`),
 * receives studio-rendered transparent PNG cutouts from the server, and persists
 * both the server-rendered cutout and the user's original photo locally.
 */
object GarmentExtractor {
    private const val TAG = "GarmentExtractor"
    private const val STORE_FILE = "user_pieces.json"

    private val SERVER_ENDPOINTS = listOf(
        "http://127.0.0.1:8787",   // USB device via `adb reverse tcp:8787 tcp:8787`
        "http://192.168.1.41:8787", // LAN Wi-Fi fallback
        "http://10.0.2.2:8787"     // Android Emulator host loopback
    )

    fun loadSavedUserPieces(context: Context): List<GarmentItem> {
        return runCatching {
            val file = File(File(context.filesDir, "wardrobe"), STORE_FILE)
            if (!file.exists()) return emptyList()
            val arr = JSONArray(file.readText())
            val out = mutableListOf<GarmentItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val pngPath = obj.optString("photoUri", "")
                if (pngPath.isBlank() || !File(pngPath).exists()) continue
                val origPath = obj.optString("originalPhotoUri", "").takeIf {
                    it.isNotBlank() && File(it).exists()
                }
                val cat = runCatching {
                    GarmentCategory.valueOf(obj.optString("category", "TOPS"))
                }.getOrDefault(GarmentCategory.TOPS)
                val col = runCatching {
                    WardrobeColor.valueOf(obj.optString("color", "BLACK"))
                }.getOrDefault(WardrobeColor.BLACK)
                val shape = runCatching {
                    GarmentShape.valueOf(obj.optString("shape", "TSHIRT"))
                }.getOrDefault(GarmentShape.TSHIRT)
                val fallbackRes = obj.optInt("drawableRes", 0).let {
                    if (it != 0) it else fallbackDrawableFor(cat)
                }
                out.add(
                    GarmentItem(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        category = cat,
                        colorName = col,
                        fabricColor = col.swatch,
                        shape = shape,
                        drawableRes = fallbackRes,
                        photoUri = pngPath,
                        originalPhotoUri = origPath?.takeIf { it != pngPath },
                        useOriginalAsDefault = obj.optBoolean("useOriginalAsDefault", false),
                        isHangingUp = false,
                        isNew = true,
                        styleTag = obj.optString("styleTag", "Casual"),
                        fabricTag = obj.optString("fabricTag", "Cotton")
                    )
                )
            }
            out
        }.getOrElse { emptyList() }
    }

    fun saveUserPieces(context: Context, garments: List<GarmentItem>) {
        runCatching {
            val wardrobeDir = File(context.filesDir, "wardrobe").apply { mkdirs() }
            val file = File(wardrobeDir, STORE_FILE)
            val arr = JSONArray()
            garments.filter { it.photoUri != null && !it.isHangingUp }.forEach { item ->
                arr.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("name", item.name)
                        put("category", item.category.name)
                        put("color", item.colorName.name)
                        put("shape", item.shape.name)
                        put("drawableRes", item.drawableRes)
                        put("photoUri", item.photoUri)
                        item.originalPhotoUri?.let { put("originalPhotoUri", it) }
                        put("useOriginalAsDefault", item.useOriginalAsDefault)
                        put("styleTag", item.styleTag)
                        put("fabricTag", item.fabricTag)
                    }
                )
            }
            file.writeText(arr.toString())
        }
    }

    fun fallbackDrawableFor(category: GarmentCategory): Int = when (category) {
        GarmentCategory.TOPS -> R.drawable.garment_maroon_top
        GarmentCategory.BOTTOMS -> R.drawable.garment_blue_jeans
        GarmentCategory.SHOES -> R.drawable.garment_black_sandal
    }

    data class PreparedUpload(
        val origPath: String,
        val jpegBytes: ByteArray
    )

    /**
     * Decodes a picked photo ONCE off the main thread, saves a local original copy for
     * instant "Hanging it up…" preview + detail toggle, and prepares compressed JPEG bytes
     * for the cutout server.
     */
    suspend fun prepareUploadSource(context: Context, uri: Uri, index: Int): PreparedUpload? =
        withContext(Dispatchers.IO) {
            val bitmap = decodeSoftwareBitmap(context, uri, maxSide = 1200) ?: return@withContext null
            val jpegBytes = ByteArrayOutputStream().use { baos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, baos)
                baos.toByteArray()
            }
            val origPath = saveJpgBytes(context, jpegBytes, "orig_${index}") ?: return@withContext null
            PreparedUpload(origPath = origPath, jpegBytes = jpegBytes)
        }

    suspend fun saveTryOnPhoto(context: Context, uri: Uri): String? =
        withContext(Dispatchers.IO) {
            val bitmap = decodeSoftwareBitmap(context, uri, maxSide = 1200) ?: return@withContext null
            val bytes = ByteArrayOutputStream().use { baos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, baos)
                baos.toByteArray()
            }
            saveJpgBytes(context, bytes, "tryon_profile")
        }

    /**
     * Uploads a prepared photo to the cutout server (`POST /v3/wardrobe/render`)
     * and saves the returned transparent PNG cutouts locally.
     * If the server is unreachable (e.g., USB unplugged), falls back cleanly to saving
     * the original photo as a wardrobe piece so uploads never break offline.
     */
    suspend fun renderPreparedOnServer(
        context: Context,
        prepared: PreparedUpload,
        index: Int
    ): ServerRenderResult = withContext(Dispatchers.IO) {
        val responseJson = postToRenderServer(prepared.jpegBytes)
            ?: return@withContext ServerRenderResult(
                pieces = listOf(
                    ExtractedPiece(
                        pngPath = prepared.origPath,
                        originalCropPath = prepared.origPath,
                        suggestedName = "Uploaded piece",
                        category = GarmentCategory.TOPS,
                        shape = GarmentShape.TSHIRT,
                        color = WardrobeColor.BLACK,
                        styleTag = "Casual",
                        fabricTag = "Cotton"
                    )
                ),
                errorMessage = "Server offline — saved original photo to your rail."
            )

        val piecesArray = responseJson.optJSONArray("pieces")
        if (piecesArray == null || piecesArray.length() == 0) {
            return@withContext ServerRenderResult(
                pieces = emptyList(),
                errorMessage = "Server could not detect a garment in that photo."
            )
        }

        val out = mutableListOf<ExtractedPiece>()
        for (i in 0 until piecesArray.length()) {
            val obj = piecesArray.getJSONObject(i)
            val b64 = obj.optString("pngBase64", "")
            if (b64.isBlank()) continue
            val pngBytes = Base64.decode(b64, Base64.DEFAULT)
            val pngPath = savePngBytes(context, pngBytes, "server_cutout_${index}_${i}")
                ?: continue

            val category = runCatching {
                GarmentCategory.valueOf(obj.optString("category", "TOPS"))
            }.getOrDefault(GarmentCategory.TOPS)
            val shape = runCatching {
                GarmentShape.valueOf(obj.optString("shape", "TSHIRT"))
            }.getOrDefault(GarmentShape.TSHIRT)
            val color = runCatching {
                WardrobeColor.valueOf(obj.optString("color", "BLACK"))
            }.getOrDefault(WardrobeColor.BLACK)

            out.add(
                ExtractedPiece(
                    pngPath = pngPath,
                    originalCropPath = prepared.origPath,
                    suggestedName = obj.optString("name", "${color.displayName} piece"),
                    category = category,
                    shape = shape,
                    color = color,
                    styleTag = obj.optString("styleTag", "Casual"),
                    fabricTag = obj.optString("fabricTag", "Cotton")
                )
            )
        }

        ServerRenderResult(
            pieces = out,
            errorMessage = if (out.isEmpty()) "Server returned empty cutout image." else null
        )
    }

    suspend fun renderVirtualTryOn(
        context: Context,
        personPhotoPath: String,
        pieces: List<GarmentItem>
    ): VirtualTryOnResult = withContext(Dispatchers.IO) {
        val personFile = File(personPhotoPath)
        if (!personFile.exists()) {
            return@withContext VirtualTryOnResult(errorMessage = "Choose a full-body photo first.")
        }
        val personBytes = runCatching {
            val bmp = BitmapFactory.decodeFile(personFile.absolutePath)
                ?: return@runCatching personFile.readBytes()
            val maxSide = max(bmp.width, bmp.height)
            val scaled = if (maxSide > 1024) {
                val sc = 1024f / maxSide.toFloat()
                Bitmap.createScaledBitmap(
                    bmp,
                    (bmp.width * sc).toInt().coerceAtLeast(1),
                    (bmp.height * sc).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                bmp
            }
            ByteArrayOutputStream().use { baos ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 90, baos)
                baos.toByteArray()
            }
        }.getOrNull() ?: return@withContext VirtualTryOnResult(errorMessage = "Could not read your try-on photo.")

        val piecesJson = JSONArray()
        pieces.forEach { item ->
            val piecePngB64 = encodePiecePngBase64(context, item) ?: return@forEach
            piecesJson.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("name", item.name)
                    put("category", item.category.name)
                    put("shape", item.shape.name)
                    put("color", item.colorName.name)
                    put("pngBase64", piecePngB64)
                }
            )
        }
        if (piecesJson.length() == 0) {
            return@withContext VirtualTryOnResult(errorMessage = "No garment cutouts available to try on.")
        }

        val payload = JSONObject().apply {
            put("personImageBase64", Base64.encodeToString(personBytes, Base64.NO_WRAP))
            put("pieces", piecesJson)
        }
        val resp = postJsonToServer("/v3/tryon/render", payload, readTimeoutMs = 150000)
            ?: return@withContext VirtualTryOnResult(errorMessage = "Try-on server offline — ensure USB reverse or Wi-Fi server is running.")

        if (!resp.optBoolean("ok", false)) {
            return@withContext VirtualTryOnResult(
                errorMessage = resp.optString("error", "Try-on could not process this photo.")
            )
        }
        val resultB64 = resp.optString("resultBase64", "")
        if (resultB64.isBlank()) {
            return@withContext VirtualTryOnResult(errorMessage = "Server returned an empty try-on image.")
        }
        val jpgBytes = Base64.decode(resultB64, Base64.DEFAULT)
        val outPath = saveJpgBytes(context, jpgBytes, "vto_result")
            ?: return@withContext VirtualTryOnResult(errorMessage = "Could not save try-on image.")

        VirtualTryOnResult(
            imagePath = outPath,
            note = resp.optString("note").takeIf { it.isNotBlank() },
            renderedBy = resp.optString("renderedBy").takeIf { it.isNotBlank() }
        )
    }

    private fun encodePiecePngBase64(context: Context, item: GarmentItem): String? {
        return runCatching {
            val path = item.photoUri
            if (!path.isNullOrBlank() && File(path).exists() && path.endsWith(".png", ignoreCase = true)) {
                val raw = File(path).readBytes()
                return@runCatching Base64.encodeToString(raw, Base64.NO_WRAP)
            }
            val bmp: Bitmap? = if (!path.isNullOrBlank() && File(path).exists()) {
                BitmapFactory.decodeFile(path)
            } else {
                val d = ContextCompat.getDrawable(context, item.drawableRes)
                if (d != null) {
                    val w = d.intrinsicWidth.coerceAtLeast(512)
                    val h = d.intrinsicHeight.coerceAtLeast(512)
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { canvasBmp ->
                        val c = Canvas(canvasBmp)
                        d.setBounds(0, 0, c.width, c.height)
                        d.draw(c)
                    }
                } else null
            }
            if (bmp == null) return@runCatching null
            val pngBytes = ByteArrayOutputStream().use { baos ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
                baos.toByteArray()
            }
            Base64.encodeToString(pngBytes, Base64.NO_WRAP)
        }.getOrNull()
    }

    private fun postJsonToServer(path: String, payload: JSONObject, readTimeoutMs: Int = 45000): JSONObject? {
        val bytes = payload.toString().toByteArray(Charsets.UTF_8)
        for (base in SERVER_ENDPOINTS) {
            var conn: HttpURLConnection? = null
            try {
                val url = URL("$base$path")
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 2500
                    readTimeout = readTimeoutMs
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setFixedLengthStreamingMode(bytes.size)
                }
                conn.outputStream.use { it.write(bytes) }
                val code = conn.responseCode
                if (code in 200..299) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    return JSONObject(body)
                } else {
                    Log.w(TAG, "Server $base$path returned HTTP $code")
                }
            } catch (e: java.net.SocketTimeoutException) {
                Log.w(TAG, "Server $base$path timed out: ${e.message}")
            } catch (e: Exception) {
                Log.w(TAG, "Server $base$path unreachable: ${e.message}")
            } finally {
                conn?.disconnect()
            }
        }
        return null
    }

    private fun postToRenderServer(jpegBytes: ByteArray): JSONObject? {
        for (base in SERVER_ENDPOINTS) {
            var conn: HttpURLConnection? = null
            try {
                val url = URL("$base/v3/wardrobe/render")
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 2500
                    readTimeout = 150000
                    setRequestProperty("Content-Type", "image/jpeg")
                    setFixedLengthStreamingMode(jpegBytes.size)
                }
                conn.outputStream.use { it.write(jpegBytes) }
                val code = conn.responseCode
                if (code in 200..299) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(body)
                    Log.d(
                        TAG,
                        "Server rendered via $base ($code) renderedBy=${json.optString("renderedBy")} aiRerendered=${json.optBoolean("aiRerendered")}"
                    )
                    return json
                } else {
                    Log.w(TAG, "Server $base returned HTTP $code")
                }
            } catch (e: java.net.SocketTimeoutException) {
                Log.w(TAG, "Server $base timed out: ${e.message}")
            } catch (e: Exception) {
                Log.w(TAG, "Server $base unreachable: ${e.message}")
            } finally {
                conn?.disconnect()
            }
        }
        return null
    }

    private fun decodeSoftwareBitmap(context: Context, uri: Uri, maxSide: Int): Bitmap? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val side = max(info.size.width, info.size.height)
                    if (side > maxSide) {
                        val scale = maxSide.toFloat() / side.toFloat()
                        decoder.setTargetSize(
                            (info.size.width * scale).toInt().coerceAtLeast(1),
                            (info.size.height * scale).toInt().coerceAtLeast(1)
                        )
                    }
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                var sample = 1
                while (max(bounds.outWidth, bounds.outHeight) / sample > maxSide) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)
                }
            }
        }.getOrNull()
    }

    private fun savePngBytes(context: Context, bytes: ByteArray, prefix: String): String? {
        return runCatching {
            val wardrobeDir = File(context.filesDir, "wardrobe").apply { mkdirs() }
            val dest = File(wardrobeDir, "${prefix}_${System.currentTimeMillis()}.png")
            FileOutputStream(dest).use { it.write(bytes) }
            dest.absolutePath
        }.getOrNull()
    }

    private fun saveJpgBytes(context: Context, bytes: ByteArray, prefix: String): String? {
        return runCatching {
            val wardrobeDir = File(context.filesDir, "wardrobe").apply { mkdirs() }
            val dest = File(wardrobeDir, "${prefix}_${System.currentTimeMillis()}.jpg")
            FileOutputStream(dest).use { it.write(bytes) }
            dest.absolutePath
        }.getOrNull()
    }
}
