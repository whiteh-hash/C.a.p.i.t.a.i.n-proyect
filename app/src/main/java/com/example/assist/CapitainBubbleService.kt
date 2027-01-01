package com.example.assist

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.system.CapitainTileService
import com.example.system.CapitainWidgetProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

/**
 * Foreground overlay service displaying a draggable floating Capitán bubble.
 * Never activates the microphone passively — tapping the bubble opens Capitán
 * and triggers voice recognition only upon that explicit user tap.
 */
class CapitainBubbleService : Service() {

    private var windowManager: WindowManager? = null
    private var bubbleView: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        windowManager = getSystemService(WINDOW_SERVICE) as? WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopBubbleService()
            return START_NOT_STICKY
        }

        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (!Settings.canDrawOverlays(this)) {
            stopBubbleService()
            return START_NOT_STICKY
        }

        showBubbleIfNeeded()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        removeBubble()
        _isRunning.value = false
        super.onDestroy()
    }

    private fun stopBubbleService() {
        removeBubble()
        _isRunning.value = false
        CapitainWidgetProvider.refreshAll(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun showBubbleIfNeeded() {
        if (bubbleView != null) {
            _isRunning.value = true
            return
        }
        val wm = windowManager ?: return
        val sizePx = dp(BUBBLE_SIZE_DP)
        val initialX = (resources.displayMetrics.widthPixels - sizePx - dp(16)).coerceAtLeast(0)
        val initialY = (resources.displayMetrics.heightPixels / 3).coerceAtLeast(dp(80))

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initialX
            y = initialY
        }

        val bubble = createBubbleView(params, wm)
        val added = runCatching {
            wm.addView(bubble, params)
        }.isSuccess
        if (added) {
            bubbleView = bubble
            layoutParams = params
            _isRunning.value = true
            CapitainWidgetProvider.refreshAll(this)
        } else {
            stopBubbleService()
        }
    }

    private fun createBubbleView(
        params: WindowManager.LayoutParams,
        wm: WindowManager
    ): View {
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        val backgroundDrawable = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#E6090F18"))
            setStroke(dp(2), Color.parseColor("#FF38BDF8"))
        }

        val icon = ImageView(this).apply {
            setImageResource(R.drawable.ic_stat_capitain)
            setColorFilter(Color.parseColor("#FF38BDF8"))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val pad = dp(14)
            setPadding(pad, pad, pad, pad)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        return FrameLayout(this).apply {
            background = backgroundDrawable
            elevation = dpF(8)
            contentDescription = getString(R.string.cd_floating_bubble)
            isClickable = true
            isFocusable = true
            addView(
                icon,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER
                )
            )

            var startX = 0
            var startY = 0
            var downRawX = 0f
            var downRawY = 0f
            var dragged = false

            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = params.x
                        startY = params.y
                        downRawX = event.rawX
                        downRawY = event.rawY
                        dragged = false
                        true
                    }

                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - downRawX).toInt()
                        val dy = (event.rawY - downRawY).toInt()
                        if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                            dragged = true
                        }
                        if (dragged) {
                            val maxX = (resources.displayMetrics.widthPixels - params.width).coerceAtLeast(0)
                            val maxY = (resources.displayMetrics.heightPixels - params.height).coerceAtLeast(0)
                            params.x = (startX + dx).coerceIn(0, maxX)
                            params.y = (startY + dy).coerceIn(0, maxY)
                            runCatching { wm.updateViewLayout(view, params) }
                        }
                        true
                    }

                    MotionEvent.ACTION_UP -> {
                        if (!dragged) {
                            view.performClick()
                            openCapitainFromBubble()
                        }
                        true
                    }

                    else -> false
                }
            }
        }
    }

    private fun openCapitainFromBubble() {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
            putExtra(CapitainVoiceInteractionService.EXTRA_FROM_HOME_ASSIST, true)
            putExtra(CapitainTileService.EXTRA_START_VOICE, true)
        }
        runCatching { startActivity(launchIntent) }
    }

    private fun removeBubble() {
        val view = bubbleView ?: return
        bubbleView = null
        layoutParams = null
        runCatching { windowManager?.removeView(view) }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.bubble_service_channel),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            20,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = Intent(this, CapitainBubbleService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            21,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_capitain)
            .setContentTitle(getString(R.string.bubble_service_title))
            .setContentText(getString(R.string.bubble_service_text))
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openPending)
            .addAction(0, getString(R.string.bubble_service_stop), stopPending)
            .build()
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        resources.displayMetrics
    ).toInt()

    private fun dpF(value: Int): Float = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        resources.displayMetrics
    )

    companion object {
        const val CHANNEL_ID = "capitain_bubble_channel"
        const val NOTIFICATION_ID = 4103
        const val ACTION_STOP = "com.example.assist.ACTION_STOP_BUBBLE"
        private const val BUBBLE_SIZE_DP = 56

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()
    }
}
