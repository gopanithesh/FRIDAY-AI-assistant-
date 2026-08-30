package com.personal.assistant.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.*
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.personal.assistant.MainActivity
import com.personal.assistant.ui.theme.AccentBlue
import com.personal.assistant.ui.theme.CardBackground
import com.personal.assistant.ui.theme.TextPrimary
import com.personal.assistant.ui.theme.TextSecondary
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * TodayWidget — displays today's pending tasks sourced from the WorkManager
 * widget data updater which writes to Glance Preferences on each sync.
 */
class TodayWidget : GlanceAppWidget() {

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            TodayWidgetContent(context)
        }
    }

    @Composable
    private fun TodayWidgetContent(context: Context) {
        val prefs = currentState<androidx.datastore.preferences.core.Preferences>()
        val taskJson = prefs[WIDGET_TASKS_KEY] ?: ""
        val tasks = parseTaskTitles(taskJson)
        val today = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, MMM d"))

        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(CardBackground)
        ) {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                // Header
                Text(
                    text = "Today · $today",
                    style = TextStyle(
                        color = ColorProvider(TextSecondary),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                )
                Spacer(modifier = GlanceModifier.height(6.dp))
                Text(
                    text = "My Tasks",
                    style = TextStyle(
                        color = ColorProvider(TextPrimary),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
                Spacer(modifier = GlanceModifier.height(8.dp))

                if (tasks.isEmpty()) {
                    Text(
                        text = "No tasks for today 🎉",
                        style = TextStyle(
                            color = ColorProvider(TextSecondary),
                            fontSize = 12.sp
                        )
                    )
                } else {
                    tasks.take(4).forEach { title ->
                        Row(
                            modifier = GlanceModifier.padding(bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "·  $title",
                                style = TextStyle(
                                    color = ColorProvider(TextPrimary),
                                    fontSize = 12.sp
                                )
                            )
                        }
                    }
                    if (tasks.size > 4) {
                        Text(
                            text = "+${tasks.size - 4} more",
                            style = TextStyle(
                                color = ColorProvider(AccentBlue),
                                fontSize = 11.sp
                            )
                        )
                    }
                }
            }
        }
    }

    companion object {
        val WIDGET_TASKS_KEY = androidx.datastore.preferences.core.stringPreferencesKey("widget_tasks")

        /**
         * Parses a simple pipe-separated task titles string written by
         * [com.personal.assistant.data.worker.WidgetRefreshWorker].
         */
        fun parseTaskTitles(raw: String): List<String> {
            if (raw.isBlank()) return emptyList()
            return raw.split("|").filter { it.isNotBlank() }
        }
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}
