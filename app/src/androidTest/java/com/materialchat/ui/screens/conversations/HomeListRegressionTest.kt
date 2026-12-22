package com.materialchat.ui.screens.conversations

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.Density
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.materialchat.domain.model.Conversation
import com.materialchat.ui.navigation.navigateFrom
import com.materialchat.ui.navigation.popFrom
import com.materialchat.ui.theme.MaterialChatTheme
import org.junit.Assert.assertEquals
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
        relativeTime = "2h",
        messagePreview = null
    )

    private fun group(parent: ConversationUiItem, branches: List<ConversationUiItem> = emptyList()) =
        ConversationGroupUiItem(parent = parent, branches = branches, isExpanded = branches.isNotEmpty())

    private var groups by mutableStateOf<List<ConversationGroupUiItem>>(emptyList())
    private val listState = LazyListState()
    private val deleted = mutableListOf<String>()
    private val renamed = mutableListOf<String>()

    private fun showList() = compose.setContent {
        MaterialChatTheme(dynamicColor = false) {
            // Hosted emulators are only 320 dp wide; swipe distances are checked at phone width.
            val pixels = LocalContext.current.resources.displayMetrics.widthPixels
            CompositionLocalProvider(LocalDensity provides Density(pixels / 412f)) {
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
        }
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
}
