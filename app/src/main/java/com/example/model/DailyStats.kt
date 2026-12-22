package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class DailyStats(
    @DocumentId val date: String = "",
    val userId: String = "",
    val steps: Int = 0,
    val stepGoal: Int = 10000,
    val caloriesBurned: Int = 0,
    val activeMinutes: Int = 0,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
