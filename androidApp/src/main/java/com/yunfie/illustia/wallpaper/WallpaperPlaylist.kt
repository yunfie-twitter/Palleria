package com.yunfie.illustia.wallpaper

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.yunfie.illustia.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.random.Random

object WallpaperPlaylistScheduler {
    private const val ACTION = "com.yunfie.illustia.wallpaper.ROTATE"

    fun setEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        val alarm = context.getSystemService(AlarmManager::class.java)
        val operation =
            PendingIntent.getBroadcast(
                context,
                7401,
                Intent(context, WallpaperPlaylistReceiver::class.java).setAction(ACTION),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        alarm.cancel(operation)
        if (enabled && LiveWallpaperSupport.isSupported()) {
            context.sendBroadcast(Intent(context, WallpaperPlaylistReceiver::class.java).setAction(ACTION))
            alarm.setInexactRepeating(
                AlarmManager.RTC,
                System.currentTimeMillis() + TimeUnit.HOURS.toMillis(6),
                TimeUnit.HOURS.toMillis(6),
                operation,
            )
        }
    }
}

class WallpaperPlaylistReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val pending = goAsync()
        // goAsync() の結果は 10s 以内に finish する必要がある。完了時に確実にキャンセルする。
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        scope.launch {
            try {
                val store = SettingsStore(context.applicationContext)
                if (!store.read().wallpaperPlaylistEnabled) return@launch
                val image = File(store.savedIllustDir()).randomWallpaperFile() ?: return@launch
                val bitmap = WallpaperPlaylistDecoder.decodeSampled(image) ?: return@launch
                try {
                    WallpaperManager.getInstance(context).setBitmap(bitmap)
                } finally {
                    bitmap.recycle()
                }
            } catch (_: Throwable) {
                // レシーバはクラッシュさせない（次周期に再試行される）。
            } finally {
                pending.finish()
                scope.cancel()
            }
        }
    }
}

/**
 * 壁紙用ビットマップのデコード。inSampleSize を計算して巨大画像のフル解像度展開を防ぐ（H8）。
 * ロジック（[computeInSampleSize]）は端末非依存でテスト可能。
 */
object WallpaperPlaylistDecoder {
    private const val MAX_WALLPAPER_DIMENSION = 1920

    fun decodeSampled(image: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(image.absolutePath, bounds)
        val options =
            BitmapFactory.Options().apply {
                inSampleSize =
                    computeInSampleSize(
                        srcWidth = bounds.outWidth,
                        srcHeight = bounds.outHeight,
                        reqWidth = MAX_WALLPAPER_DIMENSION,
                        reqHeight = MAX_WALLPAPER_DIMENSION,
                    )
            }
        return BitmapFactory.decodeFile(image.absolutePath, options)
    }

    /** BitmapFactory が要求する 2 の冪の inSampleSize を返す。寸法不正時は 1。 */
    fun computeInSampleSize(
        srcWidth: Int,
        srcHeight: Int,
        reqWidth: Int,
        reqHeight: Int,
    ): Int {
        if (intArrayOf(srcWidth, srcHeight, reqWidth, reqHeight).any { it <= 0 }) {
            return 1
        }
        var sampleSize = 1
        while ((srcWidth / sampleSize) > reqWidth || (srcHeight / sampleSize) > reqHeight) {
            sampleSize *= 2
        }
        return sampleSize
    }
}

private const val MAX_WALLPAPER_SEARCH_DEPTH = 3
private val WallpaperImageExtensions = setOf("jpg", "jpeg", "png", "webp")

private fun File.randomWallpaperFile(random: Random = Random.Default): File? {
    if (!isDirectory) {
        return if (isFile && extension.lowercase() in WallpaperImageExtensions) this else null
    }
    val directFiles =
        listFiles { file ->
            file.isFile && file.extension.lowercase() in WallpaperImageExtensions
        }
    return if (!directFiles.isNullOrEmpty()) {
        directFiles[random.nextInt(directFiles.size)]
    } else {
        var selected: File? = null
        var candidateCount = 0
        walkTopDown().maxDepth(MAX_WALLPAPER_SEARCH_DEPTH).forEach { file ->
            if (file.isFile && file.extension.lowercase() in WallpaperImageExtensions) {
                candidateCount += 1
                if (random.nextInt(candidateCount) == 0) selected = file
            }
        }
        selected
    }
}
