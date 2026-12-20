package com.um.carpool.feature.ai_sdg

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.um.carpool.core.common.Resource
import com.um.carpool.core.model.Ride
import com.um.carpool.feature.ai_sdg.data.ParsedCommute
import com.um.carpool.feature.ai_sdg.domain.CarbonDashboard
import com.um.carpool.feature.ai_sdg.domain.FacultyCarbonTotal
import com.um.carpool.feature.ai_sdg.domain.OfflineCommuteParser
import com.um.carpool.feature.ai_sdg.ui.CommuteSearchScreen
import com.um.carpool.feature.ai_sdg.ui.SDG13DashboardScreen
import java.time.Instant
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Role5AndroidTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun offlineSearchShowsASelectableMatchingRide() {
        val input = mutableStateOf<ParsedCommute?>(null)
        val selected = AtomicReference<String>()
        val now = Instant.parse("2026-12-21T08:30:00Z")
        val ride = Ride(
            id = "matched-ride", driverName = "Demo Driver", originFaculty = "FSKTM",
            destinationZone = "Section 17", availableSeats = 1,
            departureEpochMillis = Instant.parse("2026-12-21T09:00:00Z").toEpochMilli()
        )
        compose.setContent {
            MaterialTheme {
                CommuteSearchScreen(
                    parsed = input.value,
                    parsing = false,
                    matches = Resource.Success(input.value?.criteria?.matches(listOf(ride), now).orEmpty()),
                    onSearch = { input.value = ParsedCommute(OfflineCommuteParser.parse(it), false) },
                    onRideClick = { selected.set(it.id) }
                )
            }
        }
        compose.onNodeWithText("Describe your commute").performTextInput("FSKTM to Section 17 at 5pm")
        compose.onNodeWithText("Find rides").performClick()
        compose.onNodeWithText("Parsed on this device").assertIsDisplayed()
        compose.onNodeWithTag("ride_card_matched-ride").performScrollTo().performClick()
        assertEquals("matched-ride", selected.get())
    }

    @Test
    fun impactShowsUpdatedTotalsFacultyRankingAndATripEstimate() {
        val impact = mutableStateOf<Resource<CarbonDashboard>>(
            Resource.Success(CarbonDashboard(12.0, listOf(
                FacultyCarbonTotal("Engineering", 18.0),
                FacultyCarbonTotal("FSKTM", 12.0)
            )))
        )
        compose.setContent { MaterialTheme { SDG13DashboardScreen(impact.value, onRetry = {}) } }
        compose.onNodeWithText("12.00 kg CO₂ avoided").assertIsDisplayed()
        compose.onNodeWithText("1. Engineering · 18.00 kg CO₂").assertIsDisplayed()

        compose.runOnIdle {
            impact.value = Resource.Success(CarbonDashboard(30.0, listOf(FacultyCarbonTotal("FSKTM", 30.0))))
        }
        compose.onNodeWithText("0.500 tree equivalents").assertIsDisplayed()
        compose.onNodeWithText("1. FSKTM · 30.00 kg CO₂").assertIsDisplayed()
        compose.onNodeWithText("Road distance (km)").performScrollTo().performTextInput("10")
        compose.onNodeWithText("Estimated trip savings 1.920 kg CO₂").performScrollTo().assertIsDisplayed()
    }
}
