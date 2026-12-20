package com.um.carpool.feature.ai_sdg.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.um.carpool.core.common.Resource
import com.um.carpool.feature.ai_sdg.data.CarbonTrackerRepositoryImpl
import com.um.carpool.feature.ai_sdg.domain.CarbonCalculator
import com.um.carpool.feature.ai_sdg.domain.CarbonDashboard
import com.um.carpool.feature.ai_sdg.domain.CarbonTrackerRepository
import java.text.NumberFormat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

internal class CarbonDashboardViewModel(repository: CarbonTrackerRepository, userId: String) : ViewModel() {
    private val reload = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val impact = reload.flatMapLatest { repository.observeImpact(userId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Resource.Loading)

    fun retry() {
        reload.update { it + 1 }
    }
}

@Composable
fun SDG13DashboardRoute(userId: String) {
    val context = LocalContext.current.applicationContext
    val dashboard = viewModel<CarbonDashboardViewModel>(key = "carbon-$userId") {
        CarbonDashboardViewModel(CarbonTrackerRepositoryImpl(context), userId)
    }
    val impact by dashboard.impact.collectAsStateWithLifecycle()
    SDG13DashboardScreen(impact, dashboard::retry)
}

@Composable
fun SDG13DashboardScreen(impact: Resource<CarbonDashboard>, onRetry: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        when (impact) {
            Resource.Loading -> item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            is Resource.Error -> item {
                Text(impact.message)
                TextButton(onClick = onRetry) { Text("Retry impact") }
            }
            is Resource.Success -> {
                item {
                    val kg = impact.data.personalKg
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Lifetime impact", style = MaterialTheme.typography.titleMedium)
                            Text("${formatNumber(kg)} kg CO₂ avoided",
                                style = MaterialTheme.typography.headlineSmall)
                            Text("${formatNumber(CarbonCalculator.treeEquivalents(kg), 3)} tree equivalents")
                            Text("Uses the estimated annual CO₂ uptake of an urban tree.")
                        }
                    }
                }
                item { Text("Inter-faculty leaderboard", style = MaterialTheme.typography.titleLarge) }
                if (impact.data.faculties.isEmpty()) {
                    item { Text("Faculty rankings appear after completed shared rides are credited.") }
                }
                itemsIndexed(impact.data.faculties, key = { _, entry -> entry.faculty }) { index, entry ->
                    Text("${index + 1}. ${entry.faculty} · ${formatNumber(entry.kilograms)} kg CO₂")
                }
            }
        }
        item { TripCarbonEstimate() }
    }
}

@Composable
private fun TripCarbonEstimate() {
    var distance by rememberSaveable { mutableStateOf("") }
    var passengers by rememberSaveable { mutableStateOf("1") }
    val km = distance.replace(',', '.').toBigDecimalOrNull()?.takeIf { it.signum() >= 0 }
    val count = passengers.toIntOrNull()?.takeIf { it in 0..6 }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Estimate a trip", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            value = distance,
            onValueChange = { if (it.length <= 10 && DISTANCE_INPUT.matches(it)) distance = it },
            label = { Text("Road distance (km)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = passengers,
            onValueChange = { if (it.isEmpty() || it.length == 1 && it in "0".."6") passengers = it },
            label = { Text("Passengers (excluding driver)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        if (km != null && count != null) {
            val kg = CarbonCalculator.avoidedKg(km, count)
            Text("Estimated trip savings ${formatNumber(kg, 3)} kg CO₂",
                style = MaterialTheme.typography.titleMedium)
        }
    }
}

private val DISTANCE_INPUT = Regex("""\d*([.,]\d{0,3})?""")

private fun formatNumber(value: Number, digits: Int = 2): String =
    NumberFormat.getNumberInstance().apply {
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }.format(value)
