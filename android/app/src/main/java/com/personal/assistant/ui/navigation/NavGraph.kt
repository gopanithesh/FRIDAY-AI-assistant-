package com.personal.assistant.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import com.personal.assistant.ui.components.BottomNavBar
import com.personal.assistant.ui.screens.actionreview.ActionReviewScreen
import com.personal.assistant.ui.screens.activity.ActivityScreen
import com.personal.assistant.ui.screens.activity.ActivityViewModel
import com.personal.assistant.ui.screens.auth.AuthViewModel
import com.personal.assistant.ui.screens.auth.LoginScreen
import com.personal.assistant.ui.screens.auth.RegisterScreen
import com.personal.assistant.ui.screens.conversation.ChatViewModel
import com.personal.assistant.ui.screens.conversation.ConversationScreen
import com.personal.assistant.ui.screens.home.HomeScreen
import com.personal.assistant.ui.screens.memory.MemoryScreen
import com.personal.assistant.ui.screens.memory.MemoryViewModel
import com.personal.assistant.ui.screens.settings.SettingsScreen
import com.personal.assistant.ui.screens.tasks.TasksScreen
import com.personal.assistant.ui.screens.tasks.TasksViewModel

/**
 * Root navigation graph for Phase 1 Authentication.
 *
 * Flow:
 *  - Unauthenticated: Start at LOGIN -> Authenticate -> HOME (Login popped from back-stack)
 *  - Authenticated: Start directly at HOME
 *  - Logout: Clears all back-stack entries and returns to LOGIN
 */
@Composable
fun AppNavGraph(
    navController: NavHostController,
    isAuthenticated: Boolean
) {
    val startDestination = if (isAuthenticated) {
        ScreenRoutes.Home.route
    } else {
        ScreenRoutes.Login.route
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val showBottomBar = currentRoute in listOf(
        ScreenRoutes.Home.route,
        ScreenRoutes.Tasks.route,
        ScreenRoutes.Memory.route,
        ScreenRoutes.Activity.route,
        ScreenRoutes.Settings.route
    )

    val chatViewModel: ChatViewModel = hiltViewModel()

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                BottomNavBar(navController = navController)
            }
        }
    ) { innerPadding ->

        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier.padding(innerPadding)
        ) {

            // ── LOGIN SCREEN ──
            composable(ScreenRoutes.Login.route) {
                val authViewModel: AuthViewModel = hiltViewModel()
                LoginScreen(
                    viewModel = authViewModel,
                    onLoginSuccess = {
                        navController.navigate(ScreenRoutes.Home.route) {
                            popUpTo(ScreenRoutes.Login.route) { inclusive = true }
                        }
                    },
                    onNavigateToRegister = {
                        navController.navigate(ScreenRoutes.Register.route)
                    }
                )
            }

            // ── REGISTER (Fallback / Account Creation) ──
            composable(ScreenRoutes.Register.route) {
                val authViewModel: AuthViewModel = hiltViewModel()
                RegisterScreen(
                    viewModel = authViewModel,
                    onRegisterSuccess = {
                        navController.navigate(ScreenRoutes.Home.route) {
                            popUpTo(ScreenRoutes.Register.route) { inclusive = true }
                        }
                    },
                    onNavigateToLogin = {
                        navController.popBackStack()
                    }
                )
            }

            // ── FRIDAY HOME ──
            composable(ScreenRoutes.Home.route) {
                HomeScreen(
                    onNavigateToChat = { prompt ->
                        if (!prompt.isNullOrBlank()) {
                            chatViewModel.sendMessage(prompt)
                        }
                        navController.navigate(ScreenRoutes.Conversation.newConversation())
                    },
                    onNavigateToTasks = {
                        navController.navigate(ScreenRoutes.Tasks.route)
                    }
                )
            }

            // ── CONVERSATION ──
            composable(
                route = ScreenRoutes.Conversation.route,
                arguments = listOf(
                    navArgument(ScreenRoutes.Conversation.ARG_CONVERSATION_ID) {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                )
            ) { backStackEntry ->
                val conversationId = backStackEntry.arguments
                    ?.getString(ScreenRoutes.Conversation.ARG_CONVERSATION_ID)
                    ?.takeIf { it.isNotBlank() }

                ConversationScreen(
                    viewModel = chatViewModel,
                    initialConversationId = conversationId,
                    onNavigateToActionReview = {
                        navController.navigate(ScreenRoutes.ActionReview.route)
                    }
                )
            }

            // ── ACTION REVIEW ──
            composable(ScreenRoutes.ActionReview.route) {
                ActionReviewScreen(
                    chatViewModel = chatViewModel,
                    onBack = { navController.popBackStack() }
                )
            }

            // ── TASKS ──
            composable(ScreenRoutes.Tasks.route) {
                val tasksViewModel: TasksViewModel = hiltViewModel()
                TasksScreen(viewModel = tasksViewModel)
            }

            // ── MEMORY ──
            composable(ScreenRoutes.Memory.route) {
                val memoryViewModel: MemoryViewModel = hiltViewModel()
                MemoryScreen(viewModel = memoryViewModel)
            }

            // ── ACTIVITY ──
            composable(ScreenRoutes.Activity.route) {
                val activityViewModel: ActivityViewModel = hiltViewModel()
                ActivityScreen(viewModel = activityViewModel)
            }

            // ── SETTINGS ──
            composable(ScreenRoutes.Settings.route) {
                val authViewModel: AuthViewModel = hiltViewModel()
                SettingsScreen(
                    onSignOut = {
                        authViewModel.logout()
                        navController.navigate(ScreenRoutes.Login.route) {
                            popUpTo(0) { inclusive = true }
                        }
                    }
                )
            }
        }
    }
}
