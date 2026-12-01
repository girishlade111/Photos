package com.example.ui.navigation

object LuminaRoutes {
    // 4 Primary Bottom/Rail Navigation Destinations
    const val PHOTOS = "photos"
    const val ALBUMS = "albums"
    const val SEARCH = "search"
    const val CREATE = "create"

    // Secondary / Fullscreen Destinations
    const val VIEWER = "viewer/{mediaId}/{albumKey}"
    const val ALBUM_DETAIL = "album_detail/{albumId}/{title}"
    const val MAP_ALBUM = "map_album"
    const val PEOPLE_PETS = "people_pets"
    const val SMART_CATEGORIES = "smart_categories"
    const val MEMORIES = "memories"
    const val MEMORY_STORY = "memory_story/{memoryId}"
    const val PRIVATE_LOCKER = "private_locker"
    const val HIDDEN_ALBUMS = "hidden_albums"
    const val CLEANUP = "cleanup"
    const val RECENTLY_DELETED = "recently_deleted"
    const val STORAGE_INFO = "storage_info"
    const val BACKUP_CENTER = "backup_center"
    const val PHOTO_EDITOR = "photo_editor/{mediaId}"
    const val VIDEO_EDITOR = "video_editor/{mediaId}"
    const val IMAGE_COMPARE = "image_compare"
    const val SETTINGS = "settings"
    const val ORG_HISTORY = "org_history"

    fun viewer(mediaId: Long, albumKey: String = "all"): String = "viewer/$mediaId/${android.net.Uri.encode(albumKey)}"
    fun albumDetail(albumId: String, title: String): String =
        "album_detail/${android.net.Uri.encode(albumId)}/${android.net.Uri.encode(title)}"
    fun memoryStory(memoryId: String): String = "memory_story/${android.net.Uri.encode(memoryId)}"
    fun photoEditor(mediaId: Long): String = "photo_editor/$mediaId"
    fun videoEditor(mediaId: Long): String = "video_editor/$mediaId"
}
