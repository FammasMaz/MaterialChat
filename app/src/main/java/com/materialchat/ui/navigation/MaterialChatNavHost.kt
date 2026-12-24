package com.materialchat.ui.navigation

import com.materialchat.ui.glass.GlassHost
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.AnimatedContentScope
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavController
import androidx.navigation.NavBackStackEntry
import com.materialchat.ui.theme.LocalChatHapticsEnabled
import com.materialchat.ui.theme.LocalHapticsEnabled
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.materialchat.ui.screens.arena.ArenaScreen
import com.materialchat.ui.screens.arena.components.ArenaLeaderboard
import com.materialchat.ui.screens.bookmarks.BookmarksScreen
import com.materialchat.ui.screens.canvas.SmartCanvasScreen
import com.materialchat.ui.screens.chat.ChatScreen
import com.materialchat.ui.screens.conversations.ConversationsScreen
import com.materialchat.ui.screens.explore.ExploreScreen
import com.materialchat.ui.screens.generatedimages.GeneratedImagesScreen
import com.materialchat.ui.screens.insights.InsightsScreen
import com.materialchat.ui.screens.memories.MemoriesScreen
import com.materialchat.ui.screens.mindmap.MindMapScreen
import com.materialchat.ui.screens.onboarding.OnboardingScreen
import com.materialchat.ui.screens.personas.PersonaStudioScreen
import com.materialchat.ui.screens.settings.InteractionSettingsScreen
import com.materialchat.ui.screens.settings.ModelAssignmentsScreen
import com.materialchat.ui.screens.settings.OnDeviceModelsScreen
import com.materialchat.ui.screens.settings.SettingsScreen
import com.materialchat.ui.screens.workflows.WorkflowBuilderScreen
import com.materialchat.ui.screens.workflows.WorkflowExecutionScreen
import com.materialchat.ui.screens.workflows.WorkflowsScreen
import com.materialchat.ui.theme.ExpressiveMotion

/**
 * CompositionLocal for SharedTransitionScope - enables FAB-to-Input morph animation.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

/**
 * CompositionLocal for AnimatedVisibilityScope - required for shared element transitions.
 */
val LocalAnimatedVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** A destination. Its floating controls draw their glass on this page, so they move and fade with it. */
private fun NavGraphBuilder.page(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit
) = composable(route = route, arguments = arguments) { entry ->
    val page = this
    GlassHost(Modifier.fillMaxSize()) { page.content(entry) }
}

private val TabRoutes = TopLevelTab.entries.map { it.route }

/**
 * Between two tabs nothing slides, because neither is deeper than the other: the old page goes at once
 * and the new one settles in its place, while the pill in the bar moves.
 */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.isBetweenTabs(): Boolean =
    initialState.destination.route in TabRoutes && targetState.destination.route in TabRoutes

private val TabEnter = fadeIn(animationSpec = ExpressiveMotion.Effects.alpha()) +
    scaleIn(initialScale = 0.96f, animationSpec = ExpressiveMotion.Spatial.container())
private val TabExit = fadeOut(animationSpec = ExpressiveMotion.Effects.fast())

/**
 * Shared element key for FAB-to-Input container transform.
 */
const val SHARED_ELEMENT_FAB_TO_INPUT = "fab_to_input_container"

/**
 * Main navigation host for MaterialChat app.
 * Handles navigation between all screens including Conversations, Chat, Settings,
 * and the Explore hub.
 *
 * Uses Material 3 Expressive spring-physics animations for transitions:
 * - Forward: the incoming screen slides in from a quarter width on the slow
 *   spatial spring while the outgoing screen parallaxes away and fades.
 * - Back: the outgoing screen scales down to 0.9 and slides toward the edge, so a
 *   predictive-back gesture (which seeks this transition) reads as the screen
 *   being peeled off; the previous screen scales back up underneath it.
 * - Between two tabs: a quick fade in place.
 * All specs come from [ExpressiveMotion]; nothing is hand-tuned here.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MaterialChatNavHost(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
    startDestination: String = Screen.startDestination
) {
    // SharedTransitionScope provided by parent (MaterialChatApp) for FAB-to-Input morph
    NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = modifier,
        enterTransition = {
            if (isBetweenTabs()) TabEnter else fadeIn(animationSpec = ExpressiveMotion.Effects.reveal()) +
                slideIntoContainer(
                    towards = AnimatedContentTransitionScope.SlideDirection.Start,
                    animationSpec = ExpressiveMotion.Spatial.screenSlide(),
                    initialOffset = { it / 4 }
                )
        },
        exitTransition = {
            if (isBetweenTabs()) TabExit else fadeOut(animationSpec = ExpressiveMotion.Effects.alpha()) +
                slideOutOfContainer(
                    towards = AnimatedContentTransitionScope.SlideDirection.Start,
                    animationSpec = ExpressiveMotion.Spatial.collapse(),
                    targetOffset = { it / 8 }
                )
        },
        popEnterTransition = {
            if (isBetweenTabs()) TabEnter else fadeIn(animationSpec = ExpressiveMotion.Effects.reveal()) +
                scaleIn(
                    initialScale = 0.95f,
                    animationSpec = ExpressiveMotion.Spatial.expand()
                ) +
                slideIntoContainer(
                    towards = AnimatedContentTransitionScope.SlideDirection.End,
                    animationSpec = ExpressiveMotion.Spatial.screenSlide(),
                    initialOffset = { it / 8 }
                )
        },
        popExitTransition = {
            if (isBetweenTabs()) TabExit else fadeOut(animationSpec = ExpressiveMotion.Effects.alpha()) +
                scaleOut(
                    targetScale = 0.9f,
                    animationSpec = ExpressiveMotion.Spatial.container()
                ) +
                slideOutOfContainer(
                    towards = AnimatedContentTransitionScope.SlideDirection.End,
                    animationSpec = ExpressiveMotion.Spatial.screenSlide(),
                    targetOffset = { it / 4 }
                )
        }
    ) {
        page(route = Screen.Onboarding.route) {
            OnboardingScreen(
                onComplete = {
                    navController.navigate(Screen.Conversations.route) {
                        popUpTo(Screen.Onboarding.route) { inclusive = true }
                        launchSingleTop = true
                    }
                },
                onOpenProviderSettings = {
                    navController.navigate(Screen.Settings.route) {
                        popUpTo(Screen.Onboarding.route) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }

        // Conversations list screen (home)
        page(route = Screen.Conversations.route) { entry ->
            CompositionLocalProvider(
                LocalAnimatedVisibilityScope provides this@page
            ) {
                ConversationsScreen(
                    onNavigateToChat = { conversationId ->
                        navController.navigateFrom(entry, Screen.Chat.createRoute(conversationId))
                    },
                    onNavigateToSettings = {
                        navController.navigateFrom(entry, Screen.Settings.route)
                    }
                )
            }
        }

        // Chat screen with conversation ID argument. It hosts its own glass, inside its back gesture.
        composable(
            route = Screen.Chat.route,
            arguments = listOf(
                navArgument(Screen.Chat.ARG_CONVERSATION_ID) {
                    type = NavType.StringType
                },
                navArgument(Screen.Chat.ARG_AUTO_SEND) {
                    type = NavType.BoolType
                    defaultValue = false
                },
                navArgument(Screen.Chat.ARG_OVERRIDE_MODEL) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) { entry ->
            val conversationId = entry.arguments?.getString(Screen.Chat.ARG_CONVERSATION_ID)
                ?: return@composable

            CompositionLocalProvider(
                LocalAnimatedVisibilityScope provides this@composable,
                LocalHapticsEnabled provides LocalChatHapticsEnabled.current
            ) {
                ChatScreen(
                    onNavigateBack = { navController.popFrom(entry) },
                    onNavigateToBranch = { newId, autoSend, overrideModel ->
                        navController.replaceFrom(entry, Screen.Chat.createRoute(newId, autoSend, overrideModel))
                    },
                    onNavigateToCanvas = { artifact ->
                        val artifactData = "${artifact.type.name}:::${artifact.language ?: ""}:::${artifact.code}"
                        navController.navigateFrom(entry, Screen.Canvas.createRoute(artifactData))
                    },
                    onNavigateToMindMap = { conversationId ->
                        navController.navigateFrom(entry, Screen.MindMap.createRoute(conversationId))
                    }
                )
            }
        }

        // Settings screen
        page(route = Screen.Settings.route) { entry ->
            SettingsScreen(
                onNavigateToInteractionSettings = {
                    navController.navigateFrom(entry, Screen.InteractionSettings.route)
                },
                onNavigateToModelAssignments = {
                    navController.navigateFrom(entry, Screen.ModelAssignments.route)
                },
                onNavigateToOnDeviceModels = {
                    navController.navigateFrom(entry, Screen.OnDeviceModels.route)
                },
                onNavigateToMemories = {
                    navController.navigateFrom(entry, Screen.Memories.route)
                }
            )
        }

        page(route = Screen.InteractionSettings.route) { entry ->
            InteractionSettingsScreen(
                onNavigateBack = { navController.popFrom(entry) }
            )
        }

        page(route = Screen.OnDeviceModels.route) { entry ->
            OnDeviceModelsScreen(
                onNavigateBack = { navController.popFrom(entry) }
            )
        }

        page(route = Screen.ModelAssignments.route) { entry ->
            ModelAssignmentsScreen(
                onNavigateBack = { navController.popFrom(entry) }
            )
        }

        // Arena mode screen
        page(route = Screen.Arena.route) { entry ->
            ArenaScreen(
                onNavigateBack = { navController.popFrom(entry) },
                onNavigateToLeaderboard = {
                    navController.navigateFrom(entry, Screen.ArenaLeaderboard.route)
                }
            )
        }

        // Arena leaderboard screen
        page(route = Screen.ArenaLeaderboard.route) { entry ->
            ArenaLeaderboard(
                onNavigateBack = { navController.popFrom(entry) }
            )
        }

        // Insights dashboard screen
        page(route = Screen.Insights.route) { entry ->
            InsightsScreen(
                onNavigateBack = { navController.popFrom(entry) }
            )
        }

        // Persona studio screen
        page(route = Screen.PersonaStudio.route) { entry ->
            PersonaStudioScreen(
                onNavigateBack = { navController.popFrom(entry) }
            )
        }

        // Bookmarks knowledge base screen
        page(route = Screen.Bookmarks.route) { entry ->
            BookmarksScreen(
                onNavigateBack = { navController.popFrom(entry) },
                onNavigateToConversation = { conversationId ->
                    navController.navigateFrom(entry, Screen.Chat.createRoute(conversationId))
                }
            )
        }

        page(route = Screen.Memories.route) { entry ->
            MemoriesScreen(
                onNavigateBack = { navController.popFrom(entry) }
            )
        }

        // Smart Canvas screen for rendering live artifacts
        page(
            route = Screen.Canvas.route,
            arguments = listOf(
                navArgument(Screen.Canvas.ARG_ARTIFACT_DATA) {
                    type = NavType.StringType
                }
            )
        ) { entry ->
            SmartCanvasScreen(
                onNavigateBack = { navController.popFrom(entry) }
            )
        }

        // Mind Map screen for conversation branch visualization
        page(
            route = Screen.MindMap.route,
            arguments = listOf(
                navArgument(Screen.MindMap.ARG_CONVERSATION_ID) {
                    type = NavType.StringType
                }
            )
        ) { entry ->
            MindMapScreen(
                onNavigateBack = { navController.popFrom(entry) },
                onNavigateToConversation = { conversationId ->
                    navController.replaceFrom(entry, Screen.Chat.createRoute(conversationId))
                }
            )
        }

        // Workflows list screen
        page(route = Screen.Workflows.route) { entry ->
            WorkflowsScreen(
                onNavigateBack = { navController.popFrom(entry) },
                onNavigateToBuilder = { workflowId ->
                    navController.navigateFrom(entry, Screen.WorkflowBuilder.createRoute(workflowId))
                },
                onNavigateToExecution = { workflowId ->
                    navController.navigateFrom(entry, Screen.WorkflowExecution.createRoute(workflowId))
                }
            )
        }

        // Workflow builder screen
        page(
            route = Screen.WorkflowBuilder.route,
            arguments = listOf(
                navArgument(Screen.WorkflowBuilder.ARG_WORKFLOW_ID) {
                    type = NavType.StringType
                }
            )
        ) { entry ->
            WorkflowBuilderScreen(
                onNavigateBack = { navController.popFrom(entry) }
            )
        }

        // Workflow execution screen
        page(
            route = Screen.WorkflowExecution.route,
            arguments = listOf(
                navArgument(Screen.WorkflowExecution.ARG_WORKFLOW_ID) {
                    type = NavType.StringType
                }
            )
        ) { entry ->
            WorkflowExecutionScreen(
                onNavigateBack = { navController.popFrom(entry) }
            )
        }

        // Generated image library
        page(route = Screen.GeneratedImages.route) { entry ->
            GeneratedImagesScreen(
                onNavigateBack = { navController.popFrom(entry) },
                onNavigateToConversation = { conversationId ->
                    navController.navigateFrom(entry, Screen.Chat.createRoute(conversationId))
                }
            )
        }

        // Explore hub screen
        page(route = Screen.Explore.route) { entry ->
            ExploreScreen(
                onNavigateToArena = {
                    navController.navigateFrom(entry, Screen.Arena.route)
                },
                onNavigateToInsights = {
                    navController.navigateFrom(entry, Screen.Insights.route)
                },
                onNavigateToBookmarks = {
                    navController.navigateFrom(entry, Screen.Bookmarks.route)
                },
                onNavigateToGeneratedImages = {
                    navController.navigateFrom(entry, Screen.GeneratedImages.route)
                },
                onNavigateToWorkflows = {
                    navController.navigateFrom(entry, Screen.Workflows.route)
                },
                onNavigateToPersonas = {
                    navController.navigateFrom(entry, Screen.PersonaStudio.route)
                }
            )
        }
        }
}

/**
 * Navigation that acts only while [from] is still the current screen. A leaving screen keeps
 * handling touches until its transition ends, so without this a second quick tap on Back also
 * closes the screen underneath, and a second tap on a row opens it twice.
 */
internal fun NavController.navigateFrom(from: NavBackStackEntry, route: String) {
    if (currentBackStackEntry?.id == from.id) navigate(route)
}

/** [navigateFrom] for going back. */
internal fun NavController.popFrom(from: NavBackStackEntry) {
    if (currentBackStackEntry?.id == from.id) popBackStack()
}

/** [navigateFrom] for opening [route] in place of the current screen. */
internal fun NavController.replaceFrom(from: NavBackStackEntry, route: String) {
    if (currentBackStackEntry?.id == from.id) {
        popBackStack()
        navigate(route)
    }
}
