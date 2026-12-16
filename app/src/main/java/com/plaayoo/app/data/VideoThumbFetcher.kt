package com.plaayoo.app.data

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.Size
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Loads video thumbnails from the system's own thumbnail cache (API 29+), which is far
 * faster than decoding a frame ourselves. Older devices fall back to MediaMetadataRetriever.
 */
class VideoThumbFetcher(
    private val data: VideoThumb,
    private val options: Options,
) : Fetcher {

    override suspend fun fetch(): FetchResult? = withContext(Dispatchers.IO) {
        val ctx = options.context
        val bitmap: Bitmap? = if (Build.VERSION.SDK_INT >= 29) {
            runCatching { ctx.contentResolver.loadThumbnail(data.uri, Size(512, 288), null) }.getOrNull()
        } else {
            runCatching {
                MediaMetadataRetriever().run {
                    try {
                        setDataSource(ctx, data.uri)
                        val frame = getFrameAtTime(2_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        frame?.let { scale(it) }
                    } finally {
                        release()
                    }
                }
            }.getOrNull()
        }
        bitmap?.let { ImageFetchResult(image = it.asImage(), isSampled = true, dataSource = DataSource.DISK) }
    }

    private fun scale(b: Bitmap): Bitmap {
        val w = 512
        if (b.width <= w) return b
        val h = (b.height * w.toFloat() / b.width).toInt()
        return Bitmap.createScaledBitmap(b, w, h, true).also { if (it !== b) b.recycle() }
    }

    class Factory : Fetcher.Factory<VideoThumb> {
        override fun create(data: VideoThumb, options: Options, imageLoader: ImageLoader): Fetcher =
            VideoThumbFetcher(data, options)
    }
}

class VideoThumbKeyer : Keyer<VideoThumb> {
    override fun key(data: VideoThumb, options: Options): String = "vthumb:${data.id}:${data.dateModified}"
}
