package com.mulyu.controller.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.mulyu.controller.MainActivity
import com.mulyu.controller.R
import com.mulyu.controller.core.pad.DpadDirection
import com.mulyu.controller.core.pad.PadButton
import com.mulyu.controller.core.pad.PadState
import com.mulyu.controller.core.pad.StickVector
import com.mulyu.controller.shizuku.ShizukuGamepadBackend

/** Floating landscape gamepad. Each control is a small window so the game remains touchable elsewhere. */
class OverlayService : Service() {

    companion object {
        private const val CHANNEL_ID = "overlay"
        private const val NOTIFICATION_ID = 1
        const val ACTION_STOP = "com.mulyu.controller.action.STOP_OVERLAY"
    }

    private lateinit var windowManager: WindowManager
    private lateinit var backend: ShizukuGamepadBackend
    private val controlViews = mutableListOf<View>()
    private var handleView: View? = null
    private var captureEnabled = true

    private var leftStick = StickVector.CENTER
    private var rightStick = StickVector.CENTER
    private var dpad = DpadDirection.NONE
    private var leftTrigger = 0f
    private var rightTrigger = 0f
    private val heldButtons = mutableSetOf<PadButton>()

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        backend = ShizukuGamepadBackend(applicationContext).also { it.start() }
        startForegroundCompat(buildNotification())
        addControls()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) stopSelf()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        (controlViews + listOfNotNull(handleView)).forEach { runCatching { windowManager.removeView(it) } }
        controlViews.clear()
        handleView = null
        backend.stop()
        super.onDestroy()
    }

    private fun addControls() {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val margin = dp(14)
        val stickSize = dp(142)
        val buttonSize = dp(54)
        val smallButton = dp(48)
        val clusterGap = dp(58)

        // Left side: analog stick and eight-way D-pad.
        val left = StickView(this).also { view ->
            view.onStickChanged = { leftStick = it; publish() }
        }
        addControlView(left, stickSize, stickSize, Gravity.BOTTOM or Gravity.START, margin, margin)

        val directionPad = DpadView(this).also { view ->
            view.onDirectionChanged = { dpad = it; publish() }
        }
        addControlView(directionPad, dp(112), dp(112), Gravity.CENTER_VERTICAL or Gravity.START, dp(178), 0)

        // Right side: right analog stick and ABXY cluster.
        val right = StickView(this).also { view ->
            view.onStickChanged = { rightStick = it; publish() }
        }
        addControlView(right, stickSize, stickSize, Gravity.BOTTOM or Gravity.END, dp(190), margin)

        addFaceButton(PadButton.Y, "Y", buttonSize, margin + clusterGap, margin + clusterGap * 2)
        addFaceButton(PadButton.A, "A", buttonSize, margin + clusterGap, margin)
        addFaceButton(PadButton.X, "X", buttonSize, margin, margin + clusterGap)
        addFaceButton(PadButton.B, "B", buttonSize, margin + clusterGap * 2, margin + clusterGap)

        // Shoulder buttons and analog triggers along the top edge.
        addFaceButton(PadButton.L1, "LB", smallButton, dp(14), dp(14), Gravity.TOP or Gravity.START)
        addFaceButton(PadButton.R1, "RB", smallButton, dp(14), dp(14), Gravity.TOP or Gravity.END)

        val lt = TriggerView(this, "LT").also { it.onValueChanged = { value -> leftTrigger = value; publish() } }
        addControlView(lt, dp(52), dp(104), Gravity.TOP or Gravity.START, dp(76), dp(10))
        val rt = TriggerView(this, "RT").also { it.onValueChanged = { value -> rightTrigger = value; publish() } }
        addControlView(rt, dp(52), dp(104), Gravity.TOP or Gravity.END, dp(76), dp(10))

        // Centre system buttons.
        addFaceButton(PadButton.SELECT, "BACK", dp(52), dp(70), dp(14), Gravity.CENTER)
        addFaceButton(PadButton.START, "START", dp(52), dp(14), dp(14), Gravity.CENTER)

        // Clickable stick buttons (L3/R3).
        addFaceButton(PadButton.THUMB_L, "L3", dp(42), dp(150), dp(18), Gravity.BOTTOM or Gravity.START)
        addFaceButton(PadButton.THUMB_R, "R3", dp(42), dp(340), dp(18), Gravity.BOTTOM or Gravity.END)

        val handle = ToggleHandleView(this).also { it.onToggle = { toggleCapture() } }
        addOverlayWindow(handle, dp(30), dp(30), Gravity.TOP or Gravity.CENTER_HORIZONTAL, 0, dp(8))
        handleView = handle
    }

    private fun addFaceButton(
        button: PadButton,
        label: String,
        size: Int,
        marginX: Int,
        marginY: Int,
        gravity: Int = Gravity.BOTTOM or Gravity.END,
    ) {
        val view = OverlayButtonView(this, label).also { v ->
            v.onPressedChanged = { pressed ->
                if (pressed) heldButtons.add(button) else heldButtons.remove(button)
                publish()
            }
        }
        addControlView(view, size, size, gravity, marginX, marginY)
    }

    private fun addControlView(view: View, width: Int, height: Int, gravity: Int, marginX: Int, marginY: Int) {
        addOverlayWindow(view, width, height, gravity, marginX, marginY)
        controlViews += view
    }

    private fun addOverlayWindow(view: View, width: Int, height: Int, gravity: Int, marginX: Int, marginY: Int) {
        val params = WindowManager.LayoutParams(
            width, height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            this.gravity = gravity
            x = marginX
            y = marginY
        }
        windowManager.addView(view, params)
    }

    private fun toggleCapture() {
        captureEnabled = !captureEnabled
        controlViews.forEach { it.visibility = if (captureEnabled) View.VISIBLE else View.GONE }
        if (!captureEnabled) {
            leftStick = StickVector.CENTER
            rightStick = StickVector.CENTER
            dpad = DpadDirection.NONE
            leftTrigger = 0f
            rightTrigger = 0f
            heldButtons.clear()
            publish()
        }
    }

    private fun publish() {
        backend.sendPadState(
            PadState(
                buttons = heldButtons.toSet(),
                leftStick = leftStick,
                rightStick = rightStick,
                leftTrigger = leftTrigger,
                rightTrigger = rightTrigger,
                dpad = dpad,
            ),
        )
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else startForeground(NOTIFICATION_ID, notification)
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.overlay_notification_channel), NotificationManager.IMPORTANCE_LOW),
            )
        }
        val contentIntent = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stopIntent = PendingIntent.getService(
            this, 0, Intent(this, OverlayService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.overlay_notification_title))
            .setContentText(getString(R.string.overlay_notification_text))
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(contentIntent)
            .addAction(Notification.Action.Builder(null, getString(R.string.overlay_notification_stop), stopIntent).build())
            .setOngoing(true)
            .build()
    }
}
