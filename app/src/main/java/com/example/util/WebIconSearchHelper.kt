package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

object WebIconSearchHelper {

    private const val USER_AGENT = "MishwarAndroid/1.0"
    private const val MAX_CACHE_FILES = 150
    private const val MAX_THUMB_PX = 112
    private const val MAX_RESULTS = 12

    private val memoryCache = LruCache<String, ImageBitmap>(160)
    private val failedUrls: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())
    private val loadSemaphore = Semaphore(4)

    fun getFromMemoryCache(url: String?): ImageBitmap? =
        if (url.isNullOrBlank()) null else memoryCache.get(url)

    fun isKnownFailed(url: String?): Boolean =
        !url.isNullOrBlank() && failedUrls.contains(url)

    private val arabicToEnglishKeywords = mapOf(
        "بيت" to "home house",
        "منزل" to "home house",
        "شقة" to "apartment home",
        "عمل" to "office briefcase work",
        "شغل" to "office work",
        "مكتب" to "office desk",
        "شركة" to "building company",
        "مسجد" to "mosque",
        "جامع" to "mosque",
        "مدرسة" to "school",
        "جامعة" to "university",
        "مستشفى" to "hospital",
        "عيادة" to "clinic medical",
        "طبيب" to "doctor medical",
        "صيدلية" to "pharmacy medicine",
        "سوق" to "market shopping",
        "مول" to "shopping mall",
        "بقالة" to "grocery store",
        "متجر" to "shop store",
        "قهوة" to "coffee",
        "مقهى" to "cafe coffee",
        "كافيه" to "cafe coffee",
        "مطعم" to "restaurant food",
        "أكل" to "food restaurant",
        "مخبز" to "bakery bread",
        "خبز" to "bread bakery",
        "بنك" to "bank",
        "مصرف" to "bank",
        "محطة" to "gas station",
        "بنزين" to "fuel gas station",
        "وقود" to "fuel gas station",
        "موقف" to "parking",
        "حديقة" to "park garden",
        "منتزه" to "park",
        "ملعب" to "stadium soccer",
        "نادي" to "gym fitness",
        "جيم" to "gym",
        "مطار" to "airport airplane",
        "فندق" to "hotel",
        "سيارة" to "car",
        "ورشة" to "car repair mechanic",
        "حلاق" to "barber",
        "مكتبة" to "library books",
        "بحر" to "beach sea",
        "شاطئ" to "beach",
        "أهل" to "family home",
        "عائلة" to "family",
        "هاتف" to "phone",
        "جوال" to "smartphone",
        "ماء" to "water",
        "ورد" to "flower",
        "ذهب" to "gold jewelry",
        "ملابس" to "clothes fashion",
        "رياضة" to "sports"
    )

    suspend fun searchWebImages(query: String): List<String> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext emptyList()

        val hasArabic = clean.any { it in '\u0600'..'\u06FF' }
        val englishQuery = if (hasArabic) translateKeywords(clean) else clean

        coroutineScope {
            val wikiJob = async {
                withTimeoutOrNull(4500L) {
                    fetchWikipediaThumbnails(clean, if (hasArabic) "ar" else "en")
                } ?: emptyList()
            }
            val commonsJob = async {
                withTimeoutOrNull(4500L) {
                    fetchWikimediaCommonsThumbnails(clean)
                } ?: emptyList()
            }
            val iconifyJob = async {
                if (englishQuery.isNotBlank()) {
                    withTimeoutOrNull(4000L) {
                        fetchIconifyIcons(englishQuery)
                    } ?: emptyList()
                } else {
                    emptyList()
                }
            }

            val iconify = iconifyJob.await()
            val wiki = wikiJob.await()
            val commons = commonsJob.await()

            // Interleave clean icons and real web photos
            val merged = LinkedHashSet<String>()
            val maxLen = maxOf(iconify.size, wiki.size, commons.size)
            for (i in 0 until maxLen) {
                if (i < iconify.size) merged.add(iconify[i])
                if (i < wiki.size) merged.add(wiki[i])
                if (i < commons.size) merged.add(commons[i])
                if (merged.size >= MAX_RESULTS) break
            }
            merged.toList()
        }
    }

    private fun translateKeywords(arabicQuery: String): String {
        val words = arabicQuery.split(Regex("\\s+"))
        val mapped = words.mapNotNull { word ->
            val stripped = word.removePrefix("ال")
            arabicToEnglishKeywords[word] ?: arabicToEnglishKeywords[stripped]
        }
        return mapped.joinToString(" ").trim()
    }

    private fun fetchIconifyIcons(query: String): List<String> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val jsonStr = httpGet("https://api.iconify.design/search?query=$encoded&limit=16") ?: return emptyList()
        val json = JSONObject(jsonStr)
        val arr = json.optJSONArray("icons") ?: return emptyList()
        val urls = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val iconId = arr.optString(i)
            val parts = iconId.split(":")
            if (parts.size == 2) {
                urls.add("https://api.iconify.design/${parts[0]}/${parts[1]}.png?height=128")
            }
        }
        return urls
    }

    private fun fetchWikipediaThumbnails(query: String, lang: String): List<String> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://$lang.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch=$encoded&gsrlimit=12&prop=pageimages&piprop=thumbnail&pithumbsize=180&format=json"
        val jsonStr = httpGet(url) ?: return emptyList()
        val pages = JSONObject(jsonStr).optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
        val urls = mutableListOf<String>()
        val keys = pages.keys()
        while (keys.hasNext()) {
            val page = pages.optJSONObject(keys.next()) ?: continue
            val thumb = page.optJSONObject("thumbnail")?.optString("source")
            if (!thumb.isNullOrBlank() && thumb.startsWith("https://")) {
                urls.add(thumb)
            }
        }
        return urls
    }

    private fun fetchWikimediaCommonsThumbnails(query: String): List<String> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrnamespace=6&gsrsearch=$encoded&gsrlimit=14&prop=imageinfo&iiprop=url|mime&iiurlwidth=180&format=json"
        val jsonStr = httpGet(url) ?: return emptyList()
        val pages = JSONObject(jsonStr).optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
        val urls = mutableListOf<String>()
        val keys = pages.keys()
        while (keys.hasNext()) {
            val page = pages.optJSONObject(keys.next()) ?: continue
            val infoArr = page.optJSONArray("imageinfo") ?: continue
            if (infoArr.length() == 0) continue
            val info = infoArr.optJSONObject(0) ?: continue
            val mime = info.optString("mime", "")
            val thumb = info.optString("thumburl", "")
            if (thumb.startsWith("https://") &&
                !mime.contains("pdf", true) &&
                !mime.contains("djvu", true) &&
                !mime.contains("tiff", true)
            ) {
                urls.add(thumb)
            }
        }
        return urls
    }

    private fun httpGet(urlStr: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4000
                readTimeout = 4000
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun loadThumbnail(context: Context, url: String): ImageBitmap? {
        memoryCache.get(url)?.let { return it }
        if (failedUrls.contains(url)) return null

        return withContext(Dispatchers.IO) {
            memoryCache.get(url)?.let { return@withContext it }
            if (failedUrls.contains(url)) return@withContext null

            loadSemaphore.withPermit {
                memoryCache.get(url)?.let { return@withPermit it }
                if (failedUrls.contains(url)) return@withPermit null

                val cacheDir = File(context.cacheDir, "web_icons").apply { mkdirs() }
                val cacheFile = File(cacheDir, "${hashUrl(url)}.webp")

                // 1. Check tiny disk cache
                if (cacheFile.exists() && cacheFile.length() > 0L) {
                    val decoded = BitmapFactory.decodeFile(cacheFile.absolutePath)?.asImageBitmap()
                    if (decoded != null) {
                        memoryCache.put(url, decoded)
                        return@withPermit decoded
                    }
                }

                // 2. Download once, downsample to <= MAX_THUMB_PX, save tiny WEBP
                val bytes = downloadImageBytes(url)
                if (bytes == null) {
                    failedUrls.add(url)
                    return@withPermit null
                }
                val bitmap = decodeSampledBitmap(bytes, MAX_THUMB_PX)
                if (bitmap == null) {
                    failedUrls.add(url)
                    return@withPermit null
                }
                val scaled = scaleDownBitmap(bitmap, MAX_THUMB_PX)

                try {
                    FileOutputStream(cacheFile).use { out ->
                        @Suppress("DEPRECATION")
                        scaled.compress(Bitmap.CompressFormat.WEBP, 75, out)
                    }
                    pruneOldCacheFiles(cacheDir)
                } catch (_: Exception) {
                }

                val imgBitmap = scaled.asImageBitmap()
                memoryCache.put(url, imgBitmap)
                imgBitmap
            }
        }
    }

    private fun downloadImageBytes(urlStr: String): ByteArray? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", USER_AGENT)
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.use { input ->
                    val buffer = ByteArrayOutputStream()
                    val data = ByteArray(4096)
                    var n: Int
                    var total = 0
                    while (input.read(data).also { n = it } != -1) {
                        total += n
                        if (total > 1_500_000) return null // Safety cap 1.5MB
                        buffer.write(data, 0, n)
                    }
                    buffer.toByteArray()
                }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun decodeSampledBitmap(bytes: ByteArray, reqSize: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
        var inSampleSize = 1
        while (boundsOpts.outHeight / inSampleSize > reqSize * 2 ||
            boundsOpts.outWidth / inSampleSize > reqSize * 2
        ) {
            inSampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun scaleDownBitmap(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val ratio = minOf(maxDim.toFloat() / w, maxDim.toFloat() / h)
        val newW = maxOf(1, (w * ratio).toInt())
        val newH = maxOf(1, (h * ratio).toInt())
        val scaled = Bitmap.createScaledBitmap(bitmap, newW, newH, true)
        if (scaled != bitmap) bitmap.recycle()
        return scaled
    }

    private fun pruneOldCacheFiles(cacheDir: File) {
        val files = cacheDir.listFiles() ?: return
        if (files.size > MAX_CACHE_FILES) {
            files.sortedBy { it.lastModified() }
                .take(files.size - MAX_CACHE_FILES)
                .forEach { it.delete() }
        }
    }

    private fun hashUrl(url: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
        return digest.take(16).joinToString("") { "%02x".format(it) }
    }
}
