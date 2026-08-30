package com.personal.assistant.ui.screens.conversation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.assistant.domain.model.AssistantState
import com.personal.assistant.domain.model.ChatMessage
import com.personal.assistant.domain.model.MessageRole
import com.personal.assistant.domain.model.MessageStatus
import com.personal.assistant.permission.AppPermission
import com.personal.assistant.permission.PermissionRequiredButton
import com.personal.assistant.ui.components.ActionProposalCard
import com.personal.assistant.ui.components.HudOrb
import com.personal.assistant.ui.components.MarkdownText
import com.personal.assistant.ui.components.OrbState
import com.personal.assistant.ui.components.VoiceControlBar
import com.personal.assistant.ui.theme.*
import com.personal.assistant.voice.SpeechState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationScreen(
    viewModel: ChatViewModel,
    initialConversationId: String? = null,
    onNavigateToActionReview: () -> Unit = {}
) {
    val messages by viewModel.messages.collectAsState()
    val assistantState by viewModel.assistantState.collectAsState()
    val speechState by viewModel.speechState.collectAsState()
    val rmsLevel by viewModel.rmsLevel.collectAsState()
    val isSpeaking by viewModel.isSpeaking.collectAsState()
    val inputText by viewModel.inputText.collectAsState()
    val conversations by viewModel.conversations.collectAsState()
    val currentConvId by viewModel.conversationId.collectAsState()

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val context = LocalContext.current

    var selectedMessageForMenu by remember { mutableStateOf<ChatMessage?>(null) }
    var showMessageMenu by remember { mutableStateOf(false) }

    // Restore initial conversation if passed
    LaunchedEffect(initialConversationId) {
        if (!initialConversationId.isNullOrBlank()) {
            viewModel.restoreConversation(initialConversationId)
        }
    }

    // Auto-scroll to bottom when new tokens or messages arrive
    LaunchedEffect(messages.size, messages.lastOrNull()?.content?.length) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    val orbState = when {
        isSpeaking -> OrbState.SPEAKING
        speechState is SpeechState.Listening -> OrbState.LISTENING
        assistantState == AssistantState.THINKING -> OrbState.THINKING
        assistantState == AssistantState.EXECUTING -> OrbState.EXECUTING
        else -> OrbState.IDLE
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = HudBackground,
                modifier = Modifier.width(300.dp)
            ) {
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "CONVERSATIONS",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = TextCyan
                    )
                    IconButton(
                        onClick = {
                            viewModel.startNewConversation()
                            scope.launch { drawerState.close() }
                        }
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "New Chat", tint = CyanPrimary)
                    }
                }
                HorizontalDivider(color = CyanDim, modifier = Modifier.padding(vertical = 8.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(conversations) { conv ->
                        val isSelected = conv.id == currentConvId
                        NavigationDrawerItem(
                            label = {
                                Text(
                                    text = conv.title,
                                    maxLines = 1,
                                    color = if (isSelected) CyanPrimary else TextPrimary
                                )
                            },
                            selected = isSelected,
                            onClick = {
                                viewModel.selectConversation(conv.id)
                                scope.launch { drawerState.close() }
                            },
                            badge = {
                                IconButton(
                                    onClick = { viewModel.deleteConversation(conv.id) },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Delete conversation",
                                        tint = StatusRed,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            },
                            colors = NavigationDrawerItemDefaults.colors(
                                selectedContainerColor = HudCardFill,
                                unselectedContainerColor = Color.Transparent
                            ),
                            modifier = if (isSelected) {
                                Modifier.background(
                                    color = HudCardFill,
                                    shape = RoundedCornerShape(100.dp) // Default shape for NavigationDrawerItem
                                ).padding(0.dp)
                            } else Modifier
                        )
                    }
                }
            }
        }
    ) {
        Scaffold(
            containerColor = HudBackground,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "FRIDAY",
                                style = MaterialTheme.typography.displayMedium,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 3.sp,
                                color = TextPrimary
                            )
                            Text(
                                text = when {
                                    isSpeaking -> "Speaking response..."
                                    speechState is SpeechState.Listening -> "Listening..."
                                    speechState is SpeechState.Transcribing -> "Transcribing speech..."
                                    assistantState == AssistantState.THINKING -> "Thinking..."
                                    assistantState == AssistantState.EXECUTING -> "Executing action..."
                                    assistantState == AssistantState.NEEDS_CONFIRMATION -> "Action review required"
                                    assistantState == AssistantState.FAILED -> "Action failed"
                                    else -> "Online • Ready"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = when {
                                    isSpeaking || speechState is SpeechState.Listening -> TextCyan
                                    assistantState == AssistantState.THINKING -> TextCyan
                                    assistantState == AssistantState.FAILED -> StatusRed
                                    else -> TextSecondary
                                }
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "History", tint = CyanPrimary)
                        }
                    },
                    actions = {
                        HudOrb(
                            modifier = Modifier.padding(end = 12.dp),
                            size = 32.dp,
                            state = orbState
                        )
                        IconButton(onClick = { viewModel.startNewConversation() }) {
                            Icon(Icons.Default.AddComment, contentDescription = "New Chat", tint = CyanPrimary)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = HudBackground)
                )
            },
            bottomBar = {
                PermissionRequiredButton(
                    permission = AppPermission.MICROPHONE,
                    onGranted = { viewModel.toggleVoiceInput() }
                ) { onMicClick ->
                    VoiceControlBar(
                        assistantState = assistantState,
                        speechState = speechState,
                        rmsLevel = rmsLevel,
                        isSpeaking = isSpeaking,
                        onMicClick = onMicClick,
                        onCancelClick = { viewModel.voiceRecognizer.stopListening() },
                        onStopTtsClick = { viewModel.stopTts() }
                    )
                }
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                // Chat Message List
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(messages) { msg ->
                        MessageItem(
                            message = msg,
                            onLongClick = {
                                selectedMessageForMenu = msg
                                showMessageMenu = true
                            },
                            onConfirmProposal = { viewModel.confirmAction(it) },
                            onEditProposal = { /* Edit proposal */ },
                            onCancelProposal = { viewModel.cancelAction(it) }
                        )
                    }
                }

                // Error Retry Banner
                AnimatedVisibility(
                    visible = assistantState == AssistantState.FAILED,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = StatusRed.copy(alpha = 0.15f)),
                        border = BorderStroke(1.dp, StatusRed),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = Color.White)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Failed to reach assistant", color = Color.White, fontSize = 13.sp)
                            }
                            TextButton(onClick = { viewModel.retryLastMessage() }) {
                                Text("RETRY", color = CyanPrimary, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Prompt Input Box
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { viewModel.onInputTextChanged(it) },
                        placeholder = { Text("How can I help you, sir?", color = TextSecondary) },
                        modifier = Modifier.weight(1f),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = HudCardFill,
                            unfocusedContainerColor = HudCardFill,
                            focusedBorderColor = CyanPrimary,
                            unfocusedBorderColor = CyanDim,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        shape = RoundedCornerShape(24.dp)
                    )

                    IconButton(
                        onClick = {
                            if (inputText.isNotBlank()) {
                                viewModel.sendMessage(inputText)
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .background(CyanPrimary, shape = CircleShape)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = HudBackground)
                    }
                }
            }
        }
    }

    // Message Actions Bottom Sheet / Dialog
    if (showMessageMenu && selectedMessageForMenu != null) {
        val targetMsg = selectedMessageForMenu!!
        AlertDialog(
            onDismissRequest = { showMessageMenu = false },
            containerColor = HudBackground,
            title = { Text("MESSAGE OPTIONS", color = TextCyan) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Copy
                    TextButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("FRIDAY Message", targetMsg.content))
                            Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                            showMessageMenu = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, tint = CyanPrimary)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("Copy Text", color = TextPrimary)
                        }
                    }

                    // Share
                    TextButton(
                        onClick = {
                            val sendIntent = Intent().apply {
                                action = Intent.ACTION_SEND
                                putExtra(Intent.EXTRA_TEXT, targetMsg.content)
                                type = "text/plain"
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "Share Message"))
                            showMessageMenu = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Share, contentDescription = null, tint = CyanPrimary)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("Share Message", color = TextPrimary)
                        }
                    }

                    // Edit (for User messages)
                    if (targetMsg.role == MessageRole.USER) {
                        TextButton(
                            onClick = {
                                viewModel.editMessage(targetMsg)
                                showMessageMenu = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Edit, contentDescription = null, tint = CyanPrimary)
                                Spacer(modifier = Modifier.width(12.dp))
                                Text("Edit Prompt", color = TextPrimary)
                            }
                        }
                    }

                    // Retry (if failed)
                    if (targetMsg.status == MessageStatus.FAILED) {
                        TextButton(
                            onClick = {
                                viewModel.retryLastMessage()
                                showMessageMenu = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Refresh, contentDescription = null, tint = CyanPrimary)
                                Spacer(modifier = Modifier.width(12.dp))
                                Text("Retry", color = TextPrimary)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMessageMenu = false }) {
                    Text("Close", color = TextSecondary)
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessageItem(
    message: ChatMessage,
    onLongClick: () -> Unit,
    onConfirmProposal: (com.personal.assistant.domain.model.ActionProposal) -> Unit,
    onEditProposal: (com.personal.assistant.domain.model.ActionProposal) -> Unit,
    onCancelProposal: (com.personal.assistant.domain.model.ActionProposal) -> Unit
) {
    val isUser = message.role == MessageRole.USER
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        if (isUser) {
            Surface(
                shape = RoundedCornerShape(
                    topStart = 16.dp,
                    topEnd = 16.dp,
                    bottomStart = 16.dp,
                    bottomEnd = 4.dp
                ),
                color = HudCardFillLight,
                border = BorderStroke(1.dp, CyanDim),
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .combinedClickable(
                        onClick = {},
                        onLongClick = onLongClick
                    )
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    if (message.content.isNotBlank()) {
                        Text(
                            text = message.content,
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextPrimary
                        )
                    }
                }
            }
        } else {
            HudCard(
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .combinedClickable(
                        onClick = {},
                        onLongClick = onLongClick
                    ),
                fillColor = HudCardFill
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 8.dp)
                    ) {
                        HudOrb(modifier = Modifier, size = 24.dp, state = OrbState.IDLE)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "FRIDAY",
                            style = MaterialTheme.typography.labelMedium,
                            color = CyanPrimary
                        )
                    }

                    if (message.content.isNotBlank()) {
                        MarkdownText(
                            markdown = message.content,
                            textColor = TextPrimary
                        )
                    }

                    // Proposal Card
                    message.actionProposal?.let { proposal ->
                        Spacer(modifier = Modifier.height(8.dp))
                        ActionProposalCard(
                            proposal = proposal,
                            onConfirm = onConfirmProposal,
                            onEdit = onEditProposal,
                            onCancel = onCancelProposal
                        )
                    }
                }
            }
        }
    }
}
