package com.personal.assistant.ui.screens.activity

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.personal.assistant.domain.model.ActionProposal
import com.personal.assistant.ui.theme.*

@Composable
fun ActivityScreen(
    viewModel: ActivityViewModel
) {
    val history by viewModel.actionHistory.collectAsState()

    Scaffold(
        containerColor = HudBackground
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().scanLineOverlay()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp)
            ) {
                Text(
                    text = "ACTIVITY LOG",
                    style = MaterialTheme.typography.headlineLarge,
                    color = CyanPrimary
                )
                Spacer(modifier = Modifier.height(16.dp))

                if (history.isEmpty()) {
                    Text(
                        text = "No recorded assistant actions yet.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextSecondary
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(history) { action ->
                            HudCard(
                                modifier = Modifier.fillMaxWidth(),
                                borderColor = CyanDim,
                                fillColor = HudCardFill
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)
                                ) {
                                    // 4dp left border timeline effect
                                    Box(
                                        modifier = Modifier
                                            .width(4.dp)
                                            .fillMaxHeight()
                                            .background(CyanPrimary)
                                    )
                                    
                                    Column(
                                        modifier = Modifier
                                            .padding(12.dp)
                                            .weight(1f)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(text = action.title, style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                                            val statusColor = when (action.status.name) {
                                                "SUCCESS" -> StatusGreen
                                                "PENDING" -> StatusAmber
                                                "FAILED" -> StatusRed
                                                else -> TextSecondary
                                            }
                                            Text(text = action.status.name, style = MaterialTheme.typography.bodyMedium, color = statusColor)
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(text = action.summary, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
