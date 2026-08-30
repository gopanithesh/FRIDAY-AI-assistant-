package com.personal.assistant.ui.screens.memory

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.personal.assistant.domain.model.MemoryItem
import com.personal.assistant.ui.theme.*

@Composable
fun MemoryScreen(
    viewModel: MemoryViewModel
) {
    val memories by viewModel.memories.collectAsState()
    val isPaused by viewModel.isMemoryPaused.collectAsState()
    var showDialog by remember { mutableStateOf(false) }
    var newFact by remember { mutableStateOf("") }

    Scaffold(
        containerColor = HudBackground,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showDialog = true },
                containerColor = CyanPrimary,
                contentColor = HudBackground
            ) {
                Icon(Icons.Default.Add, contentDescription = "Save Memory")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "MEMORY BANK",
                    style = MaterialTheme.typography.headlineLarge,
                    color = TextPrimary
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text = if (isPaused) "Paused" else "Active", color = TextSecondary)
                    Switch(
                        checked = isPaused,
                        onCheckedChange = { viewModel.toggleMemoryPause() },
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = CyanPrimary
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (memories.isEmpty()) {
                Text(
                    text = "No saved memories. Tell the assistant: 'Remember that I prefer Python'.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextSecondary
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(memories) { mem ->
                        MemoryRow(
                            memory = mem,
                            onDelete = { viewModel.deleteMemory(mem.id) }
                        )
                    }
                }
            }
        }

        if (showDialog) {
            AlertDialog(
                containerColor = HudBackground,
                onDismissRequest = { showDialog = false },
                title = { Text("Save Memory Fact/Preference", color = TextCyan) },
                text = {
                    OutlinedTextField(
                        value = newFact,
                        onValueChange = { newFact = it },
                        label = { Text("Memory Value") }
                    )
                },
                confirmButton = {
                    Button(onClick = {
                        if (newFact.isNotBlank()) {
                            viewModel.addMemory(newFact)
                            newFact = ""
                            showDialog = false
                        }
                    }) {
                        Text("Save")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDialog = false }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}

@Composable
fun MemoryRow(
    memory: MemoryItem,
    onDelete: () -> Unit
) {
    HudCard(
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = memory.value, style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        modifier = Modifier
                            .background(CyanSubtle, RoundedCornerShape(4.dp))
                            .border(1.dp, CyanDim, RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(text = "Type: ${memory.type.name}", style = MaterialTheme.typography.bodySmall, color = TextCyan)
                    }
                    Box(
                        modifier = Modifier
                            .background(CyanSubtle, RoundedCornerShape(4.dp))
                            .border(1.dp, CyanDim, RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(text = "Source: ${memory.source}", style = MaterialTheme.typography.bodySmall, color = TextCyan)
                    }
                }
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "Delete Memory", tint = StatusRed)
            }
        }
    }
}
