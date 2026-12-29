package com.materialchat.ui.glass

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.FilterChipDefaults
import com.materialchat.ui.components.ExpressiveButtonSize
import com.materialchat.ui.components.ExpressiveButtonColors
import com.materialchat.ui.components.ExpressiveFilterChip
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.layout.onGloballyPositioned
import com.materialchat.ui.components.ExpressiveButton
import com.materialchat.ui.components.AppDropdownMenu
import com.materialchat.ui.components.AppBottomSheet
import com.materialchat.ui.components.AppAlertDialog
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import com.materialchat.ui.screens.search.components.ChatSearchBar
import com.materialchat.ui.screens.conversations.ConversationsTopBar
import com.materialchat.ui.screens.chat.components.rememberChatHeaderScrollState
import com.materialchat.ui.screens.chat.components.ChatTopBar
import com.materialchat.ui.screens.chat.components.ChatHeaderScrollState
import com.materialchat.ui.components.ExpressiveFab
import androidx.compose.ui.window.Popup
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.remember
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.Box
import android.graphics.Bitmap
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.materialchat.data.local.preferences.AppPreferences
import com.materialchat.domain.model.Message
import com.materialchat.domain.model.MessageRole
import com.materialchat.domain.model.ReasoningEffort
import com.materialchat.ui.navigation.GlassNavBar
import com.materialchat.ui.navigation.TopLevelTab
import com.materialchat.ui.screens.chat.ChatContent
import com.materialchat.ui.screens.chat.ChatUiState
import com.materialchat.ui.screens.chat.MessageUiItem
import com.materialchat.ui.theme.MaterialChatTheme
import com.materialchat.ui.theme.ExpressiveShapeToken
import com.materialchat.ui.screens.conversations.ConversationFilterBar
import com.materialchat.ui.screens.conversations.ConversationListFilter
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/** "Glass controls": see-through controls that still work like the solid ones. */
@RunWith(AndroidJUnit4::class)
class GlassControlsTest {
    @get:Rule val compose = createComposeRule()

    @Before fun glassNeedsAndroid13() = assumeTrue(GlassSupported)

    @Test
    fun aGlassButtonShowsThePageBehindItAndTakesTaps() {
        var taps = 0
        compose.setContent {
            Themed {
                GlassHost(Modifier.fillMaxSize().testTag("page")) {
                    Canvas(Modifier.fillMaxSize()) {
                        val stripe = 16.dp.toPx()
                        repeat((size.width / stripe).toInt() + 1) { i ->
                            drawRect(
                                if (i % 2 == 0) Color.Black else Color.White,
                                Offset(i * stripe, 0f),
                                Size(stripe, size.height)
                            )
                        }
                    }
                    glassScope()!!.GlassButton(
                        onClick = { taps++ },
                        containerColor = Color(0xFF3050A0),
                        contentColor = Color.White,
                        size = 96.dp,
                        modifier = Modifier.align(Alignment.Center).semantics { contentDescription = "Button" }
                    ) {}
                }
            }
        }
        val page = picture(compose.onNodeWithTag("page"))
        save(page, "glass-stripes")
        val reach = (30 * compose.density.density).toInt()
        val row = (-reach..reach).map { page.getPixel(page.width / 2 + it, page.height / 2) }
        val blue = row.map { android.graphics.Color.blue(it) - android.graphics.Color.red(it) }
        val light = row.map { android.graphics.Color.green(it) }
        assertTrue("the button must be tinted blue: $blue", blue.all { it > 30 })
        assertTrue("the stripes must show through: $light", light.max() - light.min() > 25)

        compose.onNodeWithContentDescription("Button").performClick()
        compose.runOnIdle { assertEquals(1, taps) }
    }

    /** While one page fades into the next there is nothing solid behind the bottom bar. */
    @Test
    fun glassOverAnEmptyPageKeepsThePagesColour() {
        compose.setContent {
            Themed {
                Surface(Modifier.fillMaxSize()) {
                    GlassHost(page = Color.White) {
                        glassScope()!!.GlassButton(
                            onClick = {},
                            containerColor = Color.White,
                            contentColor = Color.Black,
                            size = 96.dp,
                            modifier = Modifier.align(Alignment.Center).testTag("glass")
                        ) {}
                    }
                }
            }
        }
        val glass = picture(compose.onNodeWithTag("glass"))
        val green = android.graphics.Color.green(glass.getPixel(glass.width / 2, glass.height / 2))
        assertTrue("white glass over a white page, got $green", green > 245)
    }

    @Test
    fun messagesPassBehindTheMessageBoxAndTheLastOneEndsAboveIt() {
        val listState = LazyListState()
        var sent = 0
        var typed = ""
        lateinit var view: View
        compose.setContent {
            view = LocalView.current
            Themed { GlassHost(Modifier.fillMaxSize()) { Chat(listState, onInput = { typed = it }, onSend = { sent++ }) } }
        }
        compose.waitForIdle()
        fun box() = compose.onNodeWithText("Draft").fetchSemanticsNode().boundsInRoot
        fun lastMessage() = compose.onNodeWithText("Message 39.", substring = true).fetchSemanticsNode().boundsInRoot

        save(picture(), "glass-chat-light")
        assertFalse("the chat opens at its end", listState.canScrollForward)
        assertTrue("the last message ends above the message box", lastMessage().bottom <= box().top)
        val screen = compose.onRoot().fetchSemanticsNode().size.height
        assertEquals("the list reaches the bottom of the screen", screen, listState.layoutInfo.viewportSize.height)

        // With the keyboard open the end of the chat rises with the message box. Both without a
        // navigation bar: the keyboard covers it, so it would count for less than its height.
        fun keyboard(height: Int) {
            compose.runOnIdle {
                ViewCompat.dispatchApplyWindowInsets(
                    view,
                    WindowInsetsCompat.Builder()
                        .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, height))
                        .build()
                )
            }
            compose.waitForIdle()
        }
        keyboard(0)
        val resting = box().bottom
        keyboard(500)
        assertEquals(resting - 500f, box().bottom, 2f)
        assertFalse("the end of the chat stays in view", listState.canScrollForward)
        assertTrue("above the message box", lastMessage().bottom <= box().top)

        compose.onNodeWithText("Draft").performTextInput("a")
        compose.onNodeWithContentDescription("Send message").performClick()
        compose.onNodeWithContentDescription("Photos and models").performClick()
        compose.onNodeWithText("Take photo").assertExists()
        compose.runOnIdle {
            assertTrue("typing reaches the message box", typed.contains("a"))
            assertEquals(1, sent)
        }
    }

    @Test
    fun theDarkChatIsDrawnWithGlassToo() {
        val listState = LazyListState()
        compose.setContent { Themed(dark = true) { GlassHost(Modifier.fillMaxSize()) { Chat(listState) } } }
        compose.onRoot().performTouchInput { swipeDown(startY = height * 0.3f, endY = height * 0.5f) }
        compose.waitForIdle()
        save(picture(), "glass-chat-dark")
        // A message is behind the message box now; the button to go back down is there and works.
        compose.onNodeWithContentDescription("Scroll to bottom").performClick()
        compose.waitForIdle()
        assertFalse(listState.canScrollForward)
    }

    @Test
    fun theBottomBarFoldsIntoThePlusButtonAndPoursOutAgain() {
        var expanded by mutableStateOf(true)
        var visible by mutableStateOf(true)
        val log = mutableListOf<String>()
        compose.setContent {
            Themed {
                GlassHost(Modifier.fillMaxSize()) {
                    Surface(Modifier.fillMaxSize()) {}
                    glassScope()!!.GlassNavBar(
                        visible = visible,
                        currentRoute = TopLevelTab.CHAT.route,
                        onTabSelected = { log += it.name },
                        onNewChat = { log += "new" },
                        onNewChatWithoutMemory = { log += "no memory" },
                        onTemporaryChat = {},
                        expanded = expanded,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }
        fun plus() = compose.onNodeWithContentDescription("New chat").fetchSemanticsNode().boundsInRoot
        val screen = compose.onRoot().fetchSemanticsNode().size.width
        save(picture(), "glass-bar")
        val beside = plus()
        compose.onNodeWithContentDescription(TopLevelTab.SETTINGS.label).performClick()
        compose.onNodeWithContentDescription("New chat").performClick()
        compose.onNodeWithContentDescription("New chat").performTouchInput { longClick() }
        compose.onNodeWithText("New chat without memory").performClick()
        compose.runOnIdle { assertEquals(listOf("SETTINGS", "new", "no memory"), log.toList()) }

        compose.mainClock.autoAdvance = false
        expanded = false
        compose.mainClock.advanceTimeBy(180)
        save(picture(), "glass-bar-folding")
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        val margin = 16 * compose.density.density
        assertTrue("the + goes to the corner: ${plus()} of $screen", abs(screen - margin - plus().right) < 2f)
        assertEquals("next to the bar", 56f, beside.width / compose.density.density, 1f)
        assertEquals("alone the + is bigger", 80f, plus().width / compose.density.density, 1f)
        assertEquals(plus().width, plus().height, 1f)
        save(picture(), "glass-bar-folded")
        compose.onNodeWithContentDescription(TopLevelTab.SETTINGS.label).assertDoesNotExist()
        compose.onNodeWithContentDescription("New chat").performClick()

        expanded = true
        compose.waitForIdle()
        assertEquals("and back next to the bar", beside.left, plus().left, 1f)
        assertEquals("in its small size", beside.width, plus().width, 1f)

        visible = false
        compose.waitForIdle()
        compose.onNodeWithContentDescription("New chat").assertDoesNotExist()
    }

    /** The messages scroll behind the folded header; the first one still starts below it. */
    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun messagesPassBehindTheFoldedHeaderAndItsTitleStillUnfoldsIt() {
        val listState = LazyListState()
        lateinit var header: ChatHeaderScrollState
        var headerHeight by mutableStateOf(0.dp)
        var statusBar = 0
        var behind = Color.Unspecified
        compose.setContent {
            header = rememberChatHeaderScrollState(startCollapsed = true)
            val density = LocalDensity.current
            statusBar = WindowInsets.statusBars.getTop(density)
            Themed {
                behind = MaterialTheme.colorScheme.tertiaryContainer
                GlassHost(Modifier.fillMaxSize().background(behind)) {
                    Chat(listState, headerHeight = headerHeight, headerCollapsed = header.isCollapsed)
                    Box(Modifier.testTag("header").onSizeChanged { headerHeight = with(density) { it.height.toDp() } }) {
                        ChatTopBar(
                            title = "Weekend plans",
                            modelName = "openai/gpt-5",
                            providerName = "Test",
                            isStreaming = false,
                            onNavigateBack = {},
                            onExportClick = {},
                            onModelClick = {},
                            headerScrollState = header
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        fun headerBottom() = compose.onNodeWithTag("header").fetchSemanticsNode().boundsInRoot.bottom
        val firstVisibleTop = compose.runOnIdle {
            listState.layoutInfo.visibleItemsInfo.first().offset + listState.layoutInfo.beforeContentPadding
        }
        assertTrue("messages are behind the header", firstVisibleTop < headerBottom())
        // Folded, the messages are the whole page: no strip above them and no round corners.
        picture().let { page ->
            save(page, "glass-header-folded")
            for (y in listOf(2, statusBar + 2)) for (x in listOf(2, page.width / 2, page.width - 3)) {
                assertFalse("page at $x, $y", page.shows(behind, x, y))
            }
        }

        // A chat nobody has touched goes back to its end, so a finger moves it first. That unfolds the header.
        compose.onRoot().performTouchInput { swipeDown(startY = height * 0.3f, endY = height * 0.5f) }
        compose.waitForIdle()
        compose.runOnIdle { header.reset(collapsed = true) }
        compose.waitForIdle()
        compose.runOnIdle { listState.requestScrollToItem(0) }
        compose.waitForIdle()
        val first = compose.onNodeWithText("Message 0.", substring = true).fetchSemanticsNode().boundsInRoot
        assertTrue("the first message starts below the header", first.top >= headerBottom())

        compose.onNodeWithContentDescription("Weekend plans. Tap to expand header").performClick()
        compose.waitForIdle()
        compose.runOnIdle { assertFalse(header.isCollapsed) }
        picture().let { save(it, "glass-header-open"); assertCard(it, headerBottom().toInt(), behind) }
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { header.reset(collapsed = true) }
        film("header")
        compose.runOnUiThread { header.reset(collapsed = false) }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Export").assertExists()
    }

    /** Without glass too: the card is there under an open header only. */
    @Test
    fun theCardGoesWhenTheHeaderFoldsWithoutGlass() {
        var collapsed by mutableStateOf(false)
        var behind = Color.Unspecified
        compose.setContent {
            Themed(glass = false) {
                behind = MaterialTheme.colorScheme.tertiaryContainer
                Box(Modifier.fillMaxSize().background(behind)) {
                    Chat(LazyListState(), headerHeight = 100.dp, headerCollapsed = collapsed)
                }
            }
        }
        compose.waitForIdle()
        val top = with(compose.density) { 100.dp.roundToPx() }
        assertCard(picture(), top, behind)
        collapsed = true
        compose.waitForIdle()
        val page = picture()
        for (x in listOf(2, page.width / 2, page.width - 3)) assertFalse("page at $x", page.shows(behind, x, top + 2))
    }

    private fun Bitmap.shows(colour: Color, x: Int, y: Int): Boolean {
        val seen = Color(getPixel(x, y))
        return abs(seen.red - colour.red) + abs(seen.green - colour.green) + abs(seen.blue - colour.blue) < 0.03f
    }

    /** The messages' card starts at [top], with round corners: what is [behind] it shows in the very corners. */
    private fun assertCard(page: Bitmap, top: Int, behind: Color) {
        assertTrue("round corner at $top", page.shows(behind, 2, top + 2) && page.shows(behind, page.width - 3, top + 2))
        assertFalse("card at $top", page.shows(behind, page.width / 2, top + 2))
    }

    /** Glass draws on its page, so a menu, a sheet and a scrolling list must fall back to solid controls. */
    @Test
    fun menusAndListsUseSolidControls() {
        var onPage: GlassScope? = null
        var inMenu: GlassScope? = null
        var inList: GlassScope? = null
        var menuShown = false
        compose.setContent {
            Themed {
                GlassHost(Modifier.fillMaxSize()) {
                    onPage = glassScope()
                    NoGlass { inList = glassScope() }
                    Popup {
                        inMenu = glassScope()
                        menuShown = true
                    }
                }
            }
        }
        compose.runOnIdle {
            assertNotNull(onPage)
            assertTrue(menuShown)
            assertNull(inList)
            assertNull(inMenu)
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun theHomeButtonsTheSearchFieldAndTheNewButtonAreGlassAndWork() {
        val log = mutableListOf<String>()
        var search by mutableStateOf(false)
        compose.setContent {
            Themed {
                GlassHost(Modifier.fillMaxSize()) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainer) {
                        if (search) {
                            var query by remember { mutableStateOf("") }
                            Box {
                                ChatSearchBar(
                                    query = query,
                                    onQueryChange = { query = it; log += it },
                                    onClear = { query = "" },
                                    onClose = { log += "close" }
                                )
                            }
                        } else {
                            Box(contentAlignment = Alignment.TopStart) {
                                ConversationsTopBar(
                                    scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(),
                                    statusText = "12 chats",
                                    onSearchClick = { log += "search" },
                                    onTempChatClick = { log += "temporary" }
                                )
                            }
                        }
                    }
                    ExpressiveFab(
                        onClick = { log += "new" },
                        icon = Icons.Filled.Add,
                        contentDescription = "Create",
                        expanded = true,
                        text = "New chat",
                        modifier = Modifier.align(Alignment.BottomEnd)
                    )
                }
            }
        }
        compose.waitForIdle()
        save(picture(), "glass-home")
        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNodeWithContentDescription("Temporary chat").performClick()
        compose.onNodeWithText("New chat").performClick()
        search = true
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).performTextInput("lisbon")
        compose.waitForIdle()
        save(picture(), "glass-search")
        compose.onNodeWithContentDescription("Close search").performClick()
        compose.runOnIdle { assertEquals(listOf("search", "temporary", "new", "lisbon", "close"), log.toList()) }
    }

    /** Glass in a menu cannot blur, so what is behind it has to be faint: black next to white barely shows. */
    @Test
    fun thePageIsFaintBehindGlassInAMenu() {
        compose.setContent {
            Themed {
                Canvas(Modifier.fillMaxSize()) {
                    drawRect(Color.White)
                    drawRect(Color.Black, size = Size(size.width / 2, size.height))
                }
                GlassHost(Modifier.fillMaxSize(), page = Color.Transparent) {
                    glassScope()!!.GlassButton(
                        onClick = {},
                        containerColor = Color(0xFFE5DEFF),
                        contentColor = Color.Black,
                        size = 96.dp,
                        minTint = GLASS_MENU_TINT,
                        modifier = Modifier.align(Alignment.Center)
                    ) {}
                }
            }
        }
        val page = picture()
        save(page, "glass-menu-tint")
        val step = (8 * compose.density.density).toInt()
        fun green(x: Int) = android.graphics.Color.green(page.getPixel(page.width / 2 + x, page.height / 2))
        val seen = green(step) - green(-step)
        assertTrue("the page shows through, but faintly: $seen of 255", seen in 5..30)
    }

    /** A clover has four leaves, with the page showing between them. */
    @Test
    fun anExpressiveShapeIsMadeOfGlass() {
        compose.setContent {
            Themed {
                Surface(Modifier.fillMaxSize(), color = Color.White) {
                    GlassHost(page = Color.White) {
                        glassScope()!!.GlassButton(
                            onClick = {},
                            containerColor = Color(0xFF3050A0),
                            contentColor = Color.White,
                            size = 96.dp,
                            shape = ExpressiveShapeToken.Clover,
                            startAngle = 45,
                            modifier = Modifier.align(Alignment.Center).testTag("clover")
                        ) {}
                    }
                }
            }
        }
        val clover = picture(compose.onNodeWithTag("clover"))
        save(clover, "glass-clover")
        val middle = clover.width / 2
        val out = (middle * 0.96f).toInt()
        val slanted = (out * 0.7071f).toInt()
        val between = clover.getPixel(middle + out, middle)
        val leaf = clover.getPixel(middle + slanted, middle + slanted)
        fun blue(pixel: Int) = android.graphics.Color.blue(pixel) - android.graphics.Color.red(pixel)
        assertTrue("the page shows between two leaves, got ${Integer.toHexString(between)}", blue(between) < 15)
        assertTrue("a leaf is tinted glass, got ${Integer.toHexString(leaf)}", blue(leaf) > 30)
    }

    /** The items leave the button one by one; a tap beside them closes the menu and does nothing else. */
    @Test
    fun thePlusMenuPoursOutOfItsButtonAndGoesBackIn() {
        var photos = 0
        compose.setContent {
            Themed { GlassHost(Modifier.fillMaxSize()) { Chat(LazyListState(), onTakePhoto = { photos++ }) } }
        }
        compose.waitForIdle()
        val items = listOf("Take photo", "Attach photo", "Create image", "Compare models")
        fun bounds(item: String) = compose.onNodeWithText(item).fetchSemanticsNode().boundsInRoot
        val plus = compose.onNodeWithContentDescription("Photos and models")

        compose.mainClock.autoAdvance = false
        plus.performClick()
        film("plus-menu", frames = 20)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        val button = plus.fetchSemanticsNode().boundsInRoot
        val places = items.map { bounds(it) }
        places.zipWithNext { above, below -> assertTrue("$above is above $below", above.bottom <= below.top) }
        assertTrue("$places are above the button at $button", places.last().bottom <= button.top)
        save(picture(), "glass-plus-menu-poured")

        compose.onNodeWithContentDescription("Reasoning: ${ReasoningEffort.HIGH.displayName}").performClick()
        compose.waitForIdle()
        items.forEach { compose.onNodeWithText(it).assertDoesNotExist() }
        compose.onNodeWithText(ReasoningEffort.LOW.displayName).assertDoesNotExist()

        // A finger that slides to another item picks that one.
        plus.performClick()
        compose.waitForIdle()
        val first = bounds(items.first())
        val last = bounds(items.last())
        compose.onNodeWithText(items.last()).performTouchInput {
            down(center)
            moveBy(Offset(0f, (first.center.y - last.center.y) / 2f))
            moveBy(Offset(0f, (first.center.y - last.center.y) / 2f))
            up()
        }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(1, photos) }
        compose.onNodeWithText(items.first()).assertDoesNotExist()
    }

    /** What a pressed button takes, its neighbour gives; the row stays as long as it was. */
    @Test
    fun aPressedButtonGrowsIntoItsNeighbour() {
        val row = GlassNeighbours(2)
        val drawn = Array(2) { Rect.Zero }
        lateinit var root: LayoutCoordinates
        compose.setContent {
            Box(Modifier.fillMaxSize().onGloballyPositioned { root = it }) {
                Row(Modifier.padding(48.dp)) {
                    repeat(2) { index ->
                        val glass = Modifier.onGloballyPositioned { drawn[index] = root.localBoundingBoxOf(it) }
                        Box(Modifier.glassPiece(row, index, glass).size(100.dp))
                    }
                }
            }
        }
        val rest = compose.runOnIdle { drawn.toList() }
        compose.runOnIdle {
            runBlocking {
                row.pieces[0].press.snapTo(1f)
                row.pieces[0].shove.snapTo(1f)
            }
        }
        val pressed = compose.runOnIdle { drawn.toList() }
        assertTrue("it grows: $rest to $pressed", pressed[0].width > rest[0].width + 4f)
        assertTrue("the neighbour gives way", pressed[1].width < rest[1].width - 2f)
        assertEquals("they still touch", pressed[0].right, pressed[1].left, 1f)
        assertEquals("the far end stays", rest[1].right, pressed[1].right, 1f)
    }

    /** It starts where it was typed and ends in the chat; the reply opens below it. */
    @Test
    fun aSentMessageLiftsOutOfTheMessageBox() {
        var sent by mutableStateOf(false)
        compose.setContent {
            Themed {
                GlassHost(Modifier.fillMaxSize()) {
                    Chat(remember { LazyListState() }, onSend = { sent = true }, justSent = sent)
                }
            }
        }
        compose.waitForIdle()
        val box = compose.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Send message").performClick()
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        fun bubble() = compose.onNodeWithText("What about Sunday?").fetchSemanticsNode().boundsInRoot
        val start = bubble()
        film("send", frames = 20)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        val end = bubble()
        assertTrue("it starts at the box $box: $start", start.center.y > box.top - 24 * compose.density.density)
        assertTrue("and goes up and to its side: $start to $end", end.bottom < box.top && end.left > start.left)
        compose.onNodeWithText("Thinking").assertExists()
    }

    /** For looking at: how the pieces move. */
    @Test
    fun filmsOfTheMovements() {
        var scene by mutableStateOf("tabs")
        var tab by mutableStateOf(TopLevelTab.CHAT)
        var shown by mutableStateOf(false)
        compose.setContent {
            Themed {
                GlassHost(Modifier.fillMaxSize()) {
                    if (scene == "tabs") {
                        Surface(Modifier.fillMaxSize()) {}
                        glassScope()!!.GlassNavBar(
                            visible = true,
                            currentRoute = tab.route,
                            onTabSelected = { tab = it },
                            onNewChat = {},
                            onNewChatWithoutMemory = {},
                            onTemporaryChat = {},
                            expanded = true,
                            modifier = Modifier.align(Alignment.BottomCenter).testTag("bar")
                        )
                    } else if (shown) {
                        Chat(remember { LazyListState() }, count = if (scene == "new-chat") 0 else 40)
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription(TopLevelTab.SETTINGS.label).performClick()
        film("tabs", node = compose.onNodeWithTag("bar"))
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithContentDescription("New chat").performTouchInput { longClick() }
        film("new-chat-menu")

        scene = "new-chat"
        compose.mainClock.advanceTimeBy(64)
        shown = true
        compose.mainClock.advanceTimeBy(64)
        film("new-chat")

        shown = false
        compose.mainClock.advanceTimeBy(64)
        scene = "reply"
        shown = true
        compose.mainClock.advanceTimeBy(1_000)
        val copy = compose.onAllNodesWithContentDescription("Copy message").onLast()
        copy.performTouchInput { down(center) }
        film("reply-press", frames = 7)
        copy.performTouchInput { up() }
        film("reply-release", frames = 7)
    }

    @Test
    fun theThinkingLevelsAndThePlusMenuAreGlassAndWork() {
        var effort: ReasoningEffort? = null
        compose.setContent {
            Themed { GlassHost(Modifier.fillMaxSize()) { Chat(LazyListState(), onEffort = { effort = it }) } }
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Reasoning: ${ReasoningEffort.HIGH.displayName}").performClick()
        compose.onNodeWithText(ReasoningEffort.LOW.displayName).assertExists()
        compose.waitForIdle()
        save(picture(), "glass-thinking-levels")
        compose.onNodeWithText(ReasoningEffort.LOW.displayName).performClick()
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(ReasoningEffort.LOW, effort) }

        compose.onNodeWithContentDescription("Photos and models").performClick()
        compose.onNodeWithText("Create image").assertExists()
        compose.waitForIdle()
        save(picture(), "glass-plus-menu")
    }

    @Test
    fun theChatsAndArchivePillsAreGlassAndWork() {
        var filter by mutableStateOf(ConversationListFilter.ACTIVE)
        compose.setContent {
            Themed {
                GlassHost(Modifier.fillMaxSize().testTag("page")) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        ConversationFilterBar(
                            selectedFilter = filter,
                            archivedCount = 2,
                            onSelectFilter = { filter = it },
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("Chats").assertIsSelected()
        compose.onNodeWithText("Archive (2)").assertIsNotSelected().performClick()
        compose.onNodeWithText("Archive (2)").assertIsSelected()
        save(picture(), "glass-pills")
        compose.runOnIdle { assertEquals(ConversationListFilter.ARCHIVED, filter) }
    }

    /** A pill is lower than its touch target. Its edge once went around the target: a second outline around the pill. */
    @Test
    fun theGlassEdgeOfAPillIsWhereThePillIs() {
        val page = Color.White
        val fill = Color(0xFF5B73A8)
        val colors = ExpressiveButtonColors(container = fill, content = Color.White)
        compose.setContent {
            Themed {
                Column {
                    Box(Modifier.testTag("chip").background(page).padding(24.dp)) {
                        ExpressiveFilterChip(
                            selected = true,
                            onClick = {},
                            label = { Text("30 days") },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = fill)
                        )
                    }
                    Box(Modifier.testTag("small button").background(page).padding(24.dp)) {
                        ExpressiveButton(onClick = {}, text = "Test", colors = colors, size = ExpressiveButtonSize.Chip)
                    }
                    Box(Modifier.testTag("button").background(page).padding(24.dp)) {
                        ExpressiveButton(onClick = {}, text = "Save", colors = colors)
                    }
                }
            }
        }
        for ((name, height) in listOf("chip" to 40f, "small button" to 40f, "button" to 56f)) {
            val picture = picture(compose.onNodeWithTag(name))
            save(picture, "glass-pill-" + name.replace(' ', '-'))
            val drawn = (0 until picture.height).filter { y ->
                (0 until picture.width).any { x -> picture.getPixel(x, y) != android.graphics.Color.WHITE }
            }
            val seen = (drawn.last() - drawn.first() + 1) / compose.density.density
            // A smooth edge leaves a faint row above and below. The outline around the touch target was 8dp too tall.
            assertEquals("$name: the height of everything that is drawn", height, seen, 3f)
        }
    }

    /** They scroll with the reply, so their glass is drawn with them, and melts together where it is pressed. */
    @Test
    fun theButtonsUnderAReplyAreGlassAndWork() {
        val listState = LazyListState()
        var copied = 0
        var glassIn by mutableStateOf(true)
        compose.setContent {
            Themed(glass = glassIn) { GlassHost(Modifier.fillMaxSize()) { Chat(listState, onCopy = { copied++ }) } }
        }
        compose.waitForIdle()
        val copy = compose.onAllNodesWithContentDescription("Copy message").onLast()
        val glass = picture(copy)
        save(picture(), "glass-reply-buttons")
        copy.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(200)
        save(picture(), "glass-reply-buttons-pressed")
        copy.performTouchInput { up() }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(1, copied) }

        glassIn = false
        compose.waitForIdle()
        val solid = picture(compose.onAllNodesWithContentDescription("Copy message").onLast())
        fun contrast(picture: Bitmap): Int {
            // Straight down through the button, left of its icon: glass has an edge there, a solid one does not.
            val x = picture.width / 5
            val column = (picture.height / 4 until picture.height * 3 / 4).map { android.graphics.Color.green(picture.getPixel(x, it)) }
            return column.max() - column.min()
        }
        val top = (0 until glass.height).map { android.graphics.Color.green(glass.getPixel(glass.width / 5, it)) }
        val plain = (0 until solid.height).map { android.graphics.Color.green(solid.getPixel(solid.width / 5, it)) }
        assertTrue("glass has an edge: $top, solid: $plain", top.max() - top.min() > plain.max() - plain.min() + 4)
        assertTrue("and a calm middle", contrast(glass) < 60)
    }

    /** A menu is a window of its own: its glass shows the page it opened over, blurred. */
    @Test
    fun aMenuShowsThePageUnderIt() {
        var menu = Offset.Zero
        compose.setContent {
            Themed {
                GlassHost(Modifier.fillMaxSize()) {
                    Canvas(Modifier.fillMaxSize()) {
                        val stripe = 32.dp.toPx()
                        repeat((size.width / stripe).toInt() + 1) { i ->
                            drawRect(if (i % 2 == 0) Color.Black else Color.White, Offset(i * stripe, 0f), Size(stripe, size.height))
                        }
                    }
                    Box(Modifier.align(Alignment.Center)) {
                        AppDropdownMenu(expanded = true, onDismissRequest = {}) {
                            Box(Modifier.size(200.dp, 160.dp).onGloballyPositioned { menu = it.positionOnScreen() })
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val screen = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        save(screen, "glass-menu-over-stripes")
        val dp = compose.density.density
        val row = (30..170).map { android.graphics.Color.green(screen.getPixel((menu.x + it * dp).toInt(), (menu.y + 80 * dp).toInt())) }
        assertTrue("the page shows through the menu, faintly: $row", row.max() - row.min() in 5..90)
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun thePageBlursBehindASheetAndADialog() {
        val windows = GlassWindows()
        var dialog by mutableStateOf(false)
        var sheet by mutableStateOf(false)
        compose.setContent {
            Themed {
                CompositionLocalProvider(LocalGlassWindows provides windows) {
                    Box(Modifier.fillMaxSize().blurredBehindWindows(windows)) {
                        GlassHost(Modifier.fillMaxSize()) { Chat(LazyListState()) }
                    }
                    if (dialog) {
                        AppAlertDialog(
                            onDismissRequest = { dialog = false },
                            confirmButton = { ExpressiveButton(onClick = { dialog = false }, text = "Delete") },
                            title = { Text("Delete this chat?") },
                            text = { Text("You can undo this for a few seconds.") }
                        )
                    }
                    if (sheet) {
                        AppBottomSheet(onDismissRequest = { sheet = false }, sheetState = rememberModalBottomSheetState()) {
                            Text("A sheet of glass", Modifier.padding(24.dp).height(240.dp))
                        }
                    }
                }
            }
        }
        compose.runOnIdle { assertEquals(0, windows.open) }
        dialog = true
        compose.waitForIdle()
        compose.runOnIdle { assertEquals("the page blurs", 1, windows.open) }
        saveScreen("glass-dialog")
        compose.onNodeWithText("Delete").performClick()
        compose.waitForIdle()
        compose.runOnIdle { assertEquals("and is sharp again", 0, windows.open) }

        sheet = true
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(1, windows.open) }
        saveScreen("glass-sheet")
        sheet = false
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(0, windows.open) }
    }

    /** What scrolls keeps its own colour and gets a glass edge, brightest at the top left and the bottom right. */
    @Test
    fun aCardGetsAGlassEdgeOnlyWithGlassOn() {
        var glassIn by mutableStateOf(true)
        compose.setContent {
            Themed(glass = glassIn) {
                Surface(Modifier.fillMaxSize(), color = Color.Black) {
                    Box(contentAlignment = Alignment.Center) {
                        Box(
                            Modifier.testTag("card").size(200.dp, 120.dp)
                                .glassSheen(RoundedCornerShape(24.dp))
                                .background(Color(0xFF808080), RoundedCornerShape(24.dp))
                        )
                    }
                }
            }
        }
        fun corner(): Pair<Int, Int> {
            val card = picture(compose.onNodeWithTag("card"))
            save(card, "glass-card-$glassIn")
            val green = (0 until card.height / 2).map { android.graphics.Color.green(card.getPixel(it, it)) }
            return green.max() to android.graphics.Color.green(card.getPixel(card.width / 2, card.height / 2))
        }
        val (edge, middle) = corner()
        assertTrue("an edge brighter than the card: $edge, $middle", edge > middle + 15)
        assertEquals("the card keeps its colour", 128, middle)
        glassIn = false
        compose.waitForIdle()
        assertEquals("no edge with glass off", 128 to 128, corner())
    }

    @Composable
    private fun Themed(dark: Boolean = false, glass: Boolean = true, content: @Composable () -> Unit) = MaterialChatTheme(
        themeMode = if (dark) AppPreferences.ThemeMode.DARK else AppPreferences.ThemeMode.LIGHT,
        dynamicColor = false,
        glassControls = glass,
        content = content
    )

    @Composable
    private fun Chat(
        listState: LazyListState,
        onInput: (String) -> Unit = {},
        onSend: () -> Unit = {},
        headerHeight: Dp = 0.dp,
        headerCollapsed: Boolean = false,
        onEffort: (ReasoningEffort) -> Unit = {},
        onCopy: () -> Unit = {},
        onTakePhoto: () -> Unit = {},
        count: Int = 40,
        justSent: Boolean = false
    ) {
        val messages = List(count) { index ->
            Message(
                id = "m$index",
                conversationId = "c",
                role = if (index % 2 == 0) MessageRole.USER else MessageRole.ASSISTANT,
                content = "Message $index. " + "A few more words to fill the line. ".repeat(12)
            )
        } + if (!justSent) emptyList() else listOf(
            Message(id = "sent", conversationId = "c", role = MessageRole.USER, content = "What about Sunday?"),
            Message(id = "reply", conversationId = "c", role = MessageRole.ASSISTANT, content = "", isStreaming = true)
        )
        ChatContent(
            state = ChatUiState.Success(
                conversationId = "c",
                conversationTitle = "Long chat",
                providerName = "Test",
                modelName = "model",
                messages = messages.map { MessageUiItem(message = it, showActions = true) },
                inputText = "Draft",
                hapticsEnabled = false
            ),
            paddingValues = PaddingValues(top = headerHeight),
            headerCollapsed = headerCollapsed,
            listState = listState,
            onInputChange = onInput,
            onSendMessage = onSend,
            onGenerateImage = {},
            onCancelStreaming = {},
            onCopyMessage = { onCopy() },
            onRegenerateResponse = {},
            onBranchFromMessage = {},
            onRedoWithModel = {},
            onBookmarkToggle = {},
            onBookmarkLongPress = {},
            bookmarkedMessageIds = emptySet(),
            onNavigatePrevious = {},
            onNavigateNext = {},
            onAttachImage = {},
            onTakePhoto = onTakePhoto,
            onRemoveAttachment = {},
            reasoningEffort = ReasoningEffort.HIGH,
            onReasoningEffortChange = onEffort,
            editingMessageId = null,
            editingText = "",
            onStartEditing = {},
            onUpdateEditingText = {},
            onSubmitEdit = {},
            onCancelEdit = {}
        )
    }

    /**
     * The first glass in a process builds its shader, which takes the test phone's software graphics
     * longer than the two seconds a picture waits for its frame.
     */
    private fun picture(node: SemanticsNodeInteraction = compose.onRoot()): Bitmap {
        repeat(3) {
            try {
                return node.captureToImage().asAndroidBitmap()
            } catch (_: ComposeTimeoutException) {
                // Drawn by now, or the next try waits again.
            }
        }
        return node.captureToImage().asAndroidBitmap()
    }

    /** The next moments of a movement as pictures, for looking at. Stops the test's clock. */
    private fun film(name: String, frames: Int = 14, step: Long = 32, node: SemanticsNodeInteraction = compose.onRoot()) {
        repeat(frames) { index ->
            save(picture(node), "film-$name-%02d".format(index))
            compose.mainClock.advanceTimeBy(step)
        }
    }

    /** The whole screen: a menu is a window of its own, which a picture of the page leaves out. */
    private fun saveScreen(name: String) {
        InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()?.let { save(it, name) }
    }

    private fun save(bitmap: Bitmap, name: String) {
        val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val directory = if (output != null) File(output, "glass")
        else File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "glass")
        check(directory.isDirectory || directory.mkdirs())
        File(directory, "$name.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
