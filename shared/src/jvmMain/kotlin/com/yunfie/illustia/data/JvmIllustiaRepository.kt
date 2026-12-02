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
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val name = entry.name.replace('\\', '/')
                if (!entry.isDirectory && name in requiredFiles && extracted.add(name)) {
                    if (name.startsWith("/") || name.split('/').any { it == ".." }) {
                        throw PixivApiException(0, "invalid ugoira entry")
                    }
                    fileSystem.openWrite("$stagingDir/$name").use { handle ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = zip.read(buffer)
                            if (read < 0) break
                            totalBytes += read
                            if (totalBytes > MAX_ENTRY_BYTES) throw PixivApiException(0, "ugoira archive too large")
                            handle.write(buffer, 0, read)
                        }
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
    }

    private companion object {
        const val MAX_ENTRY_BYTES = 64L * 1024 * 1024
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
