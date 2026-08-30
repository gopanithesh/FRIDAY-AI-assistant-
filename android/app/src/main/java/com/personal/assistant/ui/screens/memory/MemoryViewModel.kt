package com.personal.assistant.ui.screens.memory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personal.assistant.data.repository.MemoryRepository
import com.personal.assistant.domain.model.MemoryItem
import com.personal.assistant.domain.model.MemoryType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MemoryViewModel @Inject constructor(
    private val memoryRepository: MemoryRepository
) : ViewModel() {

    val memories: StateFlow<List<MemoryItem>> = memoryRepository.getAllMemories().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _isMemoryPaused = MutableStateFlow(false)
    val isMemoryPaused: StateFlow<Boolean> = _isMemoryPaused

    fun toggleMemoryPause() {
        _isMemoryPaused.value = !_isMemoryPaused.value
    }

    fun addMemory(value: String, type: MemoryType = MemoryType.PREFERENCE) {
        viewModelScope.launch {
            val memory = MemoryItem(
                type = type,
                value = value,
                source = "USER_EXPLICIT"
            )
            memoryRepository.saveMemory(memory)
        }
    }

    fun deleteMemory(memoryId: String) {
        viewModelScope.launch {
            memoryRepository.deleteMemory(memoryId)
        }
    }
}
