package com.example

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.MediaMetadataOverrideEntity
import com.example.data.local.SearchHistoryEntity
import com.example.data.local.VirtualAlbumEntity
import com.example.ui.viewmodel.LuminaViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Comprehensive stabilization & regression suite for Lumina Gallery:
 * - Installs a strict Thread.UncaughtExceptionHandler so ANY background or coroutine
 *   uncaught exception (such as the P0 LuminaViewModel._cleanupState NPE) fails immediately.
 * - Verifies ViewModel construction directly on Dispatchers.Main.immediate.
 * - Runs 10 consecutive cold-start Activity launches.
 * - Exercises top-level tabs, Albums (exact 6 pinned albums order), Featured, More utilities,
 *   Settings, Backup, Storage, Cleanup, Vault, Shortcut routing, and Room/DataStore/Vault engines.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StartupCrashReproTest {

    private var previousHandler: Thread.UncaughtExceptionHandler? = null
    private val uncaughtErrors = CopyOnWriteArrayList<Throwable>()

    @Before
    fun installStrictExceptionHandler() {
        uncaughtErrors.clear()
        previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, throwable ->
            uncaughtErrors.add(throwable)
        }
    }

    @After
    fun verifyNoUncaughtExceptions() {
        Thread.setDefaultUncaughtExceptionHandler(previousHandler)
        if (uncaughtErrors.isNotEmpty()) {
            val details = uncaughtErrors.joinToString("\n---\n") { it.stackTraceToString() }
            throw AssertionError("Uncaught exception(s) detected during test execution:\n$details")
        }
    }

    @Test
    fun regression_viewModelInitOnMainImmediateDoesNotThrowCleanupStateNpe() = runBlocking(Dispatchers.Main.immediate) {
        val app = ApplicationProvider.getApplicationContext<LuminaApplication>()
        val vm = LuminaViewModel(app)

        // Trigger lazy collection of storageStats, sixPinnedAlbums, and searchResults off Main thread
        val stats = kotlinx.coroutines.withTimeout(5_000L) { vm.storageStats.first() }
        val pinned = kotlinx.coroutines.withTimeout(5_000L) { vm.sixPinnedAlbums.first { it.isNotEmpty() } }
        val search = kotlinx.coroutines.withTimeout(5_000L) { vm.searchResults.first() }

        assertNotNull(stats)
        assertEquals(6, pinned.size)
        assertEquals(
            listOf("Recent", "Camera", "Videos", "Screenshots", "Favorites", "Motion Photos"),
            pinned.map { it.title }
        )
        assertNotNull(search)
    }

    @Test
    fun tenConsecutiveColdStarts_zeroCrashesAndZeroUncaughtExceptions() {
        repeat(10) { attempt ->
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    assertFalse("Activity finishing on launch #$attempt", activity.isFinishing)
                    assertFalse("Activity destroyed on launch #$attempt", activity.isDestroyed)
                }
            }
        }
    }

    @Test
    fun shortcutIntentLaunch_routesSafelyToSearchAndFavorites() {
        val context = ApplicationProvider.getApplicationContext<LuminaApplication>()
        val shortcuts = listOf("search", "albums", "create", "favorites", "recent", "camera", "unknown_fallback")
        shortcuts.forEach { key ->
            val intent = Intent(context, MainActivity::class.java).apply {
                putExtra("lumina_shortcut", key)
            }
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                scenario.onActivity { activity ->
                    assertFalse("Activity crashed for shortcut=$key", activity.isFinishing)
                }
            }
        }
    }

    @Test
    fun roomPersistenceAndVaultCredentialHashing_workDeterministically() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<LuminaApplication>()
        val dao = app.database.galleryDao()

        // Virtual Album CRUD
        val albumId = dao.upsertVirtualAlbum(VirtualAlbumEntity(name = "Regression Trip"))
        assertTrue(albumId > 0L)
        val albums = dao.observeVirtualAlbums().first()
        assertTrue(albums.any { it.name == "Regression Trip" })

        // Metadata override persistence
        dao.upsertMetadataOverride(
            MediaMetadataOverrideEntity(
                mediaId = 999_001L,
                isFavorite = true,
                userDescription = "Golden hour cliff",
                userTagsCsv = "travel,sunset",
                manualPlaceLabel = "Big Sur"
            )
        )
        val overrides = dao.observeMetadataOverrides().first()
        val savedOverride = overrides.firstOrNull { it.mediaId == 999_001L }
        assertNotNull(savedOverride)
        assertEquals("Big Sur", savedOverride?.manualPlaceLabel)

        // Search history insert & clear
        dao.upsertSearchHistory(SearchHistoryEntity(query = "sunset 2025", timestampMillis = 123456L))
        assertTrue(dao.observeSearchHistory().first().any { it.query == "sunset 2025" })
        dao.clearSearchHistory()
        assertTrue(dao.observeSearchHistory().first().isEmpty())

        // Private Vault salted PBKDF2 credential hashing & verification
        val (hash, salt) = app.privateVaultEngine.hashCredential("4829")
        assertTrue(app.privateVaultEngine.verifyCredential("4829", hash, salt))
        assertFalse(app.privateVaultEngine.verifyCredential("0000", hash, salt))
        assertFalse(app.privateVaultEngine.verifyCredential("4829", "corrupted-hex", salt))

        // Cleanup inserted test rows
        dao.deleteVirtualAlbum(albumId)
    }

    @Test
    fun dataStorePreferences_persistThemeAndPrivacyToggles() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<LuminaApplication>()
        val prefsRepo = app.preferences
        prefsRepo.update { it.copy(offlineMode = true, photosGridColumns = 5) }
        val updated = prefsRepo.preferencesFlow.first()
        assertTrue(updated.offlineMode)
        assertEquals(5, updated.photosGridColumns)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LuminaUiNavigationTest {

    @get:org.junit.Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private var previousHandler: Thread.UncaughtExceptionHandler? = null
    private val uncaughtErrors = CopyOnWriteArrayList<Throwable>()

    @Before
    fun setUp() {
        uncaughtErrors.clear()
        previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, throwable ->
            uncaughtErrors.add(throwable)
        }
    }

    @After
    fun tearDown() {
        Thread.setDefaultUncaughtExceptionHandler(previousHandler)
        if (uncaughtErrors.isNotEmpty()) {
            val details = uncaughtErrors.joinToString("\n---\n") { it.stackTraceToString() }
            throw AssertionError("Uncaught exception(s) during Compose UI navigation:\n$details")
        }
    }

    @Test
    fun coldStart_rendersPhotosAndFloatingNavigation() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("floating_nav_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_photos").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_albums").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_search").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_create_fab").assertIsDisplayed()
    }

    @Test
    fun navigateAcrossPrimaryTabsAndAlbumsSections_zeroCrashes() {
        composeRule.waitForIdle()

        // 1. Albums tab & verify all 6 pinned albums exist
        composeRule.onNodeWithTag("nav_albums").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pinned_album_pinned_recent").assertIsDisplayed()
        composeRule.onNodeWithTag("pinned_album_pinned_camera").assertIsDisplayed()
        composeRule.onNodeWithTag("pinned_album_pinned_videos").assertIsDisplayed()
        composeRule.onNodeWithTag("pinned_album_pinned_screenshots").assertIsDisplayed()
        composeRule.onNodeWithTag("pinned_album_pinned_favorites").assertIsDisplayed()
        composeRule.onNodeWithTag("pinned_album_pinned_motion").assertIsDisplayed()

        // Open Map Album & navigate back
        composeRule.onNodeWithTag("albums_screen_list").performScrollToNode(hasTestTag("more_album_virtual_map"))
        composeRule.onNodeWithTag("more_album_virtual_map").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("offline_map_canvas").assertIsDisplayed()
        composeRule.onNodeWithTag("map_back_btn").performClick()
        composeRule.waitForIdle()

        // Open People & Pets and return
        composeRule.onNodeWithTag("albums_screen_list").performScrollToNode(hasTestTag("featured_people_pets"))
        composeRule.onNodeWithTag("featured_people_pets").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("people_back_btn").performClick()
        composeRule.waitForIdle()

        // Open Smart Categories and return
        composeRule.onNodeWithTag("albums_screen_list").performScrollToNode(hasTestTag("featured_smart_categories"))
        composeRule.onNodeWithTag("featured_smart_categories").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("smart_cat_back_btn").performClick()
        composeRule.waitForIdle()

        // Open Memories and return
        composeRule.onNodeWithTag("albums_screen_list").performScrollToNode(hasTestTag("featured_memories"))
        composeRule.onNodeWithTag("featured_memories").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("memories_back_btn").performClick()
        composeRule.waitForIdle()

        // Open unified Private Album, Cleanup, Backup Center
        composeRule.onNodeWithTag("albums_screen_list").performScrollToNode(hasTestTag("more_private_album"))
        composeRule.onNodeWithTag("more_private_album").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("vault_back_btn").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("albums_screen_list").performScrollToNode(hasTestTag("more_cleanup"))
        composeRule.onNodeWithTag("more_cleanup").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cleanup_back_btn").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("albums_screen_list").performScrollToNode(hasTestTag("more_backup_restore"))
        composeRule.onNodeWithTag("more_backup_restore").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("backup_back_btn").performClick()
        composeRule.waitForIdle()

        // 2. Search tab
        composeRule.onNodeWithTag("nav_search").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("universal_search_input").assertIsDisplayed()

        // 3. Create bottom sheet -> More Tools (Create Studio)
        composeRule.onNodeWithTag("nav_create_fab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("create_option_more_tools").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("create_studio_list").assertIsDisplayed()
        composeRule.onNodeWithTag("create_studio_back").performClick()
        composeRule.waitForIdle()

        // 4. Return to Photos & open Settings
        composeRule.onNodeWithTag("nav_photos").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("topbar_settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_list").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_back_btn").performClick()
        composeRule.waitForIdle()
    }
}
