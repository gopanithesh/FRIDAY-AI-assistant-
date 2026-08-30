package com.personal.assistant.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.assistant.domain.model.AssistantState
import com.personal.assistant.ui.theme.*
import com.personal.assistant.voice.SpeechState

@Composable
fun VoiceControlBar(
    assistantState: AssistantState,
    speechState: SpeechState,
    rmsLevel: Float,
    isSpeaking: Boolean,
    onMicClick: () -> Unit,
    onCancelClick: () -> Unit,
    onStopTtsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val isListening = speechState is SpeechState.Listening || speechState is SpeechState.Transcribing

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                val cornerLength = 20.dp.toPx()
                val strokeW = 2.dp.toPx()
                // Top-left
                drawLine(CyanDim, Offset(0f, cornerLength), Offset(0f, 0f), strokeW)
                drawLine(CyanDim, Offset(0f, 0f), Offset(cornerLength, 0f), strokeW)
                // Top-right
                drawLine(CyanDim, Offset(size.width - cornerLength, 0f), Offset(size.width, 0f), strokeW)
                drawLine(CyanDim, Offset(size.width, 0f), Offset(size.width, cornerLength), strokeW)
            },
        color = HudBackground,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        tonalElevation = 8.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            // Live Waveform Visualizer when listening
            AnimatedVisibility(
                visible = isListening,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    AudioWaveformVisualizer(
                        rmsLevel = rmsLevel,
                        isListening = isListening
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            speechState is SpeechState.Listening -> "LISTENING... SPEAK NOW"
                            speechState is SpeechState.Transcribing -> "TRANSCRIBING: \"${speechState.partialText}\""
                            isSpeaking -> "🔊 FRIDAY IS SPEAKING"
                            assistantState == AssistantState.THINKING -> "THINKING..."
                            assistantState == AssistantState.EXECUTING -> "EXECUTING CONFIRMED ACTION..."
                            assistantState == AssistantState.NEEDS_CONFIRMATION -> "REVIEW REQUIRED"
                            else -> "PUSH-TO-TALK OR TYPE YOUR PROMPT"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isListening) TextCyan else TextCyan
                    )
                    Text(
                        text = when {
                            isListening -> "TAP MIC OR STOP TO FINISH"
                            isSpeaking -> "TAP SPEAKER TO STOP SPEECH"
                            else -> "VOICE STATE: ${if (isSpeaking) "SPEAKING" else assistantState.name}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = TextCyan,
                        fontSize = 11.sp
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    // Cancel / Stop Listening button
                    if (isListening) {
                        IconButton(
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                onCancelClick()
                            },
                            modifier = Modifier
                                .size(40.dp)
                                .background(StatusRed, CircleShape)
                                .semantics { contentDescription = "Cancel voice recognition" }
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }

                    // Stop TTS button
                    if (isSpeaking && !isListening) {
                        IconButton(
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                onStopTtsClick()
                            },
                            modifier = Modifier
                                .size(40.dp)
                                .background(Color(0xFF334155), CircleShape)
                                .semantics { contentDescription = "Stop voice output" }
                        ) {
                            Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = CyanPrimary, modifier = Modifier.size(20.dp))
                        }
                    }

                    // Main Push-to-Talk Mic button (Supports instant barge-in)
                    FloatingActionButton(
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            onMicClick()
                        },
                        containerColor = when {
                            isListening -> StatusGreen
                            isSpeaking -> CyanPrimary
                            else -> CyanPrimary
                        },
                        contentColor = HudBackground,
                        shape = CircleShape,
                        modifier = Modifier
                            .size(52.dp)
                            .semantics { contentDescription = if (isListening) "Stop recording" else "Start recording" }
                    ) {
                        Icon(
                            imageVector = if (isListening) Icons.Default.Stop else Icons.Default.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }
}
