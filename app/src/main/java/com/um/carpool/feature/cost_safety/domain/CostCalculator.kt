package com.um.carpool.feature.cost_safety.domain

import java.math.BigDecimal
import java.math.RoundingMode

data class FareSplit(
    val fuelRm: BigDecimal,
    val tollsRm: BigDecimal,
    val totalRm: BigDecimal,
    val perPersonRm: BigDecimal
)

object CostCalculator {
    private val fuelPerKm = BigDecimal("0.25")

    fun calculate(distanceKm: BigDecimal, tollsRm: BigDecimal, passengers: Int): FareSplit {
        require(distanceKm.signum() >= 0)
        require(tollsRm.signum() >= 0)
        require(passengers in 0..6)

        val fuel = distanceKm.multiply(fuelPerKm).setScale(2, RoundingMode.HALF_UP)
        val tolls = tollsRm.setScale(2, RoundingMode.HALF_UP)
        val total = fuel.add(tolls)
        val perPerson = total.divide(BigDecimal.valueOf(passengers + 1L), 2, RoundingMode.HALF_UP)
        return FareSplit(fuel, tolls, total, perPerson)
    }
}
