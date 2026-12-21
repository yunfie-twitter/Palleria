@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.yunfie.illustia.platform

import com.yunfie.illustia.models.Illust
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.Foundation.NSDictionary
import platform.Foundation.NSError
import platform.Foundation.NSMutableDictionary
import platform.Foundation.NSURL
import platform.Foundation.NSUserDefaults
import platform.Photos.PHAccessLevelAddOnly
import platform.Photos.PHAsset
import platform.Photos.PHAssetChangeRequest
import platform.Photos.PHAssetFetchOptions
import platform.Photos.PHAuthorizationStatusAuthorized
import platform.Photos.PHAuthorizationStatusLimited
import platform.Photos.PHPhotoLibrary
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.dispatch_semaphore_create
import platform.darwin.dispatch_semaphore_signal
import platform.darwin.dispatch_semaphore_wait
import platform.darwin.dispatch_time

/**
 * [GallerySaver] の iOS 実装。
 *
 * iOS の写真ライブラリは「ファイル名での照会」ができないため、保存した表示名と
 * `PHAsset.localIdentifier` の対応を [NSUserDefaults] に永続化し、[exists] の判定に使う。
 * これにより「同じ作品を保存するたび写真が重複」「上書き/スキップ設定が効かない」問題を解消する。
 */
class IosGallerySaver : GallerySaver {
    private val library = PHPhotoLibrary.sharedPhotoLibrary()

    override fun saveFromFile(
        sourcePath: String,
        name: String,
        sourceUrl: String,
        responseMimeType: String?,
        clearOld: Boolean,
        illust: Illust?,
        embedMetadata: Boolean,
    ): Boolean {
        if (!ensureAuthorized()) {
            IosAppLogger.warn("GallerySaver", "Photo library access denied; cannot save $name")
            return false
        }
        val displayName = normalizeDisplayName(name, sourceUrl, responseMimeType)
        val url = NSURL.fileURLWithPath(sourcePath)
        val isVideo = responseMimeType?.startsWith("video/") == true || sourcePath.endsWith(".mp4", ignoreCase = true)

        // clearOld: 既存の同一作品アセットを削除してから保存する。
        if (clearOld) {
            deleteAsset(displayName)
        }

        var localIdentifier: String? = null
        val saved =
            memScoped {
                val error = alloc<ObjCObjectVar<NSError?>>()
                val success =
                    library.performChangesAndWait(
                        changeBlock = {
                            val request =
                                if (isVideo) {
                                    PHAssetChangeRequest.creationRequestForAssetFromVideoAtFileURL(url)
                                } else {
                                    PHAssetChangeRequest.creationRequestForAssetFromImageAtFileURL(url)
                                }
                            localIdentifier = request?.placeholderForCreatedAsset?.localIdentifier
                            Unit
                        },
                        error = error.ptr,
                    )
                if (!success) {
                    IosAppLogger.warn("GallerySaver", "Failed to save $name: ${error.value}")
                }
                success
            }

        if (saved) {
            localIdentifier?.let { recordSaved(displayName, it) }
        }
        return saved
    }

    /** 保存済み表示名の索引があれば「存在する」とみなす。 */
    override fun exists(
        name: String,
        sourceUrl: String,
    ): Boolean {
        val displayName = normalizeDisplayName(name, sourceUrl, null)
        return savedIndex()[displayName] != null
    }

    private fun deleteAsset(displayName: String) {
        val identifier = savedIndex()[displayName] ?: return
        val fetch = PHAsset.fetchAssetsWithLocalIdentifiers(listOf(identifier), null)
        if (fetch.count == 0uL) {
            removeSaved(displayName)
            return
        }
        val asset = fetch.objectAtIndex(0uL) as? PHAsset
        if (asset == null) {
            removeSaved(displayName)
            return
        }
        memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            val success =
                library.performChangesAndWait(
                    changeBlock = {
                        PHAssetChangeRequest.deleteAssets(listOf(asset))
                        Unit
                    },
                    error = error.ptr,
                )
            if (!success) {
                IosAppLogger.warn("GallerySaver", "Failed to delete old asset $displayName: ${error.value}")
            }
        }
        removeSaved(displayName)
    }

    private fun normalizeDisplayName(
        name: String,
        sourceUrl: String,
        responseMimeType: String?,
    ): String {
        val lastSegment = name.substringAfterLast('/')
        val currentExt = lastSegment.substringAfterLast('.', "").lowercase()
        if (currentExt in SUPPORTED_EXTENSIONS) return name
        val ext =
            when (responseMimeType) {
                "image/png" -> {
                    "png"
                }

                "image/webp" -> {
                    "webp"
                }

                "image/gif" -> {
                    "gif"
                }

                "video/mp4" -> {
                    "mp4"
                }

                else -> {
                    sourceUrl
                        .substringAfterLast('?')
                        .substringAfterLast('.')
                        .lowercase()
                        .takeIf { it in SUPPORTED_EXTENSIONS } ?: "jpg"
                }
            }
        return "$name.$ext"
    }

    private fun savedIndex(): Map<String, String> {
        val defaults = NSUserDefaults.standardUserDefaults
        val dict = defaults.dictionaryForKey(KEY_SAVED_ASSETS) ?: return emptyMap()
        val result = mutableMapOf<String, String>()
        (dict as? NSDictionary)?.let { d ->
            for (key in d.allKeys) {
                val k = key as? String ?: continue
                val v = d.objectForKey(key) as? String ?: continue
                result[k] = v
            }
        }
        return result
    }

    private fun recordSaved(
        displayName: String,
        localIdentifier: String,
    ) {
        val defaults = NSUserDefaults.standardUserDefaults
        val current = NSMutableDictionary()
        savedIndex().forEach { (k, v) -> current.setObject(v, k) }
        current.setObject(localIdentifier, displayName)
        defaults.setObject(current, KEY_SAVED_ASSETS)
    }

    private fun removeSaved(displayName: String) {
        val defaults = NSUserDefaults.standardUserDefaults
        val current = NSMutableDictionary()
        savedIndex().filterKeys { it != displayName }.forEach { (k, v) -> current.setObject(v, k) }
        defaults.setObject(current, KEY_SAVED_ASSETS)
    }

    private fun ensureAuthorized(): Boolean {
        val semaphore = dispatch_semaphore_create(0) ?: return false
        var granted = false
        PHPhotoLibrary.requestAuthorizationForAccessLevel(PHAccessLevelAddOnly) { status ->
            granted = status == PHAuthorizationStatusAuthorized || status == PHAuthorizationStatusLimited
            dispatch_semaphore_signal(semaphore)
        }
        // 権限ダイアログが応答しない場合に永久待ちしないよう上限を設ける。
        val timeout = dispatch_time(DISPATCH_TIME_NOW, 30_000_000_000L)
        dispatch_semaphore_wait(semaphore, timeout)
        return granted
    }

    private companion object {
        private const val KEY_SAVED_ASSETS = "ios.gallery.savedAssets"
        private val SUPPORTED_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "mp4")
    }
}
