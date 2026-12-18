package com.yunfie.illustia.data

import com.yunfie.illustia.models.NetworkMode
import com.yunfie.illustia.models.pixiv.UgoiraFrame
import com.yunfie.illustia.models.pixiv.UgoiraPlayback
import com.yunfie.illustia.platform.FileSystem
import io.ktor.client.engine.okhttp.OkHttp
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/** JVM 側の [UgoiraArchive]。ZIP をメモリ上で開き、必要なエントリだけを展開する。 */
class JvmUgoiraArchive(
    private val fileSystem: FileSystem,
) : UgoiraArchive {
    override fun extract(
        archivePath: String,
        stagingDir: String,
        requiredFiles: Set<String>,
    ) {
        val bytes =
            fileSystem.readBytes(archivePath)
                ?: throw PixivApiException(0, "ugoira archive could not be read")
        fileSystem.makeDirectories(stagingDir)
        val extracted = HashSet<String>()
        var totalBytes = 0L
        var count = 0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                count += 1
                val name = entry.name.replace('\\', '/')
                UgoiraValidation.relativePath(name)
                val declaredSize = entry.size.takeIf { it >= 0L } ?: 0L
                val declaredCompressed = entry.compressedSize.takeIf { it >= 0L } ?: 0L
                UgoiraValidation.entry(
                    count = count,
                    isDirectory = entry.isDirectory,
                    size = declaredSize,
                    name = name,
                    required = requiredFiles,
                    extracted = extracted,
                    compressedSize = declaredCompressed,
                )
                if (!entry.isDirectory && name in requiredFiles) {
                    var entryBytes = 0L
                    fileSystem.openWrite("$stagingDir/$name").use { handle ->
                        val buffer = ByteArray(STREAM_BUFFER_SIZE)
                        while (true) {
                            val read = zip.read(buffer)
                            if (read < 0) break
                            entryBytes += read
                            totalBytes += read
                            if (entryBytes > UgoiraValidation.MAX_ENTRY_BYTES) {
                                throw PixivApiException(0, "ugoira frame exceeds the entry size limit")
                            }
                            UgoiraValidation.totalBytes(totalBytes)
                            handle.write(buffer, 0, read)
                        }
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        UgoiraValidation.complete(requiredFiles, extracted)
    }

    private companion object {
        const val STREAM_BUFFER_SIZE = 64 * 1024
    }
}

/** JVM(デスクトップ) 側の [IllustiaRepositoryCore] 実装。HTTP エンジンだけ OkHttp に差し替える。 */
class JvmIllustiaRepository(
    persistence: RepositoryPersistence,
    fileSystem: FileSystem,
    ugoiraArchive: UgoiraArchive,
) : IllustiaRepositoryCore(
        persistence = persistence,
        fileSystem = fileSystem,
        engineFactory = { _: NetworkMode -> OkHttp.create() },
    ) {
    private val ugoiraCache = UgoiraCacheCommon(fileSystem, ugoiraArchive)

    override suspend fun prepareUgoira(
        url: String,
        cacheDir: String,
        frames: List<UgoiraFrame>,
    ): UgoiraPlayback = ugoiraCache.prepare(httpClient, defaultSigner(), url, cacheDir, frames)
}
