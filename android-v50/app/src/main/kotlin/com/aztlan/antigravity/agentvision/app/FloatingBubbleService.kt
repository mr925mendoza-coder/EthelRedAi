package com.aztlan.antigravity.agentvision.app

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.aztlan.antigravity.agentvision.core.CaptureBus

/**
 * The agent bubble — the way Gemini Live and ChatGPT keep the agent present over ANY app.
 * A small floating eye bubble the user can drag anywhere on screen. It rides on top of
 * other apps (system overlay permission, granted by the user in Settings). Tapping it
 * opens a mini panel: voice mode / Open app / STOP ALL. A tap starts or re-engages
 * native Android listening, so the user does not need to return to the full app UI.
 */
class FloatingBubbleService : Service() {

    private var wm: WindowManager? = null
    private var root: LinearLayout? = null
    private var panel: LinearLayout? = null
    private lateinit var params: WindowManager.LayoutParams

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (root == null) show()
        return START_STICKY
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun show() {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        val manager = getSystemService(WINDOW_SERVICE) as WindowManager
        wm = manager

        val bubble = TextView(this).apply {
            text = "👁"
            textSize = 26f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#FF3B30"))
                setStroke(3, Color.WHITE)
            }
            layoutParams = LinearLayout.LayoutParams(dp(60), dp(60))
        }

        val p = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#EE031033"))
            }
            visibility = View.GONE
            addView(Button(context).apply {
                text = "Start / stop continuous voice"
                setOnClickListener { VoiceListeningService.toggle(context) }
            })
            addView(Button(context).apply {
                text = "Open Ai Super Vision"
                setOnClickListener {
                    startActivity(
                        Intent(context, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            })
            addView(Button(context).apply {
                text = "STOP ALL"
                setTextColor(Color.parseColor("#FF4E52"))
                setOnClickListener {
                    AgentRuntime.stopAll(context)
                    stopSelf()
                }
            })
        }
        panel = p

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(bubble)
            addView(p)
        }
        root = container

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(120)
        }

        // Drag anywhere; a tap (barely moved) opens/closes the mini panel.
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        bubble.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    startX = params.x; startY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (kotlin.math.abs(dx) > 8 || kotlin.math.abs(dy) > 8) moved = true
                    params.x = startX + dx.toInt()
                    params.y = startY + dy.toInt()
                    runCatching { manager.updateViewLayout(container, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        // The bubble is the off-screen microphone shortcut.
                        VoiceListeningService.toggle(this@FloatingBubbleService)
                        p.visibility = if (p.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                        runCatching { manager.updateViewLayout(container, params) }
                    }
                    true
                }
                else -> false
            }
        }

        manager.addView(container, params)
        CaptureBus.bubbleActive.value = true
    }

    override fun onDestroy() {
        root?.let { runCatching { wm?.removeView(it) } }
        root = null
        CaptureBus.bubbleActive.value = false
        super.onDestroy()
    }

    companion object {
        fun start(ctx: android.content.Context) {
            ctx.startService(Intent(ctx, FloatingBubbleService::class.java))
        }

        fun stop(ctx: android.content.Context) {
            ctx.stopService(Intent(ctx, FloatingBubbleService::class.java))
        }
    }
}
