package com.um.carpool.core.model

import com.um.carpool.feature.auth.domain.model.CampusCatalog

/**
 * Fixed option lists for ride posting and filtering, so Role 3's posting form
 * and Role 2's feed filters always offer the same values.
 */
object RideCatalog {
    /** Pickup faculties reuse Role 1's list so profiles and rides stay consistent. */
    val PICKUP_FACULTIES: List<String> = CampusCatalog.FACULTIES

    val DESTINATION_CORRIDORS: List<String> =
        CampusCatalog.RESIDENTIAL_ZONES + listOf("LRT Universiti", "LRT Kerinchi", "KL Sentral")

    /** Standard lecture dismissal slots, as hour of day (24h). */
    val DISMISSAL_SLOTS: List<TimeSlot> = listOf(
        TimeSlot(hourOfDay = 12, label = "12 PM"),
        TimeSlot(hourOfDay = 16, label = "4 PM"),
        TimeSlot(hourOfDay = 17, label = "5 PM"),
        TimeSlot(hourOfDay = 18, label = "6 PM")
    )

    /** FR-2.2: a ride matches a slot if it departs within this many minutes of it. */
    const val SLOT_WINDOW_MINUTES: Int = 15
}

data class TimeSlot(
    val hourOfDay: Int,
    val label: String
)
