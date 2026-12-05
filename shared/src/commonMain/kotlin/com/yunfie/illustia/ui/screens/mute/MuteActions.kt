package com.yunfie.illustia.ui.screens.mute

/**
 * ミュート設定画面が ViewModel に要求する操作。
 */
interface MuteActions {
    fun muteTag(tag: String)

    fun muteTagPattern(pattern: String)

    fun muteTagCombo(tags: List<String>)

    fun unmuteIllust(id: Long)

    fun unmuteTag(tag: String)

    fun unmuteTagPattern(pattern: String)

    fun unmuteTagCombo(encoded: String)

    fun unmuteUser(id: Long)

    /** ミュート作品を検索結果に表示するか（既定 false）。 */
    fun setShowMutedInSearch(show: Boolean)
}
