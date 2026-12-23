package com.um.carpool.feature.ai_sdg.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.um.carpool.core.common.Resource
import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.RideCatalog
import com.um.carpool.core.ui.PrimaryButton
import com.um.carpool.core.ui.SectionCard
import com.um.carpool.feature.ai_sdg.data.GeminiRideAssistant
import com.um.carpool.feature.ai_sdg.data.ParsedCommute
import com.um.carpool.feature.rides.feed.domain.CAMPUS_ZONE
import com.um.carpool.feature.rides.feed.domain.RideFeedRepository
import com.um.carpool.feature.rides.feed.ui.RideCard
import java.time.Clock
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

internal class CommuteSearchResult(val parsed: ParsedCommute, val submittedAt: Instant)

internal class CommuteSearchViewModel(
    private val assistant: GeminiRideAssistant,
    private val rideFeed: RideFeedRepository,
    private val clock: Clock = Clock.systemUTC()
) : ViewModel() {
    private val result = MutableStateFlow<CommuteSearchResult?>(null)
    val commute = result.asStateFlow()
    private val parsingState = MutableStateFlow(false)
    val parsing = parsingState.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val matches = result.flatMapLatest { search ->
        if (search == null || !search.parsed.criteria.complete) {
            flowOf(Resource.Success(emptyList()))
        } else {
            val criteria = search.parsed.criteria
            rideFeed.observeUpcomingRides()
                .map { state -> state.map { criteria.matches(it, clock.instant(), search.submittedAt) } }
                .onStart { emit(Resource.Loading) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Resource.Loading)

    fun search(prompt: String) {
        if (prompt.isBlank() || parsingState.value) return
        parsingState.value = true
        result.value = null
        val submittedAt = clock.instant()
        viewModelScope.launch {
            try {
                result.value = CommuteSearchResult(assistant.parse(prompt), submittedAt)
            } finally {
                parsingState.value = false
            }
        }
    }
}

@Composable
fun CommuteSearchRoute(onRideClick: (Ride) -> Unit) {
    val context = LocalContext.current.applicationContext
    val rideFeed = koinInject<RideFeedRepository>()
    val search = viewModel<CommuteSearchViewModel> {
        CommuteSearchViewModel(GeminiRideAssistant.fromFirebase(context), rideFeed)
    }
    val result by search.commute.collectAsStateWithLifecycle()
    val parsing by search.parsing.collectAsStateWithLifecycle()
    val matches by search.matches.collectAsStateWithLifecycle()
    CommuteSearchScreen(
        result?.parsed, parsing, matches, search::search, onRideClick,
        requestedDeparture = result?.let { it.parsed.criteria.requestedDeparture(it.submittedAt) }
    )
}

private val searchTime = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
private val windowTime = DateTimeFormatter.ofPattern("EEE, d MMM · h:mm a", Locale.ENGLISH).withZone(CAMPUS_ZONE)

@Composable
internal fun CommuteSearchScreen(
    parsed: ParsedCommute?,
    parsing: Boolean,
    matches: Resource<List<Ride>>,
    onSearch: (String) -> Unit,
    onRideClick: (Ride) -> Unit,
    requestedDeparture: Instant? = null
) {
    var query by rememberSaveable { mutableStateOf("") }
    val criteria = parsed?.criteria
    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionCard {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it.take(GeminiRideAssistant.MAX_PROMPT_LENGTH) },
                    label = { Text("Describe your commute") },
                    placeholder = { Text("From FSKTM to Section 17 at 5pm") },
                    enabled = !parsing,
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                PrimaryButton(
                    onClick = { onSearch(query) },
                    enabled = query.isNotBlank() && !parsing,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Find rides")
                }
            }
        }
        if (parsing) item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        if (parsed != null && criteria != null) {
            item {
                SectionCard {
                    Text(
                        if (parsed.usedGemini) "Parsed with Gemini" else "Parsed on this device",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (criteria.complete) {
                        Text("${criteria.origin} → ${criteria.destination}", style = MaterialTheme.typography.titleLarge)
                        val label = requestedDeparture?.let(windowTime::format) ?: criteria.time?.format(searchTime).orEmpty()
                        Text("$label MYT · ±${RideCatalog.SLOT_WINDOW_MINUTES} minutes")
                    } else {
                        val missing = listOfNotNull(
                            "a pickup faculty".takeIf { criteria.origin == null },
                            "a destination".takeIf { criteria.destination == null },
                            "one departure time".takeIf { criteria.time == null }
                        )
                        Text("Add ${missing.joinToString(" and ")} to find rides.")
                    }
                }
            }
            if (criteria.complete) {
                when (matches) {
                    Resource.Loading -> item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
                    is Resource.Error -> item {
                        Text(matches.message, color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { onSearch(query) }) { Text("Retry search") }
                    }
                    is Resource.Success -> {
                        if (matches.data.isEmpty()) {
                            item { Text("No available rides match that window. Try another time.") }
                        }
                        items(matches.data, key = { it.id }) { ride ->
                            RideCard(ride, onClick = { onRideClick(ride) })
                        }
                    }
                }
            }
        }
    }
}
