package com.um.carpool.core.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.Timestamp
import com.google.firebase.firestore.Source
import com.um.carpool.feature.rides.feed.data.RideFeedRepositoryImpl
import com.um.carpool.feature.rides.feed.ui.RideFeedRoute
import com.um.carpool.feature.rides.feed.ui.RideFeedViewModel
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PerformanceBenchmarkTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun coldFeedDrawsItsFirstRideInUnderTwoSecondsDuringFiftyServerReads() = runBlocking {
        val directPort = QaFirestore.port("role6FirestorePort")
        val throttledPort = QaFirestore.port("role6ThrottledPort")
        assertTrue("The benchmark must use the throttling relay.", directPort != throttledPort)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val project = QaFirestore.newProject()
        val seed = QaFirestore.open(context, project, directPort)
        val phone = QaFirestore.open(context, project, throttledPort)
        val queryStarted = CompletableDeferred<Unit>()
        val benchmark = PerformanceBenchmark()

        try {
            val rides = seed.database.collection(RideFeedRepositoryImpl.RIDES_COLLECTION)
            val batch = seed.database.batch()
            val departure = System.currentTimeMillis() + 3_600_000
            val documents = (1..50).map { index ->
                rides.document("role6-feed-$index").also { record ->
                    batch.set(record, mapOf(
                        "driverId" to "driver-$index",
                        "driverName" to "QA driver $index",
                        "driverVerified" to true,
                        "originFaculty" to "Engineering",
                        "destinationZone" to "LRT Universiti",
                        "departureTimestamp" to Timestamp(Date(departure + index * 60_000L)),
                        "availableSeats" to 2,
                        "totalSeats" to 2,
                        "baseFuelCostRm" to 6.0,
                        "status" to "OPEN"
                    ))
                }
            }
            withTimeout(15_000) { batch.commit().await() }

            val backgroundReads = async(Dispatchers.IO) {
                withTimeout(15_000) {
                    queryStarted.await()
                    documents.map { record -> async { record.get(Source.SERVER).await().exists() } }.awaitAll()
                }
            }
            val repository = RideFeedRepositoryImpl(
                appContext = context,
                firestoreProvider = { phone.database },
                onQueryStarted = {
                    benchmark.queryStarted()
                    queryStarted.complete(Unit)
                }
            )
            compose.setContent {
                UmRideTheme {
                    Surface {
                        RideFeedRoute(
                            onRideClick = {},
                            viewModel = viewModel { RideFeedViewModel(repository) },
                            onRideDrawn = benchmark::itemDrawn
                        )
                    }
                }
            }

            compose.waitUntil(timeoutMillis = 10_000) { benchmark.elapsedMillis != null }
            compose.onNodeWithTag("ride_card_role6-feed-1").assertIsDisplayed()
            assertEquals(50, backgroundReads.await().count { it })
            val latency = requireNotNull(benchmark.elapsedMillis)
            InstrumentationRegistry.getInstrumentation().sendStatus(2, Bundle().apply {
                putString("role6_feed_draw_ms", String.format(Locale.US, "%.1f", latency))
            })
            assertTrue("First render took $latency ms", latency < PerformanceBenchmark.FEED_LIMIT_MILLIS)
        } finally {
            queryStarted.cancel()
            phone.terminate()
            seed.terminate()
        }
    }
}
