package com.yunfie.illustia.settings

import com.yunfie.illustia.data.PersistedAuth
import com.yunfie.illustia.data.RepositoryPersistence
import com.yunfie.illustia.models.Illust
import com.yunfie.illustia.models.MAX_SESSION_LIFETIME_SECONDS
import com.yunfie.illustia.models.PixivSession
import com.yunfie.illustia.models.SESSION_EXPIRY_SKEW_MILLIS
import com.yunfie.illustia.models.SavedIllust
import com.yunfie.illustia.models.SavedIllustPage
import com.yunfie.illustia.platform.FileSystem
import com.yunfie.illustia.platform.currentTimeMillis
import com.yunfie.illustia.platform.sha256Hex
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Properties

private const val KEY_SETTINGS_JSON = "illustia.settings.v1"
private const val KEY_REFRESH_TOKEN = "illustia.secure.refreshToken"
private const val KEY_CACHED_SESSION = "illustia.secure.oauthSession"
private const val KEY_PIN_HASH = "illustia.secure.pinHash"
private const val KEY_UNLOCK_CODE_HASH = "illustia.secure.unlockCodeHash"
private const val KEY_SAVED_ILLUSTS = "illustia.savedIllusts.v1"
private const val KEY_STARTUP_ACCOUNT_HASH = "illustia.startup.accountHash"

private const val STARTUP_VIEW_HISTORY_LIMIT = 30

/** `java.util.Properties` をファイルに永続化するだけの簡易キーバリューストア。 */
private class FileKeyValueStore(
    private val file: File,
) {
    private val properties = Properties()

    init {
        runCatching {
            if (file.isFile) file.inputStream().use { properties.load(it) }
        }
    }

    fun string(key: String): String? = properties.getProperty(key)?.takeIf { it.isNotBlank() }

    fun put(
        key: String,
        value: String?,
    ) {
        if (value.isNullOrBlank()) properties.remove(key) else properties[key] = value
        save()
    }

    private fun save() {
        runCatching {
            file.parentFile?.mkdirs()
            file.outputStream().use { properties.store(it, null) }
        }
    }
}

@Serializable
private data class PersistedSessionJson(
    val access: String,
    val refresh: String,
    val user: Long? = null,
    val expires: Long = 0L,
)

@Serializable
private data class SavedIllustJson(
    val illustId: Long,
    val title: String,
    val artistName: String,
    val artistId: Long,
    val thumbUrl: String,
    val localCoverPath: String? = null,
    val localPagePathsJson: String,
    val pageCount: Int,
    val savedAt: Long,
    val saveGroup: String,
    val xRestrict: Int,
)

internal object JvmSettingsCodec {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    fun encode(settings: AppSettings): String = json.encodeToString(AppSettings.serializer(), settings.copy(refreshToken = ""))

    fun decode(raw: String): AppSettings = json.decodeFromString(AppSettings.serializer(), raw)
}

class JvmSettingsStore(
    private val fileSystem: FileSystem,
    private val cacheDir: String,
    storeDirectory: File = File(System.getProperty("user.home"), ".palleria"),
) : SettingsFacade,
    RepositoryPersistence {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    private val store = FileKeyValueStore(File(storeDirectory, "settings.properties"))
    private val savedIllustsSerializer = ListSerializer(SavedIllustJson.serializer())

    override suspend fun readSettings(viewHistoryLimit: Int?): AppSettings = loadSettings(viewHistoryLimit)

    override suspend fun readStartupSettings(): AppSettings = loadSettings(STARTUP_VIEW_HISTORY_LIMIT)

    override suspend fun readFeedSettings(): AppSettings = loadSettings(viewHistoryLimit = 0)

    override suspend fun readFullViewHistory(): List<Illust> = loadSettings(null).viewHistory

    override suspend fun readAuth(): PersistedAuth {
        val settings = loadSettings(viewHistoryLimit = 0)
        return PersistedAuth(refreshToken = settings.refreshToken, networkMode = settings.pixivNetworkMode)
    }

    override suspend fun writeSettings(
        settings: AppSettings,
        baseSettings: AppSettings?,
    ): AppSettings {
        store.put(
            KEY_REFRESH_TOKEN,
            settings.refreshToken.takeIf { it.isNotBlank() && it != STARTUP_TOKEN_PLACEHOLDER },
        )
        store.put(KEY_SETTINGS_JSON, JvmSettingsCodec.encode(settings))
        return settings
    }

    override suspend fun persistAuth(session: PixivSession) {
        store.put(KEY_REFRESH_TOKEN, session.refreshToken)
        val payload =
            PersistedSessionJson(
                access = session.accessToken,
                refresh = session.refreshToken,
                user = session.userId,
                expires = session.expiresAtMillis,
            )
        store.put(KEY_CACHED_SESSION, json.encodeToString(PersistedSessionJson.serializer(), payload))
        store.put(KEY_STARTUP_ACCOUNT_HASH, session.refreshToken.sha256Hex())
    }

    override suspend fun clearSensitive() {
        store.put(KEY_REFRESH_TOKEN, null)
        store.put(KEY_CACHED_SESSION, null)
        store.put(KEY_STARTUP_ACCOUNT_HASH, null)
        store.put(KEY_SAVED_ILLUSTS, null)
        store.string(KEY_SETTINGS_JSON)?.let { raw ->
            runCatching { JvmSettingsCodec.decode(raw) }.getOrNull()?.let { current ->
                val scrubbed =
                    current.copy(
                        refreshToken = "",
                        discordToken = "",
                        accounts = emptyList(),
                        activeAccountIndex = -1,
                    )
                store.put(KEY_SETTINGS_JSON, JvmSettingsCodec.encode(scrubbed))
            }
        }
    }

    override fun readStartupAccountHash(): String {
        val cached = store.string(KEY_STARTUP_ACCOUNT_HASH)
        if (!cached.isNullOrBlank()) return cached
        val token = store.string(KEY_REFRESH_TOKEN) ?: return ""
        val hash = token.sha256Hex()
        store.put(KEY_STARTUP_ACCOUNT_HASH, hash)
        return hash
    }

    override fun homeCacheDirectory(): String = "$cacheDir/home-feed"

    override fun cachedSession(): PixivSession? {
        val refreshToken = store.string(KEY_REFRESH_TOKEN) ?: return null
        val raw = store.string(KEY_CACHED_SESSION) ?: return null
        return runCatching {
            val parsed = json.decodeFromString(PersistedSessionJson.serializer(), raw)
            val now = currentTimeMillis()
            if (parsed.refresh != refreshToken) return null
            if (parsed.expires <= now + SESSION_EXPIRY_SKEW_MILLIS) return null
            if (parsed.expires > now + MAX_SESSION_LIFETIME_SECONDS * 1000) return null
            if (parsed.access.isBlank()) return null
            PixivSession(parsed.access, refreshToken, parsed.user?.takeIf { it > 0 }, parsed.expires)
        }.getOrNull()
    }

    override suspend fun getSavedIllusts(): List<SavedIllust> = loadSavedIllusts().map { it.toModel() }

    override suspend fun getSavedIllustIllustId(illustId: Long): Long? =
        loadSavedIllusts().firstOrNull { it.illustId == illustId }?.illustId

    override suspend fun saveSavedIllust(
        illust: SavedIllust,
        pages: List<SavedIllustPage>,
    ) {
        val existing = loadSavedIllusts().filterNot { it.illustId == illust.illustId }
        val pagePaths = json.encodeToString(ListSerializer(String.serializer()), pages.sortedBy { it.pageIndex }.map { it.localPath })
        val entry =
            SavedIllustJson(
                illustId = illust.illustId,
                title = illust.title,
                artistName = illust.artistName,
                artistId = illust.artistId,
                thumbUrl = illust.thumbUrl,
                localCoverPath = illust.localCoverPath,
                localPagePathsJson = pagePaths,
                pageCount = illust.pageCount,
                savedAt = illust.savedAt,
                saveGroup = illust.saveGroup,
                xRestrict = illust.xRestrict,
            )
        persistSavedIllusts(existing + entry)
    }

    override suspend fun deleteSavedIllust(illustId: Long) {
        persistSavedIllusts(loadSavedIllusts().filterNot { it.illustId == illustId })
    }

    override suspend fun getSavedIllustStorageBytes(): Long {
        val directory = savedIllustDir()
        return fileSystem
            .list(directory)
            .sumOf { name -> fileSystem.stat("$directory/$name")?.takeIf { !it.isDirectory }?.size ?: 0L }
    }

    override fun savedIllustDir(): String = "$cacheDir/saved"

    override fun hasPinSet(): Boolean = !store.string(KEY_PIN_HASH).isNullOrBlank()

    override suspend fun savePinHash(pin: String) {
        store.put(KEY_PIN_HASH, pin.sha256Hex())
    }

    override suspend fun verifyPin(pin: String): Boolean {
        val stored = store.string(KEY_PIN_HASH) ?: return false
        return stored == pin.sha256Hex()
    }

    override fun clearPinHash() {
        store.put(KEY_PIN_HASH, null)
    }

    override fun hasUnlockCodeSet(): Boolean = !store.string(KEY_UNLOCK_CODE_HASH).isNullOrBlank()

    override fun isValidUnlockCode(code: String): Boolean = code.length in 4..12 && code.all { it.isLetterOrDigit() }

    override suspend fun saveUnlockCodeHash(code: String) {
        store.put(KEY_UNLOCK_CODE_HASH, code.sha256Hex())
    }

    override suspend fun verifyUnlockCode(code: String): Boolean {
        val stored = store.string(KEY_UNLOCK_CODE_HASH) ?: return false
        return stored == code.sha256Hex()
    }

    private fun loadSettings(viewHistoryLimit: Int?): AppSettings {
        val stored =
            runCatching {
                store.string(KEY_SETTINGS_JSON)?.let { JvmSettingsCodec.decode(it) }
            }.getOrNull() ?: AppSettings()
        val withToken = stored.copy(refreshToken = store.string(KEY_REFRESH_TOKEN).orEmpty())
        return viewHistoryLimit?.let { withToken.copy(viewHistory = withToken.viewHistory.take(it)) } ?: withToken
    }

    private fun loadSavedIllusts(): List<SavedIllustJson> {
        val raw = store.string(KEY_SAVED_ILLUSTS) ?: return emptyList()
        return runCatching { json.decodeFromString(savedIllustsSerializer, raw) }.getOrDefault(emptyList())
    }

    private fun persistSavedIllusts(entries: List<SavedIllustJson>) {
        store.put(KEY_SAVED_ILLUSTS, json.encodeToString(savedIllustsSerializer, entries))
    }

    private fun SavedIllustJson.toModel(): SavedIllust =
        SavedIllust(
            illustId = illustId,
            title = title,
            artistName = artistName,
            artistId = artistId,
            thumbUrl = thumbUrl,
            localCoverPath = localCoverPath,
            localPagePathsJson = localPagePathsJson,
            pageCount = pageCount,
            savedAt = savedAt,
            saveGroup = saveGroup,
            xRestrict = xRestrict,
        )
}
