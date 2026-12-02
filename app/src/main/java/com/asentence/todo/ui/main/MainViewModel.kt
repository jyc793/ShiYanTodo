package com.asentence.todo.ui.main

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.asentence.todo.ASentenceApplication
import com.asentence.todo.data.local.CategoryEntity
import com.asentence.todo.data.local.TaskWithDetails
import com.asentence.todo.data.model.TaskCompletionOutcome
import com.asentence.todo.data.prefs.AppSettings
import com.asentence.todo.data.repository.TaskSaveRequest
import com.asentence.todo.domain.time.CountdownFormatter
import com.asentence.todo.system.HyperOsPermissionHelper
import com.asentence.todo.system.PermissionAuditState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

sealed interface MainUndoEvent {
    val message: String

    data class Completed(
        val outcome: TaskCompletionOutcome,
        override val message: String,
    ) : MainUndoEvent

    data class Deleted(
        val snapshot: TaskWithDetails,
        override val message: String,
    ) : MainUndoEvent
}

data class MainUiState(
    val activeTasks: List<TaskWithDetails> = emptyList(),
    val completedTasks: List<TaskWithDetails> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val selectedCategoryId: Long? = null,
    val settings: AppSettings = AppSettings(),
    val permissionAudit: PermissionAuditState? = null,
    val nowMillis: Long = System.currentTimeMillis(),
) {
    val filteredActiveTasks: List<TaskWithDetails>
        get() = if (selectedCategoryId == null) {
            activeTasks
        } else {
            activeTasks.filter { it.task.categoryId == selectedCategoryId }
        }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as ASentenceApplication
    private val container = app.container
    private val selectedCategoryId = MutableStateFlow<Long?>(null)
    private val permissionRefreshTrigger = MutableStateFlow(0)
    private val _undoEvents = Channel<MainUndoEvent>(Channel.BUFFERED)
    val undoEvents = _undoEvents.receiveAsFlow()

    private val activeTasksSharedFlow: Flow<List<TaskWithDetails>> =
        container.repository.observeActiveTasksSorted()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val tickerFlow = combine(
        activeTasksSharedFlow,
        permissionRefreshTrigger,
    ) { tasks, _ -> tasks }
        .flatMapLatest { tasks ->
            flow {
                while (true) {
                    val now = System.currentTimeMillis()
                    emit(now)
                    delay(CountdownFormatter.computeNextMainUiTickDelayMillis(tasks, now))
                }
            }
        }

    private data class HyperOsFlags(
        val autoStart: Boolean,
        val bgPopup: Boolean,
        val lockScreen: Boolean,
    )

    // Audit runs on Dispatchers.Default and only re-runs on permission refresh or HyperOS flag changes.
    private val permissionAuditFlow: Flow<PermissionAuditState> = combine(
        container.prefs.settingsFlow
            .map { HyperOsFlags(it.hyperOsAutoStartConfirmed, it.hyperOsBgPopupConfirmed, it.hyperOsLockScreenConfirmed) }
            .distinctUntilChanged(),
        permissionRefreshTrigger,
    ) { flags, _ ->
        HyperOsPermissionHelper.audit(
            context = app,
            autoStartConfirmed = flags.autoStart,
            bgPopupConfirmed = flags.bgPopup,
            lockScreenConfirmed = flags.lockScreen,
        )
    }.flowOn(Dispatchers.Default)

    val uiState: StateFlow<MainUiState> = combine(
        container.repository.observeActiveTasksSorted(),
        container.repository.observeCompletedTasks(),
        container.repository.observeCategories(),
        container.prefs.settingsFlow,
        selectedCategoryId,
        tickerFlow,
        permissionAuditFlow,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val active = values[0] as List<TaskWithDetails>
        @Suppress("UNCHECKED_CAST")
        val completed = values[1] as List<TaskWithDetails>
        @Suppress("UNCHECKED_CAST")
        val categories = values[2] as List<CategoryEntity>
        val settings = values[3] as AppSettings
        val selectedCat = values[4] as Long?
        val now = values[5] as Long
        val audit = values[6] as PermissionAuditState

        MainUiState(
            activeTasks = active,
            completedTasks = completed,
            categories = categories,
            selectedCategoryId = selectedCat,
            settings = settings,
            permissionAudit = audit,
            nowMillis = now,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = MainUiState(),
    )

    init {
        viewModelScope.launch {
            container.repository.ensureSeedCategories()
        }
    }

    fun selectCategory(categoryId: Long?) {
        selectedCategoryId.value = categoryId
    }

    fun refreshPermissions() {
        permissionRefreshTrigger.value += 1
        viewModelScope.launch {
            container.sideEffects.refreshSurfaces()
        }
    }

    fun saveTask(request: TaskSaveRequest, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            container.repository.saveTask(request)
            onSaved()
        }
    }

    fun saveTasksBatch(requests: List<TaskSaveRequest>, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            container.repository.saveTasksBatch(requests)
            onSaved()
        }
    }

    fun completeTask(taskId: Long) {
        viewModelScope.launch {
            val existing = container.repository.getTaskById(taskId)
            val outcome = container.repository.completeTask(taskId) ?: return@launch
            val shortTitle = existing?.task?.title?.take(14).orEmpty().ifBlank { "待办" }
            _undoEvents.trySend(MainUndoEvent.Completed(outcome, "已完成「$shortTitle」"))
        }
    }

    fun restoreTask(taskId: Long) {
        viewModelScope.launch {
            container.repository.restoreTask(taskId)
        }
    }

    fun deleteTask(taskId: Long) {
        viewModelScope.launch {
            val snapshot = container.repository.getTaskById(taskId)
            container.repository.deleteTask(taskId)
            if (snapshot != null) {
                val shortTitle = snapshot.task.title.take(14).ifBlank { "待办" }
                _undoEvents.trySend(MainUndoEvent.Deleted(snapshot, "已删除「$shortTitle」"))
            }
        }
    }

    fun undo(event: MainUndoEvent) {
        viewModelScope.launch {
            when (event) {
                is MainUndoEvent.Completed -> container.repository.undoCompleteTask(event.outcome)
                is MainUndoEvent.Deleted -> container.repository.restoreDeletedSnapshot(event.snapshot)
            }
        }
    }

    fun snoozeTask(taskId: Long, delayMinutes: Int) {
        viewModelScope.launch {
            container.repository.snoozeTask(taskId, delayMinutes)
        }
    }

    fun snoozeToTomorrowMorning(taskId: Long) {
        viewModelScope.launch {
            val zone = ZoneId.systemDefault()
            val now = System.currentTimeMillis()
            val tomorrowMorningMillis = LocalDateTime.of(LocalDate.now(zone).plusDays(1), LocalTime.of(8, 30))
                .atZone(zone)
                .toInstant()
                .toEpochMilli()
            val delayMinutes = ((tomorrowMorningMillis - now) / 60_000L).toInt().coerceAtLeast(15)
            container.repository.snoozeTask(taskId, delayMinutes)
        }
    }

    fun toggleStrongAlarm(taskId: Long) {
        viewModelScope.launch {
            container.repository.toggleStrongAlarm(taskId)
        }
    }

    fun clearAllCompleted() {
        viewModelScope.launch {
            container.repository.clearAllCompleted()
        }
    }

    fun saveCategory(category: CategoryEntity) {
        viewModelScope.launch {
            container.repository.saveCategory(category)
        }
    }

    fun deleteCustomCategory(categoryId: Long) {
        viewModelScope.launch {
            if (selectedCategoryId.value == categoryId) {
                selectedCategoryId.value = null
            }
            container.repository.deleteCustomCategory(categoryId)
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            container.prefs.updateSettings(transform)
            withContext(Dispatchers.IO) {
                container.sideEffects.refreshSurfaces()
            }
        }
    }
}
