package com.personal.assistant.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personal.assistant.action.calendar.CalendarEventItem
import com.personal.assistant.action.calendar.CalendarManager
import com.personal.assistant.data.repository.TaskRepository
import com.personal.assistant.data.repository.TokenUsageRepository
import com.personal.assistant.data.repository.TokenUsageState
import com.personal.assistant.domain.model.TaskItem
import com.personal.assistant.domain.model.TaskStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.Calendar
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val calendarManager: CalendarManager,
    private val taskRepository: TaskRepository,
    private val tokenUsageRepository: TokenUsageRepository
) : ViewModel() {

    private val _todayEvents = MutableStateFlow<List<CalendarEventItem>>(emptyList())
    val todayEvents: StateFlow<List<CalendarEventItem>> = _todayEvents.asStateFlow()

    private val _isLoadingCalendar = MutableStateFlow(false)
    val isLoadingCalendar: StateFlow<Boolean> = _isLoadingCalendar.asStateFlow()

    val upcomingTasks: StateFlow<List<TaskItem>> = taskRepository.getAllTasks()
        .map { tasks ->
            tasks.filter { it.status != TaskStatus.COMPLETED }
                .take(10)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val tokenUsage: StateFlow<TokenUsageState> = tokenUsageRepository.usageState

    init {
        loadTodayEvents()
    }

    fun refreshData() {
        loadTodayEvents()
    }

    fun loadTodayEvents() {
        viewModelScope.launch(Dispatchers.IO) {
            _isLoadingCalendar.value = true
            try {
                if (calendarManager.hasCalendarPermissions()) {
                    val cal = Calendar.getInstance()
                    cal.set(Calendar.HOUR_OF_DAY, 0)
                    cal.set(Calendar.MINUTE, 0)
                    cal.set(Calendar.SECOND, 0)
                    cal.set(Calendar.MILLISECOND, 0)
                    val startOfDay = cal.timeInMillis

                    cal.add(Calendar.DAY_OF_MONTH, 1)
                    val endOfDay = cal.timeInMillis

                    val events = calendarManager.getUpcomingEvents(startOfDay, endOfDay)
                    _todayEvents.value = events
                } else {
                    _todayEvents.value = emptyList()
                }
            } catch (e: Exception) {
                _todayEvents.value = emptyList()
            } finally {
                _isLoadingCalendar.value = false
            }
        }
    }

    fun toggleTaskCompletion(task: TaskItem) {
        viewModelScope.launch {
            val newStatus = if (task.status == TaskStatus.COMPLETED) TaskStatus.PENDING else TaskStatus.COMPLETED
            taskRepository.updateTaskStatus(task.id, newStatus)
        }
    }
}
