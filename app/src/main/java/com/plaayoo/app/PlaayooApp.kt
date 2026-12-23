package com.plaayoo.app

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.request.crossfade
import com.plaayoo.app.data.MediaRepository
import com.plaayoo.app.data.Prefs
import com.plaayoo.app.data.ResumeStore
import com.plaayoo.app.data.TrackMemory
import com.plaayoo.app.data.VideoThumbFetcher
import com.plaayoo.app.data.VideoThumbKeyer

class PlaayooApp : Application(), SingletonImageLoader.Factory {

    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        ResumeStore.init(this)
        TrackMemory.init(this)
        com.plaayoo.app.data.NetworkStore.init(this)
        MediaRepository.init(this)
        com.plaayoo.app.data.BingeStore.init(this)
        com.plaayoo.app.data.WatchHistory.init(this)
        com.plaayoo.app.data.ResumeFrames.init(this)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(VideoThumbKeyer())
                add(VideoThumbFetcher.Factory())
            }
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.20).build() }
            .crossfade(120)
            .build()
}
