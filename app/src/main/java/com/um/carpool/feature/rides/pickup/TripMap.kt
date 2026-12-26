package com.um.carpool.feature.rides.pickup

import android.content.Context
import android.graphics.Point
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.CameraPositionState
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.um.carpool.core.model.PickupPoint
import com.um.carpool.feature.cost_safety.data.GoogleRideRoutes
import com.um.carpool.feature.cost_safety.domain.MapPoint
import com.um.carpool.feature.cost_safety.domain.RideRoute
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

internal data class TripRoutePreview(
    val route: RideRoute? = null,
    val origin: PickupPoint? = null,
    val destination: PickupPoint? = null,
    val loading: Boolean = false
)

internal fun campusPickupAddress(faculty: String): String {
    val name = when (faculty) {
        "FSKTM" -> "Faculty of Computer Science and Information Technology"
        "Engineering", "Law", "Science" -> "Faculty of $faculty"
        "Business" -> "Faculty of Business and Economics"
        else -> faculty
    }
    return "$name, Universiti Malaya, Kuala Lumpur, Malaysia"
}

internal fun tripDestinationAddress(destination: String): String = when {
    destination.startsWith("KK") -> "$destination, Universiti Malaya, Kuala Lumpur, Malaysia"
    destination == "Section 17" -> "Section 17, Petaling Jaya, Malaysia"
    else -> "$destination, Kuala Lumpur, Malaysia"
}

@Composable
internal fun rememberTripRoute(
    context: Context,
    enabled: Boolean,
    origin: String,
    destination: String,
    pin: PickupPoint?,
    retry: Int
): State<TripRoutePreview> {
    val routes = remember(context) { GoogleRideRoutes(context) }
    return produceState(TripRoutePreview(), routes, enabled, origin, destination, pin, retry) {
        value = TripRoutePreview(loading = enabled)
        if (!enabled) return@produceState
        val result = try {
            if (routes.isConfigured) routes.load(origin, destination, pin?.mapPoint()) else null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        if (result != null) {
            value = TripRoutePreview(result, pin ?: result.points.first().pickupPoint(), result.points.last().pickupPoint())
        } else {
            value = coroutineScope {
                val start = async { pin ?: routes.findPoint(origin)?.pickupPoint() }
                val end = async { routes.findPoint(destination)?.pickupPoint() }
                TripRoutePreview(origin = start.await(), destination = end.await())
            }
        }
    }
}

@Composable
internal fun TripMap(
    originName: String,
    destinationName: String,
    pin: PickupPoint?,
    draft: PickupPoint?,
    focus: PickupPoint?,
    preview: TripRoutePreview,
    people: List<PickupPerson>,
    userId: String,
    modifier: Modifier = Modifier,
    onPinSelected: ((PickupPoint) -> Unit)?
) {
    val center = pin ?: preview.origin ?: PickupPoint(3.1202, 101.6543)
    val camera = rememberCameraPositionState { position = CameraPosition.fromLatLngZoom(center.latLng(), 16f) }
    val padding = with(LocalDensity.current) { 40.dp.roundToPx() }
    val path = remember(preview.route) { preview.route?.points.orEmpty().map { LatLng(it.latitude, it.longitude) } }
    val pickup = pin ?: preview.origin
    val fixedPoints = listOfNotNull(pickup?.latLng(), preview.destination?.latLng()) + path
    val visiblePoints = fixedPoints + people.mapNotNull { it.point?.latLng() }
    var loaded by remember { mutableStateOf(false) }
    var slow by remember { mutableStateOf(false) }
    val lineColor = MaterialTheme.colorScheme.primary

    LaunchedEffect(loaded) {
        if (!loaded) {
            delay(8_000)
            slow = true
        }
    }
    LaunchedEffect(pin, focus) {
        (focus ?: pin)?.let { camera.position = CameraPosition.fromLatLngZoom(it.latLng(), 16f) }
    }
    LaunchedEffect(preview, loaded) {
        if (loaded && (preview.origin != null || preview.destination != null)) {
            camera.fit(fixedPoints, padding)
        }
    }

    val wheelZoom = if (loaded && onPinSelected != null) {
        Modifier.pointerInput(camera) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.type != PointerEventType.Scroll) continue
                    val pointer = event.changes.firstOrNull { !it.isConsumed } ?: continue
                    val zoomBy = -pointer.scrollDelta.y.coerceIn(-4f, 4f) * 0.35f
                    if (zoomBy == 0f) continue
                    val focusPoint = Point(pointer.position.x.roundToInt(), pointer.position.y.roundToInt())
                    camera.move(CameraUpdateFactory.zoomBy(zoomBy, focusPoint))
                    pointer.consume()
                }
            }
        }
    } else Modifier

    Box(modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).then(wheelZoom)) {
        GoogleMap(
            modifier = Modifier.fillMaxSize().testTag("trip_google_map"),
            cameraPositionState = camera,
            onMapLoaded = { loaded = true },
            onMapClick = { point -> if (loaded) onPinSelected?.invoke(PickupPoint(point.latitude, point.longitude)) },
            uiSettings = MapUiSettings(
                mapToolbarEnabled = false,
                zoomControlsEnabled = false,
                tiltGesturesEnabled = false
            )
        ) {
            if (path.isNotEmpty()) Polyline(points = path, color = lineColor, width = 9f)
            (draft ?: pickup)?.let { point ->
                Marker(markerState(point), title = if (draft == null) "Pickup · $originName" else "New pickup point")
            }
            preview.destination?.let { point ->
                Marker(
                    markerState(point), title = "Destination · $destinationName",
                    icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_BLUE)
                )
            }
            people.forEach { person ->
                person.point?.let { point ->
                    key(person.id) {
                        Marker(
                            markerState(point),
                            title = if (person.id == userId) "You" else person.name,
                            snippet = person.updatedAt?.let { "Updated ${pickupTimeText(it)}" },
                            icon = BitmapDescriptorFactory.defaultMarker(
                                if (person.id == userId) BitmapDescriptorFactory.HUE_AZURE else BitmapDescriptorFactory.HUE_GREEN
                            )
                        )
                    }
                }
            }
        }
        if (!loaded) {
            Surface(
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface
            ) {
                Text(
                    if (slow) "Map is taking longer to load" else "Loading map…",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        } else if (visiblePoints.isNotEmpty() && onPinSelected == null) {
            FilledTonalButton(
                onClick = { camera.fit(visiblePoints, padding) },
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
            ) {
                Text("Show all")
            }
        }
    }
}

@Composable
private fun markerState(point: PickupPoint): MarkerState {
    val position = point.latLng()
    val state = remember { MarkerState(position = position) }
    SideEffect { state.position = position }
    return state
}

private fun CameraPositionState.fit(points: List<LatLng>, padding: Int) {
    val distinct = points.distinct()
    if (distinct.size < 2) {
        distinct.firstOrNull()?.let { position = CameraPosition.fromLatLngZoom(it, 16f) }
    } else {
        val bounds = LatLngBounds.builder()
        distinct.forEach(bounds::include)
        move(CameraUpdateFactory.newLatLngBounds(bounds.build(), padding))
    }
}

internal fun PickupPoint.mapPoint() = MapPoint(latitude, longitude)

private fun PickupPoint.latLng() = LatLng(latitude, longitude)
private fun MapPoint.pickupPoint() = PickupPoint(latitude, longitude)
