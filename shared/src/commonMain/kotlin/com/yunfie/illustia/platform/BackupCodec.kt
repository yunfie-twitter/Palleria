package com.yunfie.illustia.platform

import com.yunfie.illustia.models.Illust
import com.yunfie.illustia.settings.AppSettings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * バックアップ JSON の読み書き。
 *
 * Android 実装（`ManagedDataRepository`）と同じ `illustia-data-backup` v1 形式を、
 * `org.json` を持たない iOS / デスクトップで `kotlinx.serialization` により読み書きする。
 * キー名・型・既定値を揃えてあるため、Android で書き出したファイルをそのまま取り込める。
 */
internal object BackupCodec {
    private const val BACKUP_FORMAT = "illustia-data-backup"
    private const val BACKUP_VERSION = 1
    private const val MAX_VIEW_HISTORY = 48
    private const val MAX_SEARCH_HISTORY = 6
    private const val MAX_FAVORITE_TAGS = 24

    private val json = Json { prettyPrint = true }

    fun encode(
        settings: AppSettings,
        exportedAt: Long,
    ): String {
        val backup =
            buildJsonObject {
                put("format", BACKUP_FORMAT)
                put("version", BACKUP_VERSION)
                put("exportedAt", exportedAt)
                put("viewHistory", buildJsonArray { settings.viewHistory.forEach { add(it.toBackupJson()) } })
                put("searchHistory", settings.searchHistory.toJsonArray())
                put("favoriteTags", settings.favoriteTags.toJsonArray())
                put("mutedIllusts", settings.mutedIllusts.toLongJsonArray())
                put("mutedUsers", settings.mutedUsers.toLongJsonArray())
                put("mutedTags", settings.mutedTags.toJsonArray())
                put("mutedTagPatterns", settings.mutedTagPatterns.toJsonArray())
                put("mutedTagCombos", settings.mutedTagCombos.toJsonArray())
            }
        return json.encodeToString(JsonObject.serializer(), backup)
    }

    fun decode(
        text: String,
        current: AppSettings,
    ): AppSettings {
        val backup = json.parseToJsonElement(text).jsonObject
        require(backup.string("format") == BACKUP_FORMAT) { "Unsupported backup format" }
        require((backup["version"]?.jsonPrimitive?.intOrNull ?: 0) == BACKUP_VERSION) { "Unsupported backup version" }

        return current.copy(
            viewHistory =
                backup
                    .requireArray("viewHistory")
                    .mapNotNull { it.jsonObject.toHistoryIllust() }
                    .distinctBy(Illust::id)
                    .take(MAX_VIEW_HISTORY),
            searchHistory =
                backup
                    .requireArray("searchHistory")
                    .strings()
                    .distinct()
                    .take(MAX_SEARCH_HISTORY),
            favoriteTags =
                backup
                    .requireArray("favoriteTags")
                    .strings()
                    .distinct()
                    .take(MAX_FAVORITE_TAGS),
            mutedIllusts = backup.requireArray("mutedIllusts").longs().distinct(),
            mutedUsers = backup.requireArray("mutedUsers").longs().distinct(),
            mutedTags = backup.requireArray("mutedTags").strings().distinct(),
            mutedTagPatterns = backup["mutedTagPatterns"]?.jsonArray?.strings()?.distinct() ?: emptyList(),
            mutedTagCombos = backup["mutedTagCombos"]?.jsonArray?.strings()?.distinct() ?: emptyList(),
        )
    }

    private fun Illust.toBackupJson(): JsonObject =
        buildJsonObject {
            put("id", id)
            put("title", title)
            put("type", type)
            put("artistId", artistId)
            put("artistName", artistName)
            put("imageUrl", imageUrl)
            put("pageCount", pageCount)
            put("isBookmarked", isBookmarked)
            put("xRestrict", xRestrict)
            put("illustAiType", illustAiType)
            put("tags", tags.toJsonArray())
        }

    private fun JsonObject.toHistoryIllust(): Illust? {
        val illustId = this["id"]?.jsonPrimitive?.longOrNull?.takeIf { it > 0L } ?: return null
        val backupImageUrl = string("imageUrl").orEmpty()
        val tags =
            this["tags"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }?.filter { it.isNotBlank() }
                ?: emptyList()
        return Illust(
            id = illustId,
            title = string("title").orEmpty(),
            type = string("type")?.ifBlank { "illust" } ?: "illust",
            caption = "",
            artistId = this["artistId"]?.jsonPrimitive?.longOrNull ?: 0L,
            artistName = string("artistName").orEmpty(),
            artistAvatarUrl = null,
            squareImageUrl = "",
            mediumImageUrl = backupImageUrl,
            imageUrl = backupImageUrl,
            originalImageUrl = null,
            tags = tags,
            pageCount = (this["pageCount"]?.jsonPrimitive?.intOrNull ?: 1).coerceAtLeast(1),
            isBookmarked = this["isBookmarked"]?.jsonPrimitive?.booleanOrNull ?: false,
            xRestrict = this["xRestrict"]?.jsonPrimitive?.intOrNull ?: 0,
            illustAiType = this["illustAiType"]?.jsonPrimitive?.intOrNull ?: 0,
        )
    }

    private fun JsonObject.string(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull

    private fun JsonObject.requireArray(name: String): JsonArray =
        this[name]?.jsonArray ?: throw IllegalArgumentException("Missing field: $name")

    private fun JsonArray.strings(): List<String> = mapNotNull { it.jsonPrimitive.contentOrNull?.takeIf(String::isNotBlank) }

    private fun JsonArray.longs(): List<Long> = mapNotNull { it.jsonPrimitive.longOrNull?.takeIf { value -> value > 0L } }

    private fun Iterable<String>.toJsonArray(): JsonArray = buildJsonArray { forEach { add(JsonPrimitive(it)) } }

    private fun Iterable<Long>.toLongJsonArray(): JsonArray = buildJsonArray { forEach { add(JsonPrimitive(it)) } }
}
