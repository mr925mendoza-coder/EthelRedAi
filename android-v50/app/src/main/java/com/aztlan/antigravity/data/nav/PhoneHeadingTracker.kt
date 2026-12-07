package com.aztlan.antigravity.data.nav

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Phone compass/orientation source. Uses Android's fused rotation-vector sensor when available. */
object PhoneHeadingTracker : SensorEventListener {
    data class Heading(val trueNorthDeg: Double, val accuracy: Int, val timestampMs: Long)
    private val _heading = MutableStateFlow<Heading?>(null)
    val heading: StateFlow<Heading?> = _heading.asStateFlow()
    @Volatile private var manager: SensorManager? = null
    @Volatile private var declinationDeg = 0f

    @Synchronized fun start(context: Context) {
        if (manager != null) return
        val app = context.applicationContext
        val sm = app.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        val sensor = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: return
        manager = sm
        updateDeclination(app)
        sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
    }

    @Synchronized fun stop() {
        manager?.unregisterListener(this)
        manager = null
    }

    private fun updateDeclination(context: Context) {
        try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val loc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (loc != null) updateDeclination(loc.latitude, loc.longitude, loc.altitude)
        } catch (_: SecurityException) { }
    }

    fun updateDeclination(latitude: Double, longitude: Double, altitudeM: Double = 0.0) {
        val field = android.hardware.GeomagneticField(
            latitude.toFloat(), longitude.toFloat(), altitudeM.toFloat(), System.currentTimeMillis()
        )
        declinationDeg = field.declination
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ROTATION_VECTOR && event.sensor.type != Sensor.TYPE_GAME_ROTATION_VECTOR) return
        val matrix = FloatArray(9)
        val orientation = FloatArray(3)
        SensorManager.getRotationMatrixFromVector(matrix, event.values)
        SensorManager.getOrientation(matrix, orientation)
        val magnetic = Math.toDegrees(orientation[0].toDouble())
        val trueHeading = ((magnetic + declinationDeg + 360.0) % 360.0)
        _heading.value = Heading(trueHeading, event.accuracy, System.currentTimeMillis())
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        _heading.value?.let { _heading.value = it.copy(accuracy = accuracy) }
    }
}
