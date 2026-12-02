package com.example.ui.navigation

import android.net.Uri

object LuminaRoutes {
    // 3 Primary Floating Navigation Tabs (OnePlus layout + Google Photos styling)
    const val PHOTOS = "photos"
    const val ALBUMS = "albums"
    const val SEARCH = "search"

    // Secondary / Fullscreen Destinations
    const val CREATE = "create"
    const val CREATIONS = "creations"
    const val DOCUMENTS = "documents"
    const val LOCAL_MODELS = "local_models"
    const val VIEWER = "viewer/{mediaId}/{albumKey}"
    const val ALBUM_DETAIL = "album_detail/{albumId}/{title}"
    const val MAP_ALBUM = "map_album"
    const val PEOPLE_PETS = "people_pets"
    const val SMART_CATEGORIES = "smart_categories"
    const val MEMORIES = "memories"
    const val MEMORY_STORY = "memory_story/{memoryId}"
    const val PRIVATE_ALBUM = "private_album"
    const val CLEANUP = "cleanup"
    const val RECENTLY_DELETED = "recently_deleted"
    const val STORAGE_INFO = "storage_info"
    const val BACKUP_CENTER = "backup_center"
    const val PHOTO_EDITOR = "photo_editor/{mediaId}"
    const val VIDEO_EDITOR = "video_editor/{mediaId}"
    const val IMAGE_COMPARE = "image_compare"
    const val SETTINGS = "settings"
    const val SETTINGS_SUBPAGE = "settings/{section}"
    const val ORG_HISTORY = "org_history"

    fun viewer(mediaId: Long, albumKey: String = "all"): String = "viewer/$mediaId/${Uri.encode(albumKey)}"
    fun albumDetail(albumId: String, title: String): String =
        "album_detail/${Uri.encode(albumId)}/${Uri.encode(title)}"
    fun memoryStory(memoryId: String): String = "memory_story/${Uri.encode(memoryId)}"
    fun photoEditor(mediaId: Long): String = "photo_editor/$mediaId"
    fun videoEditor(mediaId: Long): String = "video_editor/$mediaId"
    fun settingsSubpage(section: String): String = "settings/${Uri.encode(section)}"
}
