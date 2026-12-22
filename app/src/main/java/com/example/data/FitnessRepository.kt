package com.example.data

import android.content.Context
import com.example.R
import com.example.model.DailyStats
import com.example.model.WorkoutItem
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FitnessRepository(private val db: FirebaseFirestore) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeWorkouts(userId: String): Flow<List<WorkoutItem>> = flow {
        val uid = userId.takeIf { it.isNotBlank() } ?: requireUserId()
        val path = "users/$uid/workouts"
        emitAll(
            db.collection("users")
                .document(uid)
                .collection("workouts")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        WorkoutItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw (firestoreError ?: error)
                }
        )
    }

    suspend fun addWorkout(userId: String, workout: WorkoutItem): Result<Unit> {
        var docPath = "users/${userId.ifBlank { "unauthenticated" }}/workouts"
        return try {
            val uid = userId.takeIf { it.isNotBlank() } ?: requireUserId()
            val cleanTitle = workout.title.trim().take(100).ifBlank { "${workout.category} Workout" }
            val allowedCategories = setOf("Running", "Cycling", "Strength", "HIIT", "Walking", "Yoga", "Swimming")
            val category = if (workout.category in allowedCategories) workout.category else "Running"
            val duration = workout.durationMinutes.coerceIn(1, 1440)
            val calories = workout.caloriesBurned.coerceIn(0, 20_000)

            val docRef = db.collection("users")
                .document(uid)
                .collection("workouts")
                .document()
            docPath = docRef.path

            val payload = mapOf(
                "userId" to uid,
                "title" to cleanTitle,
                "category" to category,
                "durationMinutes" to duration,
                "caloriesBurned" to calories,
                "createdAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteWorkout(userId: String, workoutId: String): Result<Unit> {
        val uid = userId.ifBlank { auth.currentUser?.uid ?: "unauthenticated" }
        val docPath = "users/$uid/workouts/$workoutId"
        return try {
            val validUid = userId.takeIf { it.isNotBlank() } ?: requireUserId()
            require(workoutId.isNotBlank()) { "Workout ID must not be blank" }
            db.collection("users")
                .document(validUid)
                .collection("workouts")
                .document(workoutId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    fun observeDailyStats(userId: String, date: String): Flow<DailyStats> = flow {
        val uid = userId.takeIf { it.isNotBlank() } ?: requireUserId()
        val path = "users/$uid/daily_stats/$date"
        emitAll(
            db.collection("users")
                .document(uid)
                .collection("daily_stats")
                .document(date)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) {
                        DailyStats(date = date, userId = uid, stepGoal = 10000)
                    } else {
                        snapshot.toObject(
                            DailyStats::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ) ?: DailyStats(date = date, userId = uid, stepGoal = 10000)
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw (firestoreError ?: error)
                }
        )
    }

    suspend fun updateDailyStats(userId: String, stats: DailyStats): Result<Unit> {
        val uid = userId.ifBlank { auth.currentUser?.uid ?: "unauthenticated" }
        val docPath = "users/$uid/daily_stats/${stats.date}"
        return try {
            val validUid = userId.takeIf { it.isNotBlank() } ?: requireUserId()
            require(stats.date.isNotBlank()) { "Date ID must not be blank" }
            val payload = mapOf(
                "userId" to validUid,
                "steps" to stats.steps.coerceIn(0, 500_000),
                "stepGoal" to stats.stepGoal.coerceIn(100, 500_000),
                "caloriesBurned" to stats.caloriesBurned.coerceIn(0, 100_000),
                "activeMinutes" to stats.activeMinutes.coerceIn(0, 1440),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users")
                .document(validUid)
                .collection("daily_stats")
                .document(stats.date)
                .set(payload)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }
}
