package com.um.carpool.feature.ai_sdg.data

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.functions.FirebaseFunctions
import com.um.carpool.core.model.RideCatalog
import com.um.carpool.feature.ai_sdg.domain.CommuteCriteria
import com.um.carpool.feature.ai_sdg.domain.OfflineCommuteParser
import java.time.LocalTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

data class ParsedCommute(val criteria: CommuteCriteria, val usedGemini: Boolean)

class GeminiRideAssistant(private val fetchGemini: suspend (String) -> Map<*, *>?) {
    suspend fun parse(prompt: String): ParsedCommute {
        val query = prompt.trim().take(MAX_PROMPT_LENGTH)
        val offline = OfflineCommuteParser.parse(query)
        val response = try {
            withTimeoutOrNull(6_000) { fetchGemini(query) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } ?: return ParsedCommute(offline, usedGemini = false)

        val origin = canonical(response["origin"], RideCatalog.PICKUP_FACULTIES)
        val destination = canonical(response["destination"], RideCatalog.DESTINATION_CORRIDORS)
        val time = (response["time"] as? String)?.takeIf(clockFormat::matches)?.let(LocalTime::parse)
        val combined = offline.copy(
            origin = offline.origin ?: origin,
            destination = offline.destination ?: destination,
            time = offline.time ?: time
        )
        val acceptedGemini = origin != null && combined.origin == origin ||
            destination != null && combined.destination == destination ||
            time != null && combined.time == time
        return ParsedCommute(combined, usedGemini = acceptedGemini)
    }

    private fun canonical(value: Any?, options: List<String>): String? {
        val name = (value as? String)?.trim() ?: return null
        return options.firstOrNull { it.equals(name, ignoreCase = true) }
    }

    companion object {
        const val MAX_PROMPT_LENGTH = 300
        private val clockFormat = Regex("""([01]\d|2[0-3]):[0-5]\d""")

        fun fromFirebase(context: Context): GeminiRideAssistant = GeminiRideAssistant { prompt ->
            if (FirebaseApp.getApps(context).isEmpty()) null else {
                FirebaseFunctions.getInstance().getHttpsCallable("parseCommute")
                    .call(mapOf("prompt" to prompt)).await().getData() as? Map<*, *>
            }
        }
    }
}
