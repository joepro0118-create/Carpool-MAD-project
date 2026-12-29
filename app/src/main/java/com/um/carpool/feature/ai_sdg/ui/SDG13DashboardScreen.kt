package com.um.carpool.feature.ai_sdg.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material3.Icon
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.um.carpool.core.common.Resource
import com.um.carpool.core.ui.BrandCard
import com.um.carpool.core.ui.SectionCard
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
        modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        when (impact) {
            Resource.Loading -> item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            is Resource.Error -> item {
                SectionCard {
                    Text(impact.message, style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = onRetry) { Text("Retry impact") }
                }
            }
            is Resource.Success -> {
                item {
                    val kg = impact.data.personalKg
                    BrandCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Eco, null)
                            Text("Lifetime impact", style = MaterialTheme.typography.titleMedium)
                        }
                        Text("${formatNumber(kg)} kg CO₂ avoided", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            "${formatNumber(CarbonCalculator.treeEquivalents(kg), 3)} tree equivalents",
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            "Based on US EPA's 60 kg CO₂ per urban tree seedling grown for 10 years.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.9f)
                        )
                    }
                }
                item {
                    SectionCard(title = "Inter-faculty leaderboard") {
                        if (impact.data.faculties.isEmpty()) {
                            Text(
                                "Faculty rankings appear after completed shared rides are credited.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        impact.data.faculties.forEachIndexed { index, entry ->
                            val top = impact.data.faculties.first().kilograms.toDouble()
                            val fraction = if (top > 0) (entry.kilograms.toDouble() / top).toFloat() else 0f
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${index + 1}. ${entry.faculty}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                Text("${formatNumber(entry.kilograms)} kg CO₂", style = MaterialTheme.typography.labelLarge)
                            }
                            LinearProgressIndicator(
                                progress = { fraction.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            )
                        }
                    }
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

    SectionCard(title = "Estimate a trip") {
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
            Text(
                "Estimated trip savings ${formatNumber(kg, 3)} kg CO₂",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

private val DISTANCE_INPUT = Regex("""\d*([.,]\d{0,3})?""")

private fun formatNumber(value: Number, digits: Int = 2): String =
    NumberFormat.getNumberInstance().apply {
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }.format(value)
