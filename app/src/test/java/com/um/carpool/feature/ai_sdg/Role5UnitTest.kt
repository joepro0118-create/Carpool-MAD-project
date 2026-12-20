package com.um.carpool.feature.ai_sdg

import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.RideStatus
import com.um.carpool.feature.ai_sdg.data.GeminiRideAssistant
import com.um.carpool.feature.ai_sdg.domain.CarbonCalculator
import com.um.carpool.feature.ai_sdg.domain.OfflineCommuteParser
import com.um.carpool.feature.ai_sdg.domain.TravelDay
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Role5UnitTest {
    @Test
    fun offlineParserFindsCampusAliasesAndMalaysiaTime() {
        val request = OfflineCommuteParser.parse("From computer science to seksyen 17 esok at 5:15 p.m.")
        assertEquals("FSKTM", request.origin)
        assertEquals("Section 17", request.destination)
        assertEquals(LocalTime.of(17, 15), request.time)
        assertEquals(TravelDay.TOMORROW, request.day)
    }

    @Test
    fun parserLeavesMissingOrAmbiguousFieldsEmpty() {
        val request = OfflineCommuteParser.parse("Engineering to KK10 at 17:99")
        assertEquals("KK10", request.destination)
        assertNull(request.time)
        assertNull(OfflineCommuteParser.parse("Engineering or Science to KL Sentral at 5pm").origin)
        assertNull(OfflineCommuteParser.parse("FSKTM to KK1 at 5pm or 6pm").time)
    }

    @Test
    fun searchMatchesOnlyOpenRidesWithinTheRequestedWindowAndRanksByCloseness() {
        val request = OfflineCommuteParser.parse("FSKTM to Section 17 at 5pm")
        val now = Instant.parse("2026-12-21T08:57:00Z")
        fun ride(id: String, instant: String) = Ride(
            id = id, originFaculty = "FSKTM", destinationZone = "Section 17",
            departureEpochMillis = Instant.parse(instant).toEpochMilli(), availableSeats = 2
        )
        val exact = ride("exact", "2026-12-21T09:00:00Z")
        val edge = ride("edge", "2026-12-21T09:15:00Z")
        val outside = ride("outside", "2026-12-21T09:15:01Z")
        val past = ride("past", "2026-12-21T08:56:00Z")
        val full = exact.copy(id = "full", status = RideStatus.FULL)

        assertEquals(listOf(exact, edge), request.matches(listOf(edge, full, outside, exact, past), now))
        assertEquals(Instant.parse("2026-12-22T09:00:00Z"),
            request.requestedDeparture(Instant.parse("2026-12-21T09:16:00Z")))
    }

    @Test
    fun unsupportedCloudDataAndNetworkFailureFallBackToTheOfflineParser() = runTest {
        val input = "FSKTM to Section 17 at 5pm"
        val invalid = GeminiRideAssistant { mapOf("origin" to "Mars", "time" to "25:99") }.parse(input)
        val offline = GeminiRideAssistant { error("Network down") }.parse(input)
        assertFalse(invalid.usedGemini)
        assertEquals(offline.criteria, invalid.criteria)
        assertTrue(offline.criteria.complete)
    }

    @Test
    fun geminiCanFillAnUnrecognizedPhraseWithoutReplacingAnExplicitPlace() = runTest {
        val assistant = GeminiRideAssistant {
            mapOf("origin" to "Law", "destination" to "KL Sentral", "time" to "17:00")
        }
        val answer = assistant.parse("Leaving Engineering after the last lecture")
        assertTrue(answer.usedGemini)
        assertEquals("Engineering", answer.criteria.origin)
        assertEquals("KL Sentral", answer.criteria.destination)
        assertEquals(LocalTime.of(17, 0), answer.criteria.time)
    }

    @Test
    fun carbonEstimateScalesWithAvoidedCarTripsAndHandlesASoloRide() {
        assertEquals(BigDecimal("4.608"), CarbonCalculator.avoidedKg(BigDecimal("12"), 2))
        assertEquals(BigDecimal("0.000"), CarbonCalculator.avoidedKg(BigDecimal("12"), 0))
        assertEquals(0.5, CarbonCalculator.treeEquivalents(30.0), 0.000001)
    }
}
