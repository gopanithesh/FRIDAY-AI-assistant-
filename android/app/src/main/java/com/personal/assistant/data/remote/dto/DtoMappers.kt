package com.personal.assistant.data.remote.dto

import com.personal.assistant.domain.model.*

// ---------------------- Conversation & Message ----------------------

fun ConversationResponseDto.toDomain(): ConversationThread = ConversationThread(
    id = id,
    title = title,
    createdAt = System.currentTimeMillis(),
    updatedAt = System.currentTimeMillis()
)

fun MessageResponseDto.toDomain(): ChatMessage = ChatMessage(
    id = id,
    conversationId = conversationId,
    role = try { MessageRole.valueOf(role.uppercase()) } catch (e: Exception) { MessageRole.USER },
    content = content,
    status = try { MessageStatus.valueOf(status.uppercase()) } catch (e: Exception) { MessageStatus.COMPLETED },
    timestamp = System.currentTimeMillis()
)

// ---------------------- Task ----------------------

fun TaskResponseDto.toDomain(): TaskItem = TaskItem(
    id = id,
    title = title,
    notes = notes,
    dueAt = dueAt,
    status = try { TaskStatus.valueOf(status) } catch (e: Exception) { TaskStatus.PENDING },
    isSynced = isSynced,
    createdAt = System.currentTimeMillis()
)

fun TaskItem.toDto(): TaskRequestDto = TaskRequestDto(
    title = title,
    notes = notes
)

// ---------------------- Memory ----------------------

fun MemoryResponseDto.toDomain(): MemoryItem = MemoryItem(
    id = id,
    type = try { MemoryType.valueOf(type) } catch (e: Exception) { MemoryType.FACT },
    value = value,
    source = source,
    savedAt = System.currentTimeMillis()
)

fun MemoryItem.toDto(): MemoryRequestDto = MemoryRequestDto(
    type = type.name,
    value = value,
    source = source
)

// ---------------------- User ----------------------

fun UserProfileDto.toDomain(): UserProfile = UserProfile(
    id = id,
    email = email,
    phoneNumber = phoneNumber,
    displayName = displayName,
    locale = locale,
    timezone = timezone
)
