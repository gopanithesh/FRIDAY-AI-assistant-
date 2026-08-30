package com.personal.assistant.ui.screens.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.personal.assistant.action.calendar.CalendarEventItem
import com.personal.assistant.domain.model.TaskItem
import com.personal.assistant.domain.model.TaskStatus
import com.personal.assistant.ui.components.HudOrb
import com.personal.assistant.ui.components.OrbState
import com.personal.assistant.ui.theme.*
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onNavigateToChat: (String) -> Unit,
    onNavigateToTasks: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    var currentTime by remember { mutableStateOf(Date()) }
    var inputText by remember { mutableStateOf("") }

    val todayEvents by viewModel.todayEvents.collectAsState()
    val upcomingTasks by viewModel.upcomingTasks.collectAsState()
    val tokenUsage by viewModel.tokenUsage.collectAsState()
    val isLoadingCalendar by viewModel.isLoadingCalendar.collectAsState()

    // Clock update interval (60s) for header time display
    LaunchedEffect(Unit) {
        while (true) {
            currentTime = Date()
            delay(60000)
        }
    }

    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val dateFormat = remember { SimpleDateFormat("EEE, dd MMM", Locale.getDefault()) }
    val eventTimeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    Scaffold(
        containerColor = HudBackground
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Spacer(modifier = Modifier.height(8.dp))
                // 1. Header Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "FRIDAY",
                            style = MaterialTheme.typography.displayLarge.copy(
                                fontWeight = FontWeight.Bold,
                                color = CyanPrimary,
                                fontSize = 40.sp
                            )
                        )
                        Text(
                            text = "AI ASSISTANT",
                            style = MaterialTheme.typography.labelMedium.copy(
                                color = CyanPrimary,
                                letterSpacing = 2.sp
                            )
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = timeFormat.format(currentTime),
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                            )
                            Text(
                                text = dateFormat.format(currentTime).uppercase(Locale.getDefault()),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = CyanDim
                                )
                            )
                        }
                    }
                }
            }

            item {
                // 2. HUD Orb
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    HudOrb(
                        modifier = Modifier.size(180.dp),
                        size = 180.dp,
                        state = OrbState.IDLE
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "ONLINE",
                        style = MaterialTheme.typography.labelLarge.copy(
                            color = CyanPrimary,
                            letterSpacing = 4.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            }

            item {
                // 3. Voice / Text Input Bar
                HudCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = "Mic",
                            tint = CyanPrimary,
                            modifier = Modifier
                                .size(24.dp)
                                .clickable { onNavigateToChat("") }
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        
                        Box(modifier = Modifier.weight(1f)) {
                            if (inputText.isEmpty()) {
                                Text(
                                    text = "How can I help you, sir?",
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        color = TextSecondary
                                    )
                                )
                            }
                            BasicTextField(
                                value = inputText,
                                onValueChange = { inputText = it },
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = TextPrimary
                                ),
                                cursorBrush = SolidColor(CyanPrimary),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        
                        Spacer(modifier = Modifier.width(12.dp))
                        IconButton(
                            onClick = {
                                if (inputText.isNotBlank()) {
                                    onNavigateToChat(inputText)
                                    inputText = ""
                                }
                            },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send",
                                tint = CyanPrimary
                            )
                        }
                    }
                }
            }

            item {
                // 4. TODAY'S SCHEDULE (Live Android Calendar Contract Integration)
                HudCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.CalendarToday,
                                    contentDescription = null,
                                    tint = CyanPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "TODAY'S SCHEDULE",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        color = CyanPrimary,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.sp
                                    )
                                )
                            }
                            if (isLoadingCalendar) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = CyanPrimary
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        
                        if (todayEvents.isEmpty()) {
                            Text(
                                text = "No events scheduled for today.",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = TextSecondary
                                ),
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        } else {
                            todayEvents.take(5).forEach { event ->
                                LiveScheduleRow(
                                    time = eventTimeFormat.format(Date(event.startMillis)),
                                    title = event.title,
                                    location = event.location
                                )
                            }
                        }
                        
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "OPEN CALENDAR >",
                            style = MaterialTheme.typography.labelMedium.copy(
                                color = CyanPrimary,
                                fontWeight = FontWeight.Bold
                            ),
                            modifier = Modifier
                                .align(Alignment.End)
                                .clickable { onNavigateToChat("Open calendar") }
                                .padding(4.dp)
                        )
                    }
                }
            }

            item {
                // 5. UPCOMING TASKS (Live Room TaskRepository Integration)
                HudCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Checklist,
                                contentDescription = null,
                                tint = CyanPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "UPCOMING TASKS",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    color = CyanPrimary,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp
                                )
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        
                        if (upcomingTasks.isEmpty()) {
                            Text(
                                text = "No upcoming tasks.",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = TextSecondary
                                ),
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        } else {
                            upcomingTasks.take(5).forEach { task ->
                                LiveTaskRow(
                                    task = task,
                                    onToggle = { viewModel.toggleTaskCompletion(task) }
                                )
                            }
                        }
                        
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "VIEW ALL >",
                            style = MaterialTheme.typography.labelMedium.copy(
                                color = CyanPrimary,
                                fontWeight = FontWeight.Bold
                            ),
                            modifier = Modifier
                                .align(Alignment.End)
                                .clickable { onNavigateToTasks() }
                                .padding(4.dp)
                        )
                    }
                }
            }

            item {
                // 6. Quick Action Buttons
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    item {
                        QuickActionButton(
                            icon = Icons.Default.Mic,
                            label = "Voice",
                            onClick = { onNavigateToChat("Listen to me") }
                        )
                    }
                    item {
                        QuickActionButton(
                            icon = Icons.Default.CalendarMonth,
                            label = "Calendar",
                            onClick = { onNavigateToChat("Open calendar") }
                        )
                    }
                    item {
                        QuickActionButton(
                            icon = Icons.Default.TaskAlt,
                            label = "Tasks",
                            onClick = { onNavigateToTasks() }
                        )
                    }
                    item {
                        QuickActionButton(
                            icon = Icons.Default.Psychology,
                            label = "Memories",
                            onClick = { onNavigateToChat("What do you remember about me?") }
                        )
                    }
                }
            }

            item {
                // 7. REAL LLM USAGE & METRICS (Replaced System Status)
                HudCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Memory,
                                contentDescription = null,
                                tint = CyanPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "LLM USAGE & METRICS",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    color = CyanPrimary,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp
                                )
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            UsageMetricBlock("SESSION TOKENS", "")
                            UsageMetricBlock("PROMPT", "")
                            UsageMetricBlock("COMPLETION", "")
                            UsageMetricBlock("REQUESTS", "")
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = CyanDim.copy(alpha = 0.3f), thickness = 1.dp)
                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "MODEL: ",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = CyanBright
                                )
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = tokenUsage.quotaStatus,
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = TextMuted,
                                fontSize = 10.sp
                            )
                        )
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun UsageMetricBlock(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                color = CyanDim,
                fontSize = 9.sp,
                letterSpacing = 0.5.sp
            )
        )
    }
}

@Composable
private fun LiveScheduleRow(time: String, title: String, location: String?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = time,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Bold,
                color = CyanPrimary
            ),
            modifier = Modifier.width(60.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = TextPrimary
                ),
                maxLines = 1
            )
            if (!location.isNullOrBlank()) {
                Text(
                    text = location,
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = TextSecondary
                    ),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun LiveTaskRow(task: TaskItem, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle() }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (task.status == TaskStatus.COMPLETED) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (task.status == TaskStatus.COMPLETED) StatusGreen else CyanDim,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = task.title,
            style = MaterialTheme.typography.bodyMedium.copy(
                color = if (task.status == TaskStatus.COMPLETED) TextMuted else TextPrimary
            ),
            modifier = Modifier.weight(1f),
            maxLines = 1
        )
    }
}

@Composable
private fun QuickActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    HudCard(
        modifier = Modifier.clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = CyanPrimary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label.uppercase(Locale.getDefault()),
                style = MaterialTheme.typography.labelMedium.copy(
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp
                )
            )
        }
    }
}
