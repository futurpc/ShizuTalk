package app.shizutalk.calls

import android.content.Context
import android.graphics.ImageDecoder
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class PhotoCache<V : Any>(private val capacity: Int) {
    class Entry<V>(val value: V?, val version: Int)

    private val entries = object : LinkedHashMap<String, Entry<V>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry<V>>?) = size > capacity
    }

    @Volatile
    var version = 0
        private set

    @Synchronized
    fun peek(key: String): V? = entries[key]?.value

    @Synchronized
    fun fresh(key: String): Entry<V>? = entries[key]?.takeIf { it.version == version }

    @Synchronized
    fun put(key: String, value: V?, version: Int) {
        if (version >= (entries[key]?.version ?: Int.MIN_VALUE)) entries[key] = Entry(value, version)
    }

    @Synchronized
    fun invalidate(): Int = ++version
}

object ContactPhotos {
    private val cache = PhotoCache<ImageBitmap>(capacity = 200)
    private val io = Dispatchers.IO.limitedParallelism(1)
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    fun key(number: String?): String? {
        if (number.isNullOrBlank() || number.any { it.isLetter() }) return null
        val digits = number.filter { it in '0'..'9' }
        if (digits.length < 3) return null
        return if (number.trimStart().startsWith('+')) "+$digits" else digits
    }

    fun peek(key: String?): ImageBitmap? = key?.let(cache::peek)

    fun refresh() {
        _version.value = cache.invalidate()
    }

    suspend fun load(context: Context, key: String, sizePx: Int): ImageBitmap? {
        cache.fresh(key)?.let { return it.value }
        return withContext(io) {
            cache.fresh(key)?.let { return@withContext it.value }
            val version = cache.version
            val photo = decode(context, key, sizePx)
            cache.put(key, photo, version)
            photo
        }
    }

    private fun decode(context: Context, number: String, sizePx: Int): ImageBitmap? =
        CallLogLookup.photoUris(context, number).firstNotNullOfOrNull { uri ->
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val side = minOf(info.size.width, info.size.height)
                    if (side != sizePx && side > 0) {
                        val scale = sizePx.toFloat() / side
                        decoder.setTargetSize(
                            (info.size.width * scale).roundToInt().coerceAtLeast(1),
                            (info.size.height * scale).roundToInt().coerceAtLeast(1),
                        )
                    }
                }.asImageBitmap()
            }.getOrNull()
        }
}
