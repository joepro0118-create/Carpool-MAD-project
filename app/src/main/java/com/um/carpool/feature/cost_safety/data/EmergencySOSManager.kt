package com.um.carpool.feature.cost_safety.data

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.um.carpool.feature.cost_safety.domain.MapPoint
import com.um.carpool.feature.cost_safety.domain.RideMessages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

internal data class CurrentPosition(val point: MapPoint, val accuracyMeters: Int?)

internal class EmergencySOSManager(private val context: Context) {
    private fun permits(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun canLocate(): Boolean =
        permits(Manifest.permission.ACCESS_FINE_LOCATION) || permits(Manifest.permission.ACCESS_COARSE_LOCATION)

    suspend fun currentPosition(): CurrentPosition? {
        if (!canLocate()) return null
        val priority = if (permits(Manifest.permission.ACCESS_FINE_LOCATION)) {
            Priority.PRIORITY_HIGH_ACCURACY
        } else {
            Priority.PRIORITY_BALANCED_POWER_ACCURACY
        }
        val request = CurrentLocationRequest.Builder()
            .setPriority(priority)
            .setMaxUpdateAgeMillis(0)
            .setDurationMillis(10_000)
            .build()
        val cancellation = CancellationTokenSource()
        return try {
            val location = withTimeoutOrNull(11_000) {
                LocationServices.getFusedLocationProviderClient(context)
                    .getCurrentLocation(request, cancellation.token).await()
            } ?: return null
            CurrentPosition(
                MapPoint(location.latitude, location.longitude),
                location.accuracy.toInt().takeIf { location.hasAccuracy() }
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } finally {
            cancellation.cancel()
        }
    }

    fun openDialer(): Boolean = launch(dialerIntent())

    fun draftSms(message: String): Boolean = launch(smsIntent(message))

    fun share(message: String): Boolean = launch(
        Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, message)
        }, "Share trip details")
    )

    fun openDirections(link: String): Boolean = launch(Intent(Intent.ACTION_VIEW, Uri.parse(link)))

    private fun launch(intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    companion object {
        internal fun dialerIntent(): Intent =
            Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", RideMessages.securityNumber, null))

        internal fun smsIntent(message: String): Intent =
            Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", RideMessages.securityNumber, null))
                .putExtra("sms_body", message)
    }
}
