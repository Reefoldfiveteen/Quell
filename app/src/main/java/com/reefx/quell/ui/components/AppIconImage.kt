package com.reefx.quell.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.reefx.quell.ui.theme.QuellIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Ultra-lean byte-budgeted app icon memory cache (strict 1 MB cap, 56px decode ceiling,
 * and Semaphore(2) decode throttling) so Quell stays minimal in RAM even when scrolling
 * hundreds of installed packages.
 */
object AppIconMemoryCache {
    private const val MAX_CACHE_KB = 1024 // 1 MB hard RAM ceiling
    private val decodeSemaphore = Semaphore(permits = 2)

    private val cache = object : LruCache<String, Bitmap>(MAX_CACHE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }

    fun get(packageName: String): ImageBitmap? = cache.get(packageName)?.asImageBitmap()

    fun put(packageName: String, bitmap: Bitmap) {
        cache.put(packageName, bitmap)
    }

    fun currentSizeKb(): Int = cache.size()

    fun trimToHalf() {
        cache.trimToSize(MAX_CACHE_KB / 2)
    }

    fun clear() {
        cache.evictAll()
    }

    suspend fun loadThrottled(block: () -> Bitmap?): Bitmap? = decodeSemaphore.withPermit {
        withContext(Dispatchers.IO) { block() }
    }
}

@Composable
fun AppIconImage(
    packageName: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp
) {
    val context = LocalContext.current
    var bitmap by remember(packageName) {
        mutableStateOf(AppIconMemoryCache.get(packageName))
    }

    LaunchedEffect(packageName) {
        if (bitmap == null) {
            val loaded = AppIconMemoryCache.loadThrottled {
                runCatching {
                    val drawable = context.packageManager.getApplicationIcon(packageName)
                    drawableToScaledBitmap(drawable, 56)
                }.getOrNull()
            }
            if (loaded != null) {
                AppIconMemoryCache.put(packageName, loaded)
                bitmap = loaded.asImageBitmap()
            }
        }
    }

    val shape = RoundedCornerShape(12.dp)
    if (bitmap != null) {
        Image(
            bitmap = bitmap!!,
            contentDescription = contentDescription,
            modifier = modifier
                .size(size)
                .clip(shape)
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = QuellIcons.Android,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(size * 0.56f)
            )
        }
    }
}

private fun drawableToScaledBitmap(drawable: Drawable, targetPx: Int): Bitmap {
    if (drawable is BitmapDrawable && drawable.bitmap != null) {
        val src = drawable.bitmap
        return if (src.width > targetPx || src.height > targetPx) {
            Bitmap.createScaledBitmap(src, targetPx, targetPx, true)
        } else {
            src
        }
    }
    val width = drawable.intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(targetPx) ?: targetPx
    val height = drawable.intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(targetPx) ?: targetPx
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)
    return bmp
}
