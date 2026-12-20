package com.um.carpool.feature.cost_safety

import com.um.carpool.feature.cost_safety.data.decodePolyline
import com.um.carpool.feature.cost_safety.domain.ActiveRide
import com.um.carpool.feature.cost_safety.domain.CostCalculator
import com.um.carpool.feature.cost_safety.domain.MapPoint
import com.um.carpool.feature.cost_safety.domain.RideMessages
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Role4DomainTest {
    @Test
    fun `fuel and tolls are divided between the driver and all passengers`() {
        val distance = BigDecimal("12")
        val tolls = BigDecimal("3.00")
        val onePassenger = CostCalculator.calculate(distance, tolls, 1)
        val twoPassengers = CostCalculator.calculate(distance, tolls, 2)

        assertEquals(BigDecimal("3.00"), onePassenger.fuelRm)
        assertEquals(BigDecimal("6.00"), onePassenger.totalRm)
        assertEquals(BigDecimal("3.00"), onePassenger.perPersonRm)
        assertEquals(BigDecimal("2.00"), twoPassengers.perPersonRm)
    }

    @Test
    fun `the driver alone covers the full rounded amount`() {
        val result = CostCalculator.calculate(BigDecimal("2.10"), BigDecimal.ZERO, 0)
        assertEquals(BigDecimal("0.53"), result.perPersonRm)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `negative trip costs are rejected`() {
        CostCalculator.calculate(BigDecimal.ONE, BigDecimal("-0.01"), 1)
    }

    @Test
    fun `share and SOS payloads distinguish a location snapshot from a planned route`() {
        val ride = ActiveRide("Main lobby & gate", "Universiti LRT", "Demo Driver", "ABC 1234")
        val point = MapPoint(3.12, 101.65)
        val shared = RideMessages.share(ride, point)
        val routeOnly = RideMessages.share(ride, null)
        val emergency = RideMessages.emergency(ride, null)

        assertTrue(shared.contains("Driver: Demo Driver"))
        assertTrue(shared.contains("Vehicle plate: ABC 1234"))
        assertTrue(shared.contains("origin=Main+lobby+%26+gate"))
        assertTrue(shared.contains("Current location: https://www.google.com/maps/search/"))
        assertFalse(routeOnly.contains("Current location"))
        assertTrue(emergency.contains("Current location is unavailable."))
        assertTrue(RideMessages.emergency(ride, point).contains("Coordinates: 3.120000, 101.650000"))
    }

    @Test
    fun `route polyline decodes into pickup waypoints and destination`() {
        val points = decodePolyline("_p~iF~ps|U_ulLnnqC_mqNvxq" + "`@")
        assertEquals(listOf(
            MapPoint(38.5, -120.2),
            MapPoint(40.7, -120.95),
            MapPoint(43.252, -126.453)
        ), points)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `an incomplete route polyline is rejected`() {
        decodePolyline("_")
    }
}
