package com.personal.assistant.ui.navigation

sealed class ScreenRoutes(val route: String) {

    // ---- Auth flow ----
    object Login : ScreenRoutes("login")
    object Register : ScreenRoutes("register")

    // ---- Main flow ----
    object Onboarding : ScreenRoutes("onboarding")
    object Home : ScreenRoutes("home")

    object Conversation : ScreenRoutes("conversation?conversationId={conversationId}") {
        const val ARG_CONVERSATION_ID = "conversationId"

        fun createRoute(conversationId: String): String =
            "conversation?conversationId=$conversationId"

        fun newConversation(): String = "conversation?conversationId="
    }

    object ActionReview : ScreenRoutes("action_review")
    object Tasks : ScreenRoutes("tasks")
    object Memory : ScreenRoutes("memory")
    object Activity : ScreenRoutes("activity")
    object Settings : ScreenRoutes("settings")
}
