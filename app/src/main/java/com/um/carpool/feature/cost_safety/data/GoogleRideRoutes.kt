package com.um.carpool.feature.cost_safety.data

import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.os.Build
import com.um.carpool.BuildConfig
import com.um.carpool.feature.cost_safety.domain.MapPoint
import com.um.carpool.feature.cost_safety.domain.RideRoute
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal class GoogleRideRoutes(
    private val context: Context,
    private val apiKey: String = BuildConfig.ROUTES_API_KEY
) {
    val isConfigured: Boolean get() = apiKey.isNotBlank()

    suspend fun load(pickup: String, destination: String, pickupPoint: MapPoint? = null): RideRoute = withContext(Dispatchers.IO) {
        check(isConfigured) { "Google Routes is unavailable. Enter the road distance manually." }
        val body = JSONObject()
            .put("origin", if (pickupPoint == null) JSONObject().put("address", pickup) else {
                val coordinates = JSONObject().put("latitude", pickupPoint.latitude)
                    .put("longitude", pickupPoint.longitude)
                JSONObject().put("location", JSONObject().put("latLng", coordinates))
            })
            .put("destination", JSONObject().put("address", destination))
            .put("travelMode", "DRIVE")
            .put("routingPreference", "TRAFFIC_UNAWARE")
            .put("regionCode", "MY")

        val connection = URL("https://routes.googleapis.com/directions/v2:computeRoutes")
            .openConnection() as HttpsURLConnection
        try {
            connection.requestMethod = "POST"
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8_000
            connection.readTimeout = 10_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setRequestProperty("X-Goog-Api-Key", apiKey)
            connection.setRequestProperty("X-Android-Package", context.packageName)
            connection.setRequestProperty("X-Android-Cert", signingCertificateFingerprint())
            connection.setRequestProperty("X-Goog-FieldMask", "routes.distanceMeters,routes.polyline.encodedPolyline")
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            if (status !in 200..299) {
                throw IOException("Google Routes could not load this route (HTTP $status).")
            }
            val json = connection.inputStream.bufferedReader().use { it.readText() }
            parseRideRoute(json)
        } finally {
            connection.disconnect()
        }
    }

    @Suppress("DEPRECATION") // Run the API 26-compatible lookup on the I/O dispatcher.
    suspend fun findPoint(address: String): MapPoint? = withContext(Dispatchers.IO) {
        if (address.isBlank() || !Geocoder.isPresent()) return@withContext null
        try {
            Geocoder(context, Locale.forLanguageTag("en-MY")).getFromLocationName(address, 1)
                ?.firstOrNull()?.takeIf { it.hasLatitude() && it.hasLongitude() }
                ?.let { MapPoint(it.latitude, it.longitude) }
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun signingCertificateFingerprint(): String {
        val certificate = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo?.apkContentsSigners?.firstOrNull()
        } else {
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
                .signatures?.firstOrNull()
        }
        checkNotNull(certificate) { "The application signing certificate is unavailable." }
        return MessageDigest.getInstance("SHA-1").digest(certificate.toByteArray())
            .joinToString("") { String.format(Locale.US, "%02X", it.toInt() and 0xFF) }
    }
}

internal fun parseRideRoute(json: String): RideRoute {
    val route = JSONObject(json).optJSONArray("routes")?.optJSONObject(0)
        ?: throw IOException("No driving route was found. Check the two addresses.")
    val distance = route.getInt("distanceMeters")
    val points = decodePolyline(route.getJSONObject("polyline").getString("encodedPolyline"))
    return RideRoute(distance, points)
}

internal fun decodePolyline(encoded: String): List<MapPoint> = buildList {
    var index = 0
    var latitude = 0L
    var longitude = 0L

    fun nextOffset(): Long {
        var value = 0L
        var shift = 0
        while (true) {
            require(index < encoded.length && shift <= 30) { "Invalid route polyline." }
            val chunk = encoded[index++].code - 63
            require(chunk in 0..63) { "Invalid route polyline." }
            value = value or ((chunk and 31).toLong() shl shift)
            if (chunk < 32) return if (value and 1L == 0L) value shr 1 else (value shr 1).inv()
            shift += 5
        }
    }

    while (index < encoded.length) {
        latitude += nextOffset()
        longitude += nextOffset()
        add(MapPoint(latitude / 100_000.0, longitude / 100_000.0))
    }
}
