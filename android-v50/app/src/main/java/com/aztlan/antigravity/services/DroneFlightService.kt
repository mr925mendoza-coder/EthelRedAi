package com.aztlan.antigravity.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.aztlan.antigravity.data.mavlink.DroneTelemetryManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class DroneFlightService : Service() {

    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.IO + serviceJob)
    private lateinit var telemetryManager: DroneTelemetryManager
    private var wakeLock: PowerManager.WakeLock? = null

    companion object {
        const val CHANNEL_ID = "DroneFlightChannel"
        const val NOTIFICATION_ID = 1337
        const val ACTION_START_SERVICE = "START_FLIGHT_SERVICE"
        const val ACTION_STOP_SERVICE = "STOP_FLIGHT_SERVICE"
    }

    override fun onCreate() {
        super.onCreate()
        telemetryManager = DroneTelemetryManager(this)
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK, "AiAntiGravity::FlightWakeLock"
        ).apply {
            acquire(3 * 60 * 60 * 1000L) // 3-hour safety timeout
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_SERVICE -> {
                startForeground(NOTIFICATION_ID, createNotification("Telemetry Active - Connected"))
                serviceScope.launch { telemetryManager.connectUsbRadio() }
            }
            ACTION_STOP_SERVICE -> {
                telemetryManager.disconnect()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun createNotification(statusText: String): Notification {
        val channel = NotificationChannel(CHANNEL_ID, "AntiGravity Flight Telemetry", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Ai AntiGravity Master GCS")
            .setContentText(statusText)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        serviceJob.cancel()
        wakeLock?.let { if (it.isHeld) it.release() }
        telemetryManager.shutdown()
    }
}
