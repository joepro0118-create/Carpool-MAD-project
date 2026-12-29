package com.um.carpool.feature.ai_sdg.domain

import com.um.carpool.core.common.Resource
import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.coroutines.flow.Flow

data class FacultyCarbonTotal(val faculty: String, val kilograms: Double)

data class CarbonDashboard(val personalKg: Double, val faculties: List<FacultyCarbonTotal>)

interface CarbonTrackerRepository {
    fun observeImpact(userId: String): Flow<Resource<CarbonDashboard>>
}

object CarbonCalculator {
    private val kgPerKm = BigDecimal("0.192")
    private const val KG_PER_TREE_SEEDLING = 60.0

    fun avoidedKg(distanceKm: BigDecimal, passengers: Int): BigDecimal {
        require(distanceKm.signum() >= 0)
        require(passengers in 0..6)
        return distanceKm.multiply(kgPerKm).multiply(BigDecimal.valueOf(passengers.toLong()))
            .setScale(3, RoundingMode.HALF_UP)
    }

    // US EPA equivalency: 0.060 metric tons (60 kg) CO2 sequestered per urban tree seedling grown for 10 years.
    fun treeEquivalents(kilograms: Double): Double = kilograms / KG_PER_TREE_SEEDLING
}
