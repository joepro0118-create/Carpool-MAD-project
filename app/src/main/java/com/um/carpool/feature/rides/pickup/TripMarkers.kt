package com.um.carpool.feature.rides.pickup

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory

internal val PickupBlue = Color(0xFF1458EA)
internal val DestinationCoral = Color(0xFFE44735)
internal val OwnLocationBlue = Color(0xFF087BBB)
internal val SharedLocationGreen = Color(0xFF008566)

/** Draw at display density so the pin tip stays at the actual coordinate at every map zoom. */
internal fun tripMarker(color: Color, density: Float, live: Boolean = false): BitmapDescriptor {
    val height = if (live) 32 else 48
    val bitmap = Bitmap.createBitmap((40 * density).toInt(), (height * density).toInt(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.scale(density, density)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color.toArgb() }

    if (live) {
        paint.alpha = 52
        canvas.drawCircle(20f, 16f, 16f, paint)
        paint.color = android.graphics.Color.WHITE
        canvas.drawCircle(20f, 16f, 10f, paint)
        paint.color = color.toArgb()
        canvas.drawCircle(20f, 16f, 7f, paint)
    } else {
        val pin = Path().apply {
            moveTo(20f, 46f)
            cubicTo(16f, 38f, 3f, 30f, 3f, 19f)
            cubicTo(3f, -3.5f, 37f, -3.5f, 37f, 19f)
            cubicTo(37f, 30f, 24f, 38f, 20f, 46f)
            close()
        }
        paint.color = android.graphics.Color.WHITE
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3.5f
        paint.strokeJoin = Paint.Join.ROUND
        paint.setShadowLayer(2f, 0f, 1f, 0x660D2548)
        canvas.drawPath(pin, paint)
        paint.clearShadowLayer()
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            12f, 3f, 26f, 45f,
            intArrayOf(
                lerp(color, Color.White, 0.21f).toArgb(),
                color.toArgb(),
                lerp(color, Color.Black, 0.27f).toArgb()
            ),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(pin, paint)
        paint.shader = null
        canvas.drawCircle(20f, 19f, 7f, paint)
    }
    return BitmapDescriptorFactory.fromBitmap(bitmap)
}
