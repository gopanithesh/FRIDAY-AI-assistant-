package com.personal.assistant.ui.screens.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.assistant.ui.theme.*

@Composable
fun SettingsScreen(
    onSignOut: () -> Unit
) {
    var autoSpeakEnabled by remember { mutableStateOf(true) }
    var speechRate by remember { mutableFloatStateOf(1.0f) }
    var speechPitch by remember { mutableFloatStateOf(1.0f) }
    var proactiveAssistantEnabled by remember { mutableStateOf(true) }

    Scaffold(
        containerColor = HudBackground
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().scanLineOverlay()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "SYSTEM CONFIGURATION",
                    style = MaterialTheme.typography.headlineLarge,
                    color = TextPrimary
                )

                // Voice & Speech Engine Settings
                HudCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = CyanDim,
                    fillColor = HudCardFill
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "VOICE & SPEECH ENGINE (STAGE 3)", 
                            style = MaterialTheme.typography.labelLarge, 
                            color = CyanPrimary,
                            letterSpacing = 1.5.sp
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = "Auto-speak Responses", style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                                Text(text = "Read assistant responses aloud automatically", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                            Switch(
                                checked = autoSpeakEnabled, 
                                onCheckedChange = { autoSpeakEnabled = it },
                                colors = SwitchDefaults.colors(
                                    checkedTrackColor = CyanPrimary,
                                    uncheckedTrackColor = HudSurface
                                )
                            )
                        }

                        HorizontalDivider(color = CyanDim)

                        Column {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(text = "Speech Rate", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                Text(text = "${String.format("%.1f", speechRate)}x", style = MaterialTheme.typography.bodyMedium, color = CyanPrimary)
                            }
                            Slider(
                                value = speechRate,
                                onValueChange = { speechRate = it },
                                valueRange = 0.5f..2.0f,
                                steps = 5,
                                colors = SliderDefaults.colors(
                                    thumbColor = CyanPrimary, 
                                    activeTrackColor = CyanPrimary,
                                    inactiveTrackColor = CyanDim
                                )
                            )
                        }

                        Column {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(text = "Speech Pitch", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                Text(text = "${String.format("%.1f", speechPitch)}x", style = MaterialTheme.typography.bodyMedium, color = CyanPrimary)
                            }
                            Slider(
                                value = speechPitch,
                                onValueChange = { speechPitch = it },
                                valueRange = 0.5f..1.5f,
                                steps = 4,
                                colors = SliderDefaults.colors(
                                    thumbColor = CyanPrimary, 
                                    activeTrackColor = CyanPrimary,
                                    inactiveTrackColor = CyanDim
                                )
                            )
                        }
                    }
                }

                // Permissions Card
                HudCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = CyanDim,
                    fillColor = HudCardFill
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "SYSTEM PERMISSIONS", 
                            style = MaterialTheme.typography.labelLarge, 
                            color = CyanPrimary,
                            letterSpacing = 1.5.sp
                        )
                        Text(text = "• Microphone: Push-to-Talk (RECORD_AUDIO)", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        Text(text = "• Notifications & Alarms: Reminders (POST_NOTIFICATIONS)", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        Text(text = "• Calendar & Contacts: Contextual Prompting", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    }
                }

                // Proactive Suggestions
                HudCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = CyanDim,
                    fillColor = HudCardFill
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = "Proactive Suggestions", style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                                Text(text = "Allow contextual suggestions based on schedule", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                            Switch(
                                checked = proactiveAssistantEnabled, 
                                onCheckedChange = { proactiveAssistantEnabled = it },
                                colors = SwitchDefaults.colors(
                                    checkedTrackColor = CyanPrimary,
                                    uncheckedTrackColor = HudSurface
                                )
                            )
                        }
                    }
                }

                // Data Export & Deletion
                HudCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = CyanDim,
                    fillColor = HudCardFill
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "DATA & PRIVACY CONTROLS", 
                            style = MaterialTheme.typography.labelLarge, 
                            color = CyanPrimary,
                            letterSpacing = 1.5.sp
                        )
                        OutlinedButton(
                            onClick = { /* Export */ },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(4.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CyanPrimary),
                            border = androidx.compose.foundation.BorderStroke(1.dp, CyanPrimary)
                        ) {
                            Text("EXPORT ALL PERSONAL DATA (JSON)")
                        }
                        OutlinedButton(
                            onClick = { /* Delete account */ },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(4.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusRed),
                            border = androidx.compose.foundation.BorderStroke(1.dp, StatusRed)
                        ) {
                            Text("DELETE ACCOUNT & LOCAL DATABASE")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                OutlinedButton(
                    onClick = onSignOut,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(4.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CyanPrimary),
                    border = androidx.compose.foundation.BorderStroke(1.dp, CyanDim)
                ) {
                    Text("SYSTEM LOGOUT")
                }
            }
        }
    }
}
