package com.um.carpool.feature.cost_safety

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.um.carpool.feature.cost_safety.data.EmergencySOSManager
import com.um.carpool.feature.cost_safety.data.parseRideRoute
import com.um.carpool.feature.cost_safety.domain.ActiveRide
import com.um.carpool.feature.cost_safety.ui.ActiveRideScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Role4AndroidTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun passengerChangesUpdateTheDisplayedSplitAndSosRemainsAvailable() {
        compose.setContent {
            MaterialTheme {
                ActiveRideScreen(ActiveRide("Engineering Lobby", "Universiti LRT"), onBack = {})
            }
        }

        compose.onNodeWithText("Road distance (km)").performScrollTo().performTextInput("12")
        compose.onNodeWithText("Tolls (RM)").performScrollTo().performTextReplacement("3.00")
        compose.onNodeWithText("Estimated share RM 3.00").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("+ Passenger").performScrollTo().performClick()
        compose.onNodeWithText("Estimated share RM 2.00").performScrollTo().assertIsDisplayed()

        compose.onNodeWithText("SOS").performClick()
        compose.onNodeWithText("UM Security SOS").assertIsDisplayed()
        compose.onNodeWithText("Call UM Security").assertIsDisplayed()
        compose.onNodeWithText("Draft SOS text").assertIsDisplayed()
    }

    @Test
    fun providerResponseAndEmergencyIntentPayloadsAreUsable() {
        val route = parseRideRoute(
            """{"routes":[{"distanceMeters":12000,"polyline":{"encodedPolyline":"_p~iF~ps|U_ulLnnqC_mqNvxq`@"}}]}"""
        )
        assertEquals(12_000, route.distanceMeters)
        assertEquals(3, route.points.size)

        val dial = EmergencySOSManager.dialerIntent()
        val sms = EmergencySOSManager.smsIntent("Test SOS message")
        assertEquals(Intent.ACTION_DIAL, dial.action)
        assertEquals("tel:0379677070", dial.dataString)
        assertEquals(Intent.ACTION_SENDTO, sms.action)
        assertEquals("smsto:0379677070", sms.dataString)
        assertEquals("Test SOS message", sms.getStringExtra("sms_body"))
    }
}
