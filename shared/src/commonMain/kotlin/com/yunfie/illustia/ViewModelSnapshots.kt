package com.yunfie.illustia

import com.yunfie.illustia.models.Illust
import com.yunfie.illustia.models.NovelPreview
import com.yunfie.illustia.models.UserPreview
import com.yunfie.illustia.models.UserProfile
import com.yunfie.illustia.models.pixiv.Comment

data class DetailSnapshot(
    val illust: Illust,
    val user: UserProfile?,
    val firstComment: Comment?,
    val relatedIllusts: List<Illust>,
    val relatedIllustsLoaded: Boolean = false,
)

data class SearchSnapshot(
    val searchDraft: String,
    val activeSearchWord: String,
    val searchItems: List<Illust>,
    val searchNextUrl: String?,
    val searchNovelItems: List<NovelPreview>,
    val searchNovelNextUrl: String?,
    val userSearchItems: List<UserPreview>,
    val userSearchNextUrl: String?,
    val searchSelectedTab: Int = 0,
)

/** 復元に足る結果（作品・小説・ユーザーのいずれか）を持っているか。 */
fun SearchSnapshot.hasResults(): Boolean = searchItems.isNotEmpty() || searchNovelItems.isNotEmpty() || userSearchItems.isNotEmpty()

data class UserPageSnapshot(
    val selectedUserId: Long?,
    val selectedUser: UserProfile?,
    val selectedUserError: String? = null,
    val selectedUserIllusts: List<Illust>,
    val selectedUserNextUrl: String?,
    val selectedUserBookmarks: List<Illust>,
    val selectedUserBookmarksNextUrl: String?,
    val selectedUserIllustsLoaded: Boolean,
    val selectedUserBookmarksLoaded: Boolean,
    val selectedUserIllustsError: String? = null,
    val selectedUserBookmarksError: String? = null,
    val selectedRelatedUsers: List<UserPreview>,
    val selectedRelatedUsersNextUrl: String?,
    val selectedRelatedUsersUserId: Long?,
    val selectedRelatedUsersLoading: Boolean,
    val showUserPage: Boolean,
    val userPageDismissed: Boolean,
)

fun IllustiaUiState.toSearchSnapshot(): SearchSnapshot =
    SearchSnapshot(
        searchDraft = searchDraft,
        activeSearchWord = activeSearchWord,
        searchItems = searchItems,
        searchNextUrl = searchNextUrl,
        searchNovelItems = searchNovelItems,
        searchNovelNextUrl = searchNovelNextUrl,
        userSearchItems = userSearchItems,
        userSearchNextUrl = userSearchNextUrl,
        searchSelectedTab = searchSelectedTab,
    )

fun IllustiaUiState.toUserPageSnapshot(): UserPageSnapshot =
    UserPageSnapshot(
        selectedUserId = selectedUserId,
        selectedUser = selectedUser,
        selectedUserError = selectedUserError,
        selectedUserIllusts = selectedUserIllusts,
        selectedUserNextUrl = selectedUserNextUrl,
        selectedUserBookmarks = selectedUserBookmarks,
        selectedUserBookmarksNextUrl = selectedUserBookmarksNextUrl,
        selectedUserIllustsLoaded = selectedUserIllustsLoaded,
        selectedUserBookmarksLoaded = selectedUserBookmarksLoaded,
        selectedUserIllustsError = selectedUserIllustsError,
        selectedUserBookmarksError = selectedUserBookmarksError,
        selectedRelatedUsers = selectedRelatedUsers,
        selectedRelatedUsersNextUrl = selectedRelatedUsersNextUrl,
        selectedRelatedUsersUserId = selectedRelatedUsersUserId,
        selectedRelatedUsersLoading = selectedRelatedUsersLoading,
        showUserPage = showUserPage,
        userPageDismissed = userPageDismissed,
    )

fun IllustiaUiState.restore(snapshot: UserPageSnapshot): IllustiaUiState =
    copy(
        selectedUserId = snapshot.selectedUserId,
        selectedUser = snapshot.selectedUser,
        selectedUserError = snapshot.selectedUserError,
        selectedUserIllusts = snapshot.selectedUserIllusts,
        selectedUserNextUrl = snapshot.selectedUserNextUrl,
        selectedUserBookmarks = snapshot.selectedUserBookmarks,
        selectedUserBookmarksNextUrl = snapshot.selectedUserBookmarksNextUrl,
        selectedUserIllustsLoaded = snapshot.selectedUserIllustsLoaded,
        selectedUserBookmarksLoaded = snapshot.selectedUserBookmarksLoaded,
        selectedUserIllustsError = snapshot.selectedUserIllustsError,
        selectedUserBookmarksError = snapshot.selectedUserBookmarksError,
        isSelectedUserIllustsPaginating = false,
        isSelectedUserBookmarksPaginating = false,
        selectedRelatedUsers = snapshot.selectedRelatedUsers,
        selectedRelatedUsersNextUrl = snapshot.selectedRelatedUsersNextUrl,
        selectedRelatedUsersUserId = snapshot.selectedRelatedUsersUserId,
        selectedRelatedUsersLoading = snapshot.selectedRelatedUsersLoading,
        showUserPage = snapshot.showUserPage,
        userPageDismissed = snapshot.userPageDismissed,
    )
