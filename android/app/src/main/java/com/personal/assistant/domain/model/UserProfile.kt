package com.personal.assistant.domain.model

data class UserProfile(
    val id: String,
    val email: String? = null,
    val phoneNumber: String? = null,
    val displayName: String? = null,
    val locale: String = "en-US",
    val timezone: String = "UTC"
)
