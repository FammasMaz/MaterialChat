package com.materialchat.ui.screens.conversations

import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.materialchat.domain.model.Conversation
import com.materialchat.domain.model.MatchType
import com.materialchat.ui.navigation.MaterialChatNavBar
import com.materialchat.ui.navigation.TopLevelTab
import com.materialchat.ui.navigation.navigateFrom
import com.materialchat.ui.navigation.popFrom
import com.materialchat.ui.screens.search.MessageSnippet
import com.materialchat.ui.screens.search.SearchResultUiItem
import com.materialchat.ui.screens.search.SearchUiState
import com.materialchat.ui.theme.MaterialChatTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Home list gestures always act on what is on screen now, and quick taps never leave it blank. */
@RunWith(AndroidJUnit4::class)
class HomeListRegressionTest {
    @get:Rule val compose = createComposeRule()

    private fun item(id: String, title: String, parentId: String? = null) = ConversationUiItem(
        conversation = Conversation(id = id, title = title, providerId = "p", modelName = "gpt-5", parentId = parentId),
        providerName = "OpenAI",
        relativeTime = "2h"
    )

    private fun group(parent: ConversationUiItem, branches: List<ConversationUiItem> = emptyList()) =
        ConversationGroupUiItem(parent = parent, branches = branches, isExpanded = branches.isNotEmpty())

    private var groups by mutableStateOf<List<ConversationGroupUiItem>>(emptyList())
    private val listState = LazyListState()
    private val deleted = mutableListOf<String>()
    private val renamed = mutableListOf<String>()

    /** Hosted emulators are only 320 dp wide; everything here is checked at phone width. */
    private fun show(fontScale: Float = 1f, direction: LayoutDirection = LayoutDirection.Ltr, content: @Composable () -> Unit) =
        compose.setContent {
            MaterialChatTheme(dynamicColor = false) {
                val pixels = LocalContext.current.resources.displayMetrics.widthPixels
                CompositionLocalProvider(
                    LocalDensity provides Density(pixels / 412f, fontScale),
                    LocalLayoutDirection provides direction,
                    content = content
                )
            }
        }

    private fun showList(direction: LayoutDirection = LayoutDirection.Ltr, fontScale: Float = 1f) = show(fontScale, direction) {
        GroupedConversationList(
            groups = groups,
            listState = listState,
            onConversationClick = {},
            onConversationDelete = { chat ->
                deleted += chat.id
                groups = groups.map { g -> g.copy(branches = g.branches.filterNot { it.conversation.id == chat.id }) }
            },
            onConversationArchiveToggle = {},
            onConversationSwipeRight = { renamed += it.title },
            onToggleGroupExpanded = {},
            hapticsEnabled = false
        )
    }

    private fun row(title: String) = compose.onNode(hasText(title, substring = true) and hasClickAction())

    @Test
    fun swipingBranchesAwayDeletesTheOneUnderTheFinger() {
        groups = listOf(
            group(
                item("parent", "Trip to Lisbon"),
                listOf(item("b1", "Hotels", "parent"), item("b2", "Museums", "parent"), item("b3", "Food", "parent"))
            )
        )
        showList()

        row("Hotels").performTouchInput { swipeLeft() }
        compose.waitForIdle()
        row("Museums").performTouchInput { swipeLeft() }
        compose.waitForIdle()

        compose.runOnIdle { assertEquals(listOf("b1", "b2"), deleted) }
        row("Food").assertIsDisplayed()
    }

    @Test
    fun swipingRightAfterARenameOffersTheNewTitle() {
        groups = listOf(group(item("a", "Old title")))
        showList()
        row("Old title").performTouchInput { swipeRight() }
        compose.runOnIdle { groups = listOf(group(item("a", "New title"))) }
        row("New title").performTouchInput { swipeRight() }

        compose.runOnIdle { assertEquals(listOf("Old title", "New title"), renamed) }
    }

    @Test
    fun aChatThatMovesToTheTopStaysInView() {
        val chats = (1..30).map { group(item("$it", "Chat number $it")) }
        groups = chats
        showList()
        compose.waitForIdle()
        compose.runOnIdle { groups = listOf(chats.last()) + chats.dropLast(1) }

        compose.onNodeWithText("Chat number 30", useUnmergedTree = true).assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, listState.firstVisibleItemIndex) }
    }

    @Test
    fun screenReadersGetTheSwipeActions() {
        groups = listOf(group(item("a", "Trip to Lisbon")))
        showList()
        fun actions() = row("Trip to Lisbon").fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty()
        assertEquals(listOf("Archive", "Delete", "Edit title"), actions().map { it.label })
        val delete = actions().first { it.label == "Delete" }
        compose.runOnIdle { delete.action() }
        compose.runOnIdle { assertEquals(listOf("a"), deleted) }
    }

    @Test
    fun quickDoubleTapsOpenAndCloseAChatOnce() {
        lateinit var nav: NavHostController
        compose.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = "home") {
                composable("home") { Text("home") }
                composable("chat") { Text("chat") }
            }
        }
        compose.runOnIdle {
            val home = nav.currentBackStackEntry!!
            repeat(2) { nav.navigateFrom(home, "chat") }
            val chat = nav.currentBackStackEntry!!
            assertEquals("chat", chat.destination.route)
            repeat(2) { nav.popFrom(chat) }
            assertEquals("home", nav.currentDestination?.route)
        }
    }

    @Test
    fun rightToLeftSwipesFollowTheFinger() {
        groups = listOf(group(item("a", "Trip to Lisbon")))
        showList(LayoutDirection.Rtl)
        row("Trip to Lisbon").performTouchInput { swipeLeft() }
        compose.runOnIdle { assertEquals("the leading swipe edits", listOf("Trip to Lisbon"), renamed) }
        row("Trip to Lisbon").performTouchInput { swipeRight() }
        compose.runOnIdle { assertEquals(listOf("a"), deleted) }
    }

    /** The status bar is handed to the page directly, so every emulator shows the same one. */
    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun headerGearIsNotCutOffBelowTheStatusBar() {
        assumeTrue("status bar insets can be set from Android 11", Build.VERSION.SDK_INT >= 30)
        lateinit var view: View
        show {
            view = LocalView.current
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                ConversationsTopBar(
                    scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(),
                    statusText = "12 chats"
                )
            }
        }
        val dp = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.widthPixels / 412f
        val statusBar = (40 * dp).toInt()
        compose.runOnIdle {
            ViewCompat.dispatchApplyWindowInsets(
                view,
                WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, statusBar, 0, 0))
                    .build()
            )
        }
        compose.waitForIdle()
        save("header")
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        // The gear is centred 48dp from the edge and rises 18dp above the header's own area.
        val gearX = image.width - (48 * dp).toInt()
        val background = image.getPixel((8 * dp).toInt(), statusBar - (6 * dp).toInt())
        assertNotEquals("the gear is drawn at all", background, image.getPixel(gearX, statusBar + (20 * dp).toInt()))
        assertNotEquals("the gear is cut off", background, image.getPixel(gearX, statusBar - (6 * dp).toInt()))
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun theHeaderLeavesRoomForChatsOnAPhoneHeldSideways() {
        var screenHeight by mutableStateOf(800)
        compose.setContent {
            val configuration = Configuration(LocalConfiguration.current).apply { screenHeightDp = screenHeight }
            CompositionLocalProvider(LocalConfiguration provides configuration) {
                MaterialChatTheme {
                    Box(Modifier.testTag("header")) {
                        ConversationsTopBar(
                            scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(),
                            statusText = "3 chats"
                        )
                    }
                }
            }
        }
        val upright = compose.onNodeWithTag("header").fetchSemanticsNode().size.height
        screenHeight = 400
        compose.waitForIdle()
        val sideways = compose.onNodeWithTag("header").fetchSemanticsNode().size.height
        assertEquals("the big title must fold away", with(compose.density) { 80.dp.toPx() }, (upright - sideways).toFloat(), 2f)
    }

    /** With very large text the title ran under the buttons beside it. */
    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun theTitleEndsBeforeTheHeaderButtonsWithVeryLargeText() {
        var direction by mutableStateOf(LayoutDirection.Ltr)
        show(fontScale = 2f) {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                ConversationsTopBar(
                    scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(),
                    statusText = "12 chats"
                )
            }
        }
        compose.waitForIdle()
        fun title() = compose.onNodeWithText("Chat").fetchSemanticsNode().boundsInRoot
        fun button() = compose.onNodeWithContentDescription("Temporary chat").fetchSemanticsNode().boundsInRoot
        fun page() = compose.onRoot().fetchSemanticsNode().boundsInRoot
        save("header-large-text")
        assertTrue("title ${title()}, button ${button()}", title().right <= button().left)
        assertTrue("the whole title is on the page", title().width > title().height)

        compose.runOnIdle { direction = LayoutDirection.Rtl }
        compose.waitForIdle()
        assertTrue("title ${title()}, button ${button()}", title().left >= button().right)
        assertTrue("on the page: ${title()} in ${page()}", title().right <= page().right)
    }

    @Test
    fun navigationLabelFitsAtLargeFontsAndTheTabReportsItself() {
        show(fontScale = 1.5f) {
            MaterialChatNavBar(currentRoute = TopLevelTab.SETTINGS.route, onTabSelected = {}, onNewChat = {})
        }
        compose.waitForIdle()
        save("nav-bar-large-font")
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("Settings", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        // Not hasVisualOverflow: it is always true under a scrolling parent, which gives infinite width.
        val label = layouts.single()
        val needed = label.multiParagraph.intrinsics.maxIntrinsicWidth
        assertTrue("the label is cut off: ${label.size.width} of $needed px", label.size.width >= needed - 1f)
        val tab = compose.onNode(hasText("Settings") and hasClickAction())
        tab.assertIsSelected()
        val image = tab.captureToImage().asAndroidBitmap()
        val dp = image.height / 48f
        // Inside the highlight above the icon, and outside its rounded corner.
        assertNotEquals(
            "the selected tab has no visible highlight",
            image.getPixel((24 * dp).toInt(), (7 * dp).toInt()),
            image.getPixel(1, 1)
        )
    }

    @Test
    fun everyTabIsSelectedInTheSameColour() {
        var tab by mutableStateOf(TopLevelTab.CHAT)
        var expected = 0
        show {
            expected = MaterialTheme.colorScheme.surfaceContainer.toArgb()
            MaterialChatNavBar(currentRoute = tab.route, onTabSelected = {}, onNewChat = {})
        }
        for (selected in TopLevelTab.entries) {
            compose.runOnIdle { tab = selected }
            compose.waitForIdle()
            save("nav-bar-${selected.name.lowercase()}")
            val image = compose.onNode(hasText(selected.label) and hasClickAction()).captureToImage().asAndroidBitmap()
            val dp = image.height / 48f
            assertEquals(selected.label, expected, image.getPixel((24 * dp).toInt(), (7 * dp).toInt()))
        }
    }

    /** A phone held sideways: the navigation bar is on the right and the camera on the left. */
    @Test
    fun rowsStayClearOfASideNavigationBar() {
        assumeTrue("insets can be set from Android 11", Build.VERSION.SDK_INT >= 30)
        lateinit var view: View
        val hit = SearchResultUiItem(
            id = "1", conversationId = "1", title = "Trip to Lisbon", icon = null, matchType = MatchType.TITLE,
            matchingMessages = emptyList(), timestamp = "2h"
        )
        show {
            view = LocalView.current
            SearchContent(SearchUiState.Results("lisbon", listOf(hit), 1), PaddingValues(), onResultClick = {}, onRetry = {})
        }
        compose.waitForIdle()
        fun row() = compose.onNode(hasText("Trip to Lisbon") and hasClickAction()).fetchSemanticsNode().boundsInRoot
        val before = row()
        compose.runOnIdle {
            ViewCompat.dispatchApplyWindowInsets(
                view,
                WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 60, 0))
                    .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(40, 0, 0, 0))
                    .build()
            )
        }
        compose.waitForIdle()
        assertEquals("right edge", before.right - 60f, row().right, 1f)
        assertEquals("left edge", before.left + 40f, row().left, 1f)
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun headerStaysClearOfTheCameraAndASideNavigationBar() {
        assumeTrue("insets can be set from Android 11", Build.VERSION.SDK_INT >= 30)
        lateinit var view: View
        show {
            view = LocalView.current
            ConversationsTopBar(
                scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(),
                statusText = "12 chats"
            )
        }
        compose.waitForIdle()
        fun status() = compose.onNodeWithText("12 chats").fetchSemanticsNode().boundsInRoot
        fun search() = compose.onNodeWithContentDescription("Search").fetchSemanticsNode().boundsInRoot
        val statusBefore = status()
        val searchBefore = search()
        compose.runOnIdle {
            ViewCompat.dispatchApplyWindowInsets(
                view,
                WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 60, 0))
                    .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(40, 0, 0, 0))
                    .build()
            )
        }
        compose.waitForIdle()
        assertEquals("left edge", statusBefore.left + 40f, status().left, 1f)
        assertEquals("right edge", searchBefore.center.x - 60f, search().center.x, 1f)
    }

    @Test
    fun chatInfoScrollsToItsLastRow() {
        // Long enough to fill any screen, like normal content on a phone held sideways.
        val chat = item("a", "A very long title ".repeat(200))
        show {
            ConversationMetadataDialog(
                item = chat.copy(
                    conversation = chat.conversation.copy(titleGeneratedByProviderId = "3f2a", titleGeneratedByModel = "gpt-5-nano"),
                    titleProviderName = "My server"
                ),
                onDismiss = {}
            )
        }
        compose.waitForIdle()
        compose.onNodeWithText("My server · gpt-5-nano").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Active chat").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun providerAndModelShowOnlyAfterALongPress() {
        groups = listOf(group(item("a", "Trip to Lisbon"), listOf(item("b", "Hotels", "a"))), group(item("c", "Old plans")))
        var info by mutableStateOf<ConversationUiItem?>(null)
        show {
            GroupedConversationList(
                groups = groups,
                listState = listState,
                onConversationClick = {},
                onConversationLongClick = { info = it },
                onConversationDelete = {},
                onConversationArchiveToggle = {},
                onToggleGroupExpanded = {},
                hapticsEnabled = false
            )
            info?.let { ConversationMetadataDialog(item = it, onDismiss = { info = null }) }
        }
        for (title in listOf("Trip to Lisbon", "Hotels", "Old plans")) {
            compose.onNodeWithText("OpenAI", useUnmergedTree = true).assertDoesNotExist()
            compose.onNodeWithText("gpt-5", useUnmergedTree = true).assertDoesNotExist()
            row(title).performTouchInput { longClick() }
            compose.onNodeWithText("OpenAI").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("gpt-5").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Done").performClick()
            compose.waitForIdle()
        }
        val dp = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.widthPixels / 412f
        assertTrue("a branch row is easy to hit", row("Hotels").fetchSemanticsNode().size.height >= 48 * dp)
    }

    @Test
    fun largeTextKeepsEveryDateInsideItsRow() {
        fun chat(id: String, title: String, time: String, parentId: String? = null) = item(id, title, parentId)
            .let { it.copy(conversation = it.conversation.copy(modelName = "llama3.2"), providerName = "Local Ollama", relativeTime = time) }
        groups = listOf(
            group(chat("a", "Trip to Lisbon", "7:50 PM"), listOf(chat("b", "Hotels", "6:50 PM", "a"))),
            group(chat("c", "Old plans", "Archived 8:50 PM").let { it.copy(conversation = it.conversation.copy(isArchived = true)) })
        )
        showList(fontScale = 1.5f)
        compose.waitForIdle()
        save("home-large-font")
        fun bounds(text: String) = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val arrow = compose.onNodeWithContentDescription("Collapse branches", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val branches = bounds("1 branch")
        val date = bounds("7:50 PM")
        assertTrue("date $date runs under the arrow $arrow", date.right <= arrow.left)
        assertTrue("label $branches runs under the arrow $arrow", branches.right <= arrow.left)
        assertTrue("date $date touches the title", bounds("Trip to Lisbon").right < date.left)
        val archived = bounds("Archived 8:50 PM")
        assertTrue("a long date leaves the title its room", archived.top >= bounds("Old plans").bottom - 1f)
        val row = row("Old plans").fetchSemanticsNode().boundsInRoot
        assertTrue("date $archived leaves its row $row", archived.right <= row.right && archived.left >= row.left)
    }

    /** The bottom bar floats over the search page; on a phone held sideways the hint reached under it. */
    @Test
    fun theSearchHintEndsAboveTheBottomBar() {
        show {
            Box(Modifier.requiredSize(412.dp, 330.dp).testTag("page")) {
                SearchContent(SearchUiState.Idle, PaddingValues(), onResultClick = {}, onRetry = {})
            }
        }
        compose.waitForIdle()
        val dp = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.widthPixels / 412f
        val page = compose.onNodeWithTag("page").fetchSemanticsNode().boundsInRoot
        val hint = compose.onNodeWithText("Find them by title or message content").fetchSemanticsNode().boundsInRoot
        assertTrue("hint $hint on page $page", hint.bottom <= page.bottom - 80 * dp)
    }

    @Test
    fun searchStatesRender() {
        fun hit(id: String, title: String, icon: String?, type: MatchType, vararg snippets: String) = SearchResultUiItem(
            id = id, conversationId = id, title = title, icon = icon, matchType = type,
            matchingMessages = snippets.mapIndexed { i, text -> MessageSnippet("$id$i", if (i == 0) "user" else "assistant", text, "lisbon") },
            timestamp = "2h"
        )
        var state by mutableStateOf<SearchUiState>(
            SearchUiState.Results(
                query = "lisbon",
                results = listOf(
                    hit("1", "Trip to Lisbon", "\uD83C\uDDF5\uD83C\uDDF9", MatchType.BOTH, "Plan three days in Lisbon", "Lisbon is best on foot"),
                    hit("2", "Lisbon hotels", null, MatchType.TITLE),
                    hit("3", "Cheap flights", null, MatchType.CONTENT, "Is Lisbon cheaper than Porto?")
                ),
                totalResults = 3
            )
        )
        var held: String? = null
        show {
            SearchContent(
                searchState = state, paddingValues = PaddingValues(), onResultClick = {}, onRetry = {},
                onResultLongClick = { held = it }
            )
        }
        compose.waitForIdle()
        save("search-results")
        // The provider and model are in the chat's details, as on the home list.
        compose.onNode(hasText("Lisbon hotels") and hasClickAction()).performTouchInput { longClick() }
        compose.runOnIdle { assertEquals("2", held) }
        fun row(title: String) = compose.onNode(hasText(title) and hasClickAction()).fetchSemanticsNode().boundsInRoot
        val gap = row("Lisbon hotels").top - row("Trip to Lisbon").bottom
        assertTrue("rows form one stack, gap was $gap px", gap < 12f)

        compose.runOnIdle { state = SearchUiState.Empty("lisbon") }
        compose.onNodeWithText("No results found").assertIsDisplayed()
        save("search-empty")
    }

    private fun save(name: String) {
        val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val directory = if (output != null) File(output, "home-look")
        else File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "home-look")
        check(directory.isDirectory || directory.mkdirs())
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(directory, "$name.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
