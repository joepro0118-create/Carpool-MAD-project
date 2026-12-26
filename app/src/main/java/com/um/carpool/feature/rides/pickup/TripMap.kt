package com.um.carpool.feature.rides.pickup

import android.content.Context
import android.graphics.Point
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.maps.android.compose.CameraPositionState
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.um.carpool.R
import com.um.carpool.core.model.PickupPoint
import com.um.carpool.feature.cost_safety.data.GoogleRideRoutes
import com.um.carpool.feature.cost_safety.domain.MapPoint
import com.um.carpool.feature.cost_safety.domain.RideRoute
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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

@OptIn(ExperimentalLayoutApi::class)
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
    onPinSelected: ((PickupPoint) -> Unit)? = null,
    expanded: Boolean = false,
    onToggleExpanded: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val nightMode = LocalConfiguration.current.uiMode
    val properties = remember(context, nightMode) {
        MapProperties(
            isBuildingEnabled = true,
            isIndoorEnabled = false,
            mapStyleOptions = MapStyleOptions.loadRawResourceStyle(context, R.raw.trip_map)
        )
    }
    val placingPin = onPinSelected != null
    val center = pin ?: preview.origin ?: PickupPoint(3.1202, 101.6543)
    val camera = rememberCameraPositionState { position = pickupCamera(center, placingPin) }
    val tilted by remember(camera) { derivedStateOf { camera.position.tilt > 1f } }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    var mapSize by remember { mutableStateOf(IntSize.Zero) }
    val padding = minOf((58 * density).roundToInt(), minOf(mapSize.width, mapSize.height) / 4)
    val path = remember(preview.route) { preview.route?.points.orEmpty().map { LatLng(it.latitude, it.longitude) } }
    val pickup = pin ?: preview.origin
    val fixedPoints = remember(pickup, preview.destination, path) {
        listOfNotNull(pickup?.latLng(), preview.destination?.latLng()) + path
    }
    val visiblePoints = fixedPoints + people.mapNotNull { it.point?.latLng() }
    var loaded by remember { mutableStateOf(false) }
    var slow by remember { mutableStateOf(false) }

    LaunchedEffect(loaded) {
        if (!loaded) {
            delay(8_000)
            slow = true
        }
    }
    LaunchedEffect(loaded, fixedPoints, focus, placingPin, mapSize == IntSize.Zero) {
        if (!loaded || mapSize == IntSize.Zero) return@LaunchedEffect
        when {
            placingPin -> camera.position = pickupCamera(focus ?: draft ?: center, flat = true)
            fixedPoints.size > 1 -> camera.fit(fixedPoints, padding, perspective = true)
            else -> camera.position = pickupCamera(center, flat = false)
        }
    }

    val wheelZoom = if (loaded) {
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

    Box(
        modifier.fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .onSizeChanged { mapSize = it }
            .then(wheelZoom)
    ) {
        GoogleMap(
            modifier = Modifier.fillMaxSize().testTag("trip_google_map"),
            cameraPositionState = camera,
            properties = properties,
            onMapLoaded = { loaded = true },
            onMapClick = { point -> if (loaded) onPinSelected?.invoke(PickupPoint(point.latitude, point.longitude)) },
            uiSettings = MapUiSettings(
                mapToolbarEnabled = false,
                zoomControlsEnabled = false,
                tiltGesturesEnabled = !placingPin,
                rotationGesturesEnabled = !placingPin
            )
        ) {
            if (path.isNotEmpty()) {
                Polyline(points = path, color = Color(0x423268AF), width = 11f * density)
                Polyline(points = path, color = Color.White, width = 8f * density, zIndex = 1f)
                Polyline(points = path, color = PickupBlue, width = 5f * density, zIndex = 2f)
            }
            (draft ?: pickup)?.let { point ->
                Marker(
                    state = markerState(point),
                    title = if (draft == null) "Pickup · $originName" else "New pickup point",
                    icon = remember(density) { tripMarker(PickupBlue, density) },
                    zIndex = 3f
                )
            }
            preview.destination?.let { point ->
                Marker(
                    state = markerState(point),
                    title = "Destination · $destinationName",
                    icon = remember(density) { tripMarker(DestinationCoral, density) },
                    zIndex = 3f
                )
            }
            people.forEach { person ->
                person.point?.let { point ->
                    key(person.id) {
                        val color = if (person.id == userId) OwnLocationBlue else SharedLocationGreen
                        Marker(
                            markerState(point),
                            title = if (person.id == userId) "You" else person.name,
                            snippet = person.updatedAt?.let { "Updated ${pickupTimeText(it)}" },
                            icon = remember(color, density) { tripMarker(color, density, live = true) },
                            anchor = Offset(0.5f, 0.5f),
                            zIndex = 4f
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
        }
        if (loaded && expanded && pickup != null && preview.destination != null) {
            Row(
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 30.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MapStopButton("Pickup", PickupBlue) {
                    scope.launch { camera.focusOn(pickup) }
                }
                MapStopButton("Destination", DestinationCoral) {
                    scope.launch { camera.focusOn(preview.destination) }
                }
            }
        }
        if (!placingPin) {
            FlowRow(
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
                maxItemsInEachRow = if (mapSize.height < 185 * density) 3 else 1,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (loaded) {
                    MapButton(
                        onClick = {
                            val position = camera.position
                            val target = CameraPosition.builder(position)
                                .tilt(if (tilted) 0f else 48f)
                                .bearing(if (tilted) 0f else position.bearing)
                                .build()
                            scope.launch { camera.animate(CameraUpdateFactory.newCameraPosition(target), 450) }
                        }
                    ) {
                        Text(if (tilted) "2D" else "3D", style = MaterialTheme.typography.labelLarge)
                    }
                    if (visiblePoints.isNotEmpty()) {
                        MapButton(onClick = {
                            scope.launch { camera.fit(visiblePoints, padding, perspective = false) }
                        }) {
                            Icon(Icons.Rounded.CenterFocusStrong, contentDescription = "Show all")
                        }
                    }
                }
                if (onToggleExpanded != null) {
                    MapButton(onClick = onToggleExpanded) {
                        Icon(
                            if (expanded) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                            contentDescription = if (expanded) "Collapse map" else "Expand map"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MapStopButton(label: String, color: Color, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 4.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Place, null, Modifier.size(18.dp), tint = color)
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun MapButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(48.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 4.dp
    ) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
private fun markerState(point: PickupPoint): MarkerState {
    val position = point.latLng()
    val state = remember { MarkerState(position = position) }
    SideEffect { state.position = position }
    return state
}

private fun pickupCamera(point: PickupPoint, flat: Boolean): CameraPosition =
    if (flat) CameraPosition.fromLatLngZoom(point.latLng(), 17.5f)
    else CameraPosition(point.latLng(), 17.5f, 52f, 0f)

private suspend fun CameraPositionState.focusOn(point: PickupPoint) {
    animate(CameraUpdateFactory.newCameraPosition(pickupCamera(point, flat = false)), 650)
}

private suspend fun CameraPositionState.fit(points: List<LatLng>, padding: Int, perspective: Boolean) {
    val first = points.firstOrNull() ?: return
    if (points.all { it == first }) {
        position = CameraPosition(first, 17.5f, if (perspective) 48f else 0f, 0f)
        return
    }

    val bounds = LatLngBounds.builder().apply { points.forEach(::include) }.build()
    // Wait for the SDK to finish fitting both endpoints before reading the new center and zoom.
    animate(CameraUpdateFactory.newLatLngBounds(bounds, padding), 380)
    if (perspective) {
        val overview = CameraPosition(bounds.center, position.zoom, 44f, 0f)
        animate(CameraUpdateFactory.newCameraPosition(overview), 360)
    }
}

internal fun PickupPoint.mapPoint() = MapPoint(latitude, longitude)

private fun PickupPoint.latLng() = LatLng(latitude, longitude)
internal fun MapPoint.pickupPoint() = PickupPoint(latitude, longitude)
