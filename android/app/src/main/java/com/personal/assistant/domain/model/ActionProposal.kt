package com.personal.assistant.domain.model

enum class ActionType {
    CREATE_REMINDER, CREATE_EVENT, LOOKUP_CONTACT, MAKE_CALL, OPEN_APP, SEND_WHATSAPP, SEND_SMS, SEND_EMAIL, SEND_MESSAGE, DELETE_ITEM, SAVE_MEMORY, DELETE_MEMORY, CLARIFICATION_REQUIRED
}

enum class ActionStatus {
    PROPOSED, CONFIRMED, APPROVED, EXECUTING, EXECUTED, SUCCESS, FAILED, CANCELLED, DUPLICATE
}

/**
 * Immutable data class. All fields use val.
 * Use .copy() to create modified versions.
 */
data class ActionProposal(
    val actionId: String,
    val actionType: String,
    val title: String,
    val summary: String,
    val requiresConfirmation: Boolean = true,
    val payload: Map<String, Any?>,
    val accountOrTarget: String,
    val sideEffects: List<String>,
    val status: ActionStatus = ActionStatus.PROPOSED,
    val resultSummary: String? = null
)
