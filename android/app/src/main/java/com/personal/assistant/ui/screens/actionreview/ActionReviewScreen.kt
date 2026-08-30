package com.personal.assistant.ui.screens.actionreview

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.personal.assistant.ui.components.ActionProposalCard
import com.personal.assistant.ui.screens.conversation.ChatViewModel
import com.personal.assistant.ui.theme.PrimaryDark
import com.personal.assistant.ui.theme.TextPrimary

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowBack

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionReviewScreen(
    chatViewModel: ChatViewModel,
    onBack: () -> Unit = {}
) {
    val messages by chatViewModel.messages.collectAsState()
    val proposals = messages.mapNotNull { it.actionProposal }

    Scaffold(
        containerColor = PrimaryDark,
        topBar = {
            TopAppBar(
                title = { Text("Action Review Queue", color = TextPrimary) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PrimaryDark)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {


            if (proposals.isEmpty()) {
                Text(
                    text = "No pending actions requiring review.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextPrimary
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(proposals) { proposal ->
                        ActionProposalCard(
                            proposal = proposal,
                            onConfirm = { chatViewModel.confirmAction(it) },
                            onEdit = {},
                            onCancel = { chatViewModel.cancelAction(it) }
                        )
                    }
                }
            }
        }
    }
}
