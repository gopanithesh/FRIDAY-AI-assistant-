package com.personal.assistant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.navigation.compose.rememberNavController
import com.personal.assistant.data.repository.AuthRepository
import com.personal.assistant.ui.navigation.AppNavGraph
import com.personal.assistant.ui.theme.HudBackground
import com.personal.assistant.ui.theme.PersonalAIAssistantTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var authRepository: AuthRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PersonalAIAssistantTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = HudBackground
                ) {
                    val navController = rememberNavController()
                    AppNavGraph(
                        navController = navController,
                        isAuthenticated = authRepository.isAuthenticated()
                    )
                }
            }
        }
    }
}
