package com.personal.assistant.ui.screens.activity

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personal.assistant.data.repository.ActionRepository
import com.personal.assistant.domain.model.ActionProposal
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class ActivityViewModel @Inject constructor(
    private val actionRepository: ActionRepository
) : ViewModel() {

    val actionHistory: StateFlow<List<ActionProposal>> = actionRepository.getAllActionAudits().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )
}
