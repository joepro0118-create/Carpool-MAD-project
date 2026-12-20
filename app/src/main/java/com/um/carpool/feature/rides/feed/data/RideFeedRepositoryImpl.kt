package com.um.carpool.feature.rides.feed.data

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.um.carpool.core.common.Resource
import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.RideStatus
import com.um.carpool.feature.rides.feed.domain.RideFeedRepository
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.Date

class RideFeedRepositoryImpl(
    appContext: Context,
    private val firestoreProvider: () -> FirebaseFirestore? = {
        if (FirebaseApp.getApps(appContext).isEmpty()) null else FirebaseFirestore.getInstance()
    },
    private val onQueryStarted: (() -> Unit)? = null
) : RideFeedRepository {

    override fun observeUpcomingRides(): Flow<Resource<List<Ride>>> = callbackFlow {
        trySend(Resource.Loading)

        val firestore = firestoreProvider()
        if (firestore == null) {
            trySend(Resource.Error(FIREBASE_MISSING_MESSAGE))
            close()
            return@callbackFlow
        }

        // Only a range + orderBy on the same field, so no composite index is needed.
        // Status is filtered on the device, which keeps setup to zero console steps.
        val query = firestore.collection(RIDES_COLLECTION)
            .whereGreaterThanOrEqualTo("departureTimestamp", Timestamp(Date()))
            .orderBy("departureTimestamp", Query.Direction.ASCENDING)
            .limit(MAX_RIDES)

        // A snapshot listener (not a one-off get) makes seats-left update live
        // when someone books, and serves cached results instantly for the < 2 s target.
        onQueryStarted?.invoke()
        val registration = query.addSnapshotListener { snapshot, error ->
            if (error != null) {
                trySend(Resource.Error(error.localizedMessage ?: "Could not load rides.", error))
                return@addSnapshotListener
            }
            val rides = snapshot?.documents.orEmpty()
                .map { doc -> RideDocumentMapper.fromMap(doc.id, doc.data.orEmpty()) }
                .filter { it.status == RideStatus.OPEN && it.availableSeats > 0 }
            trySend(Resource.Success(rides))
        }

        awaitClose { registration.remove() }
    }

    companion object {
        const val RIDES_COLLECTION = "rides"
        private const val MAX_RIDES = 100L
        private const val FIREBASE_MISSING_MESSAGE =
            "Firebase is not configured. Place google-services.json inside app/ and rebuild."
    }
}
