package com.aztlan.antigravity.agentvision.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat

/**
 * The senses' continuous-voice toggle (EthelRedAi v46): a
 * foreground service that makes the microphone use visible and
 * keeps the request alive while the app is off-screen — and
 * NOTHING more.
 *
 * Through v45 this service owned its OWN SpeechRecognizer. The
 * dashboard owns one too, Android grants the recognizer to one
 * client, and the loser got ERROR_CLIENT (code 5) — the failure
 * in Mar's 2026-12-06 field film. From v46 there is exactly ONE
 * recognizer in the app (the dashboard's); this service flips
 * the SingleEar gate and the dashboard's ear obeys it. Recognized
 * words land in the dashboard's one command path, exactly where
 * its own mic results land.
 */
class VoiceListeningService : Service() {

    override fun onCreate() {
        super.onCreate()
        instance = this
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                SingleEar.setGateOpen(false)
                AgentRuntime.continuousVoiceEnabled.value = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                SingleEar.setPausedForSpeech(true)
            }
            ACTION_RESUME -> {
                SingleEar.setPausedForSpeech(false)
            }
            else -> {
                if (!hasMicrophonePermission()) {
                    AgentRuntime.reportStatus("Microphone permission is required for continuous voice mode.")
                    stopSelf()
                    return START_NOT_STICKY
                }
                startAsForeground()
                AgentRuntime.continuousVoiceEnabled.value = true
                SingleEar.setGateOpen(true)
            }
        }
        return START_STICKY
    }

    private fun hasMicrophonePermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun startAsForeground() {
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Ai Super Vision voice mode")
            .setContentText("Listening for your next spoken message")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Continuous voice", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Shows when Ai Super Vision is listening through the microphone"
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        SingleEar.setGateOpen(false)
        instance = null
        AgentRuntime.continuousVoiceEnabled.value = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "ai_super_vision_voice"
        private const val NOTIFICATION_ID = 4101
        private const val ACTION_STOP = "com.aztlan.antigravity.agentvision.action.STOP_VOICE"
        private const val ACTION_PAUSE = "com.aztlan.antigravity.agentvision.action.PAUSE_VOICE"
        private const val ACTION_RESUME = "com.aztlan.antigravity.agentvision.action.RESUME_VOICE"
        private var instance: VoiceListeningService? = null

        fun start(ctx: Context) {
            val intent = Intent(ctx, VoiceListeningService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(intent) else ctx.startService(intent)
        }

        fun stop(ctx: Context) {
            instance?.requestStop()
            if (instance == null) ctx.stopService(Intent(ctx, VoiceListeningService::class.java))
        }

        fun pauseForSpeech(ctx: Context) {
            // v46: the pause is a gate flip now (no service round
            // trip needed); the service's ACTION_PAUSE remains for
            // any external sender.
            SingleEar.setPausedForSpeech(true)
        }

        fun resumeAfterSpeech(ctx: Context) {
            SingleEar.setPausedForSpeech(false)
        }

        fun toggle(ctx: Context) {
            if (instance == null) start(ctx) else stop(ctx)
        }
    }

    private fun requestStop() {
        SingleEar.setGateOpen(false)
        AgentRuntime.continuousVoiceEnabled.value = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
}
