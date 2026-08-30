package com.personal.assistant.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartService
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.personal.assistant.MainActivity
import com.personal.assistant.ui.theme.AccentBlue
import com.personal.assistant.ui.theme.AccentTeal
import com.personal.assistant.ui.theme.CardBackground
import com.personal.assistant.ui.theme.TextPrimary
import com.personal.assistant.ui.theme.TextSecondary

/**
 * QuickCaptureWidget — a one-tap launcher that opens the Conversation screen
 * in the main app for voice or text capture.
 *
 * Does NOT display static/hardcoded content — it launches the real capture flow.
 */
class QuickCaptureWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            QuickCaptureWidgetContent(context)
        }
    }

    @Composable
    private fun QuickCaptureWidgetContent(context: Context) {
        // Tapping anywhere on the widget opens the main app on the conversation screen.
        val openAppAction = actionStartActivity<MainActivity>()

        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(CardBackground)
                .clickable(openAppAction),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "🎤",
                    style = TextStyle(fontSize = 28.sp)
                )
                Spacer(modifier = GlanceModifier.height(4.dp))
                Text(
                    text = "Quick Capture",
                    style = TextStyle(
                        color = ColorProvider(TextPrimary),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
                Spacer(modifier = GlanceModifier.height(2.dp))
                Text(
                    text = "Tap to speak or type",
                    style = TextStyle(
                        color = ColorProvider(TextSecondary),
                        fontSize = 10.sp
                    )
                )
            }
        }
    }
}

class QuickCaptureWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickCaptureWidget()
}
