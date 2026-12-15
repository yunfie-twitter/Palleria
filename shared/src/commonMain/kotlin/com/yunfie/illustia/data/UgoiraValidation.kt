package com.yunfie.illustia.data

import com.yunfie.illustia.models.pixiv.UgoiraFrame

/** うごイラ ZIP 展開時の入力検証。Rust 版 (`ugoira.rs`) と同じ制約を保つ。 */
object UgoiraValidation {
    fun frameNames(
        frames: List<UgoiraFrame>,
        maxEntries: Int,
    ) {
        if (frames.isEmpty() || frames.size > maxEntries) {
            throw invalid("ugoira metadata contains an invalid frame count")
        }
        val names = HashSet<String>(frames.size)
        val duplicate = frames.any { frame -> relativeIsUnsafe(frame.file) || !names.add(frame.file) }
        if (duplicate) throw invalid("ugoira metadata contains an unsafe or duplicate frame name")
    }

    fun relativePath(name: String) {
        if (relativeIsUnsafe(name)) throw invalid("ugoira archive contains an unsafe path")
    }

    /**
     * 件数上限・重複フレーム・単一フレームサイズをまとめて検証する。
     *
     * ZIP エントリの型を持たせると commonMain から java.util.zip が抜けなくなるため、
     * 判定に要る値だけを受け取る。
     */
    fun entry(
        count: Int,
        isDirectory: Boolean,
        size: Long,
        name: String,
        required: Set<String>,
        extracted: MutableSet<String>,
        compressedSize: Long = 0L,
    ) {
        val sizeOutOfRange = size !in 0L..MAX_ENTRY_BYTES || compressedSize !in 0L..MAX_TOTAL_BYTES
        val invalidRequiredEntry = !isDirectory && name in required && (!extracted.add(name) || sizeOutOfRange)
        if (count > MAX_ENTRIES || invalidRequiredEntry) {
            throw invalid("ugoira archive contains an invalid entry")
        }
    }

    fun totalBytes(total: Long) {
        if (total !in 0L..MAX_TOTAL_BYTES) throw invalid("ugoira archive exceeds the total size limit")
    }

    fun complete(
        required: Set<String>,
        extracted: Set<String>,
    ) {
        if (required.any { it !in extracted }) throw invalid("ugoira archive is missing required frames")
    }

    private fun relativeIsUnsafe(name: String): Boolean {
        val segments = name.split('/')
        return name.isEmpty() ||
            name.contains('\\') ||
            name.startsWith("/") ||
            name.contains(':') ||
            segments.any { it == ".." || it == "." }
    }

    private fun invalid(detail: String): PixivApiException = PixivApiException(0, detail)

    const val MAX_ENTRIES = 10_000
    const val MAX_ENTRY_BYTES = 32L * 1024 * 1024
    const val MAX_TOTAL_BYTES = 512L * 1024 * 1024
}
