package com.um.carpool.feature.ai_sdg.domain

import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.RideCatalog
import com.um.carpool.core.model.RideStatus
import com.um.carpool.feature.rides.feed.domain.CAMPUS_ZONE
import java.time.Duration
import java.time.Instant
import java.time.LocalTime

enum class TravelDay { NEXT, TODAY, TOMORROW }

data class CommuteCriteria(
    val origin: String? = null,
    val destination: String? = null,
    val time: LocalTime? = null,
    val day: TravelDay = TravelDay.NEXT
) {
    val complete: Boolean get() = origin != null && destination != null && time != null

    fun requestedDeparture(now: Instant): Instant? {
        val localTime = time ?: return null
        val date = now.atZone(CAMPUS_ZONE).toLocalDate()
        val today = date.atTime(localTime).atZone(CAMPUS_ZONE)
        return when (day) {
            TravelDay.TODAY -> today
            TravelDay.TOMORROW -> today.plusDays(1)
            TravelDay.NEXT -> if (today.toInstant().plus(MATCH_WINDOW).isBefore(now)) {
                today.plusDays(1)
            } else {
                today
            }
        }.toInstant()
    }

    fun matches(rides: List<Ride>, now: Instant, submittedAt: Instant = now): List<Ride> {
        val target = requestedDeparture(submittedAt) ?: return emptyList()
        if (!complete) return emptyList()
        return rides.mapNotNull { ride ->
            val departure = Instant.ofEpochMilli(ride.departureEpochMillis)
            val difference = Duration.between(target, departure).abs()
            if (ride.originFaculty == origin && ride.destinationZone == destination &&
                ride.status == RideStatus.OPEN && ride.availableSeats > 0 &&
                !departure.isBefore(now) && difference <= MATCH_WINDOW
            ) {
                ride to difference
            } else null
        }.sortedWith(compareBy({ it.second }, { it.first.departureEpochMillis }))
            .map { it.first }
    }

    private companion object {
        val MATCH_WINDOW: Duration = Duration.ofMinutes(RideCatalog.SLOT_WINDOW_MINUTES.toLong())
    }
}

object OfflineCommuteParser {
    private val originAliases = aliases(
        RideCatalog.PICKUP_FACULTIES,
        mapOf("computer science" to "FSKTM", "faculty of engineering" to "Engineering",
            "fakulti kejuruteraan" to "Engineering", "fakulti undang-undang" to "Law")
    )
    private val destinationAliases = aliases(
        RideCatalog.DESTINATION_CORRIDORS,
        mapOf("seksyen 17" to "Section 17", "sec 17" to "Section 17",
            "universiti lrt" to "LRT Universiti", "kerinchi lrt" to "LRT Kerinchi")
    )
    private val clockTime = Regex(
        """(?i)(?<![\w:])(?:(1[0-2]|0?[1-9])(?::([0-5]\d))?\s*(a\.?m\.?|p\.?m\.?)|([01]?\d|2[0-3]):([0-5]\d))(?![\w:])"""
    )
    private val noon = Regex("""(?i)\b(noon|tengah hari)\b""")
    private val midnight = Regex("""(?i)\b(midnight|tengah malam)\b""")
    private val tomorrow = Regex("""(?i)\b(tomorrow|esok)\b""")
    private val today = Regex("""(?i)\b(today|hari ini)\b""")

    fun parse(prompt: String): CommuteCriteria {
        val text = prompt.trim().replace(Regex("""\s+"""), " ")
        val times = clockTime.findAll(text).map { match ->
            if (match.groupValues[3].isNotEmpty()) {
                val hour = match.groupValues[1].toInt() % 12
                val offset = if (match.groupValues[3].startsWith("p", ignoreCase = true)) 12 else 0
                LocalTime.of(hour + offset, match.groupValues[2].toIntOrNull() ?: 0)
            } else {
                LocalTime.of(match.groupValues[4].toInt(), match.groupValues[5].toInt())
            }
        }.toMutableSet()
        if (noon.containsMatchIn(text)) times.add(LocalTime.NOON)
        if (midnight.containsMatchIn(text)) times.add(LocalTime.MIDNIGHT)
        return CommuteCriteria(
            origin = matchPlace(text, originAliases),
            destination = matchPlace(text, destinationAliases),
            time = times.singleOrNull(),
            day = when {
                tomorrow.containsMatchIn(text) -> TravelDay.TOMORROW
                today.containsMatchIn(text) -> TravelDay.TODAY
                else -> TravelDay.NEXT
            }
        )
    }

    private fun aliases(options: List<String>, extra: Map<String, String>): List<Pair<Regex, String>> =
        (options.associateWith { it } + extra).map { (name, value) ->
            Regex("""(?i)(?<![\p{L}\p{N}])${Regex.escape(name)}(?![\p{L}\p{N}])""") to value
        }

    private fun matchPlace(text: String, options: List<Pair<Regex, String>>): String? {
        val matches = options.flatMap { (pattern, name) ->
            pattern.findAll(text).map { it.range to name }.toList()
        }
        return matches.filterNot { (span, _) ->
            matches.any { (other, _) ->
                other != span && other.first <= span.first && other.last >= span.last
            }
        }.map { it.second }.distinct().singleOrNull()
    }
}
