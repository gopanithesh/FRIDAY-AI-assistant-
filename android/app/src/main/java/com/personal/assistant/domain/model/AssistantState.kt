package com.personal.assistant.domain.model

enum class AssistantState {
    IDLE,
    LISTENING,
    TRANSCRIBING,
    THINKING,
    NEEDS_CONFIRMATION,
    EXECUTING,
    DONE,
    FAILED
}
