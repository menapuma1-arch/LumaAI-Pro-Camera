package com.lumaai.camera.util

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.atan2

/**
 * Computes real device roll angle in degrees (-90..+90) from accelerometer for the live horizon leveler.
 */
class HorizonSensorManager(
    context: Context,
    private val onRollAngleChanged: (Float) -> Unit
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelerometer: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private var smoothedAngle = 0f

    fun start() {
        accelerometer?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        event ?: return
        val x = event.values[0]
        val y = event.values[1]
        // Compute tilt relative to upright portrait orientation
        val angleRad = atan2(x.toDouble(), y.toDouble())
        val angleDeg = Math.toDegrees(angleRad).toFloat().coerceIn(-90f, 90f)
        smoothedAngle = smoothedAngle * 0.80f + angleDeg * 0.20f
        onRollAngleChanged(smoothedAngle)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
