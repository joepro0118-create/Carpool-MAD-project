package com.um.carpool.feature.ai_sdg.data

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.um.carpool.core.common.Resource
import com.um.carpool.core.model.RideCatalog
import com.um.carpool.feature.ai_sdg.domain.CarbonDashboard
import com.um.carpool.feature.ai_sdg.domain.CarbonTrackerRepository
import com.um.carpool.feature.ai_sdg.domain.FacultyCarbonTotal
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class CarbonTrackerRepositoryImpl(private val context: Context) : CarbonTrackerRepository {
    override fun observeImpact(userId: String): Flow<Resource<CarbonDashboard>> = callbackFlow {
        trySend(Resource.Loading)
        if (userId.isBlank() || FirebaseApp.getApps(context).isEmpty()) {
            trySend(Resource.Error("Connect Firebase and sign in to see saved impact."))
            close()
            return@callbackFlow
        }

        val database = FirebaseFirestore.getInstance()
        var profilePersonalKg: Double? = null
        var sparkPersonalKg: Double? = 0.0
        var facultyTotals: List<FacultyCarbonTotal>? = null

        fun publish() {
            val basePersonal = profilePersonalKg ?: return
            val sparkPersonal = sparkPersonalKg ?: 0.0
            val faculties = facultyTotals ?: return
            trySend(Resource.Success(CarbonDashboard(basePersonal + sparkPersonal, faculties)))
        }

        val personalListener = database.collection("users").document(userId).addSnapshotListener { snapshot, error ->
            if (error != null) {
                profilePersonalKg = null
                trySend(Resource.Error("Personal impact is unavailable. Sign in and try again."))
            } else {
                profilePersonalKg = kilograms(snapshot?.get("totalCo2SavedKg")) ?: 0.0
                publish()
            }
        }
        val sparkPersonalListener = database.collection("carbonUserTotals").document(userId)
            .addSnapshotListener { snapshot, error ->
                sparkPersonalKg = if (error != null) 0.0 else (kilograms(snapshot?.get("totalCo2SavedKg")) ?: 0.0)
                publish()
            }
        val leaderboardListener = database.collection("carbonFacultyTotals")
            .orderBy("totalCo2SavedKg", Query.Direction.DESCENDING)
            .limit(RideCatalog.PICKUP_FACULTIES.size.toLong())
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    facultyTotals = null
                    trySend(Resource.Error("The leaderboard is unavailable. Check your campus account and try again."))
                } else {
                    facultyTotals = snapshot?.documents.orEmpty().mapNotNull { entry ->
                        val faculty = entry.get("faculty") as? String ?: return@mapNotNull null
                        val amount = kilograms(entry.get("totalCo2SavedKg")) ?: return@mapNotNull null
                        FacultyCarbonTotal(faculty, amount).takeIf { faculty in RideCatalog.PICKUP_FACULTIES }
                    }.sortedWith(compareByDescending<FacultyCarbonTotal> { it.kilograms }.thenBy { it.faculty })
                    publish()
                }
            }
        awaitClose {
            personalListener.remove()
            sparkPersonalListener.remove()
            leaderboardListener.remove()
        }
    }

    private fun kilograms(value: Any?): Double? =
        (value as? Number)?.toDouble()?.takeIf { it.isFinite() && it >= 0 }
}
