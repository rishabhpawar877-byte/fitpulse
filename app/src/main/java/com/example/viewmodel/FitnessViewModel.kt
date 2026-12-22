package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiCoachRepository
import com.example.data.FitnessRepository
import com.example.model.DailyStats
import com.example.model.WorkoutItem
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface DataUiState<out T> {
    data object Loading : DataUiState<Nothing>
    data class Success<T>(val data: T) : DataUiState<T>
    data class Error(val message: String) : DataUiState<Nothing>
}

sealed interface AiCoachUiState {
    data object Idle : AiCoachUiState
    data object Loading : AiCoachUiState
    data class Streaming(val text: String) : AiCoachUiState
    data class Success(val text: String) : AiCoachUiState
    data class Error(val message: String) : AiCoachUiState
}

class FitnessViewModel(
    private val fitnessRepository: FitnessRepository,
    private val aiCoachRepository: AiCoachRepository,
    private val userId: String
) : ViewModel() {

    private val todayDate: String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    val dailyStatsState: StateFlow<DataUiState<DailyStats>> = fitnessRepository
        .observeDailyStats(userId, todayDate)
        .map<DailyStats, DataUiState<DailyStats>> { DataUiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            emit(DataUiState.Error(rootError.localizedMessage ?: "Failed to load daily stats"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = DataUiState.Loading
        )

    val workoutsState: StateFlow<DataUiState<List<WorkoutItem>>> = fitnessRepository
        .observeWorkouts(userId)
        .map<List<WorkoutItem>, DataUiState<List<WorkoutItem>>> { DataUiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            emit(DataUiState.Error(rootError.localizedMessage ?: "Failed to load workouts"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = DataUiState.Loading
        )

    private val _aiState = MutableStateFlow<AiCoachUiState>(AiCoachUiState.Idle)
    val aiState: StateFlow<AiCoachUiState> = _aiState.asStateFlow()

    private val _actionError = MutableStateFlow<String?>(null)
    val actionError: StateFlow<String?> = _actionError.asStateFlow()

    fun clearActionError() {
        _actionError.value = null
    }

    fun addSteps(amount: Int) {
        val current = (dailyStatsState.value as? DataUiState.Success)?.data
            ?: DailyStats(date = todayDate, userId = userId, stepGoal = 10000)
        val newSteps = (current.steps + amount).coerceIn(0, 500_000)
        val addedCalories = (amount * 0.04).toInt().coerceAtLeast(0)
        val newCalories = (current.caloriesBurned + addedCalories).coerceIn(0, 100_000)
        val newStats = current.copy(steps = newSteps, caloriesBurned = newCalories)
        viewModelScope.launch {
            val result = fitnessRepository.updateDailyStats(userId, newStats)
            result.onFailure { err ->
                _actionError.value = err.localizedMessage ?: "Failed to update steps"
            }
        }
    }

    fun logWorkout(title: String, category: String, durationMinutes: Int, caloriesBurned: Int) {
        val safeDuration = durationMinutes.coerceIn(1, 1440)
        val safeCalories = caloriesBurned.coerceIn(0, 20_000)
        val safeTitle = title.trim().take(100).ifBlank { "$category Workout" }
        val workout = WorkoutItem(
            userId = userId,
            title = safeTitle,
            category = category,
            durationMinutes = safeDuration,
            caloriesBurned = safeCalories
        )
        viewModelScope.launch {
            val addResult = fitnessRepository.addWorkout(userId, workout)
            addResult.onFailure { err ->
                _actionError.value = err.localizedMessage ?: "Failed to log workout"
                return@launch
            }
            val current = (dailyStatsState.value as? DataUiState.Success)?.data
                ?: DailyStats(date = todayDate, userId = userId, stepGoal = 10000)
            val newStats = current.copy(
                caloriesBurned = (current.caloriesBurned + safeCalories).coerceIn(0, 100_000),
                activeMinutes = (current.activeMinutes + safeDuration).coerceIn(0, 1440)
            )
            fitnessRepository.updateDailyStats(userId, newStats).onFailure { err ->
                _actionError.value = err.localizedMessage ?: "Workout saved, but failed to update daily totals"
            }
        }
    }

    fun deleteWorkout(workoutId: String) {
        viewModelScope.launch {
            fitnessRepository.deleteWorkout(userId, workoutId).onFailure { err ->
                _actionError.value = err.localizedMessage ?: "Failed to delete workout"
            }
        }
    }

    fun askAiCoach(customPrompt: String? = null) {
        val stats = (dailyStatsState.value as? DataUiState.Success)?.data
        val workoutList = (workoutsState.value as? DataUiState.Success)?.data.orEmpty()
        val prompt = customPrompt?.trim()?.takeIf { it.isNotBlank() } ?: buildString {
            append("Act as an expert AI fitness coach. Here is my current fitness data for today (${stats?.date ?: todayDate}):\n")
            append("- Steps: ${stats?.steps ?: 0} / ${stats?.stepGoal ?: 10000} steps\n")
            append("- Calories Burned: ${stats?.caloriesBurned ?: 0} kcal\n")
            append("- Active Minutes: ${stats?.activeMinutes ?: 0} mins\n")
            append("- Logged Workouts Today (${workoutList.size}):\n")
            if (workoutList.isEmpty()) {
                append("  (No workouts logged yet today)\n")
            } else {
                workoutList.forEach { w ->
                    append("  - ${w.title} (${w.category}): ${w.durationMinutes} mins, ${w.caloriesBurned} kcal\n")
                }
            }
            append("\nPlease give me personalized workout recommendations and a detailed calorie burn analysis to help me reach my 10,000 daily step and fitness goals.")
        }

        viewModelScope.launch {
            _aiState.value = AiCoachUiState.Loading
            try {
                val fullText = aiCoachRepository.streamFitnessCoaching(prompt) { partial ->
                    _aiState.value = AiCoachUiState.Streaming(partial)
                }
                if (fullText.isNotBlank()) {
                    _aiState.value = AiCoachUiState.Success(fullText)
                } else {
                    _aiState.value = AiCoachUiState.Error("AI coach returned an empty response.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e("FitnessViewModel", "AI coaching timed out", e)
                _aiState.value = AiCoachUiState.Error("Generation timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("FitnessViewModel", "AI coaching failed", e)
                _aiState.value = AiCoachUiState.Error(e.localizedMessage ?: "Failed to get AI coaching response.")
            }
        }
    }
}
