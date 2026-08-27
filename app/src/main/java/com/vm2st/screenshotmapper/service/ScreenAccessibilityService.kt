package com.vm2st.screenshotmapper.service

import android.accessibilityservice.AccessibilityService
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.vm2st.screenshotmapper.R
import com.vm2st.screenshotmapper.data.WireframeRepository
import com.vm2st.screenshotmapper.domain.UiNode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ScreenAccessibilityService : AccessibilityService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private var overlayButton: Button? = null
    private var controlsReceiverRegistered = false
    private val controlsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ACTION_QUICK_CONTROLS_CHANGED) applyQuickControlsState()
        }
    }
    private lateinit var repository: WireframeRepository

    override fun onServiceConnected() {
        instance = this
        repository = WireframeRepository(applicationContext)
        createNotificationChannel()
        registerControlsReceiver()
        applyQuickControlsState()
        refreshTree()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) { refreshTree() }
    override fun onInterrupt() = Unit

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_QUICK_CAPTURE) quickCapture()
        return START_STICKY
    }

    override fun onDestroy() {
        removeOverlayButton()
        NotificationManagerCompat.from(this).cancel(NOTIFICATION_ID)
        if (controlsReceiverRegistered) runCatching { unregisterReceiver(controlsReceiver) }
        if (instance === this) instance = null
        super.onDestroy()
    }

    private fun registerControlsReceiver() {
        if (controlsReceiverRegistered) return
        val filter = IntentFilter(ACTION_QUICK_CONTROLS_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(controlsReceiver, filter, RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(controlsReceiver, filter)
        controlsReceiverRegistered = true
    }

    private fun quickControlsEnabled(): Boolean = getSharedPreferences(PREFS_QUICK_CONTROLS, MODE_PRIVATE)
        .getBoolean(KEY_QUICK_CONTROLS_ENABLED, true)

    private fun applyQuickControlsState() {
        if (quickControlsEnabled()) {
            showCaptureNotification()
            showOverlayButton()
        } else {
            removeOverlayButton()
            NotificationManagerCompat.from(this).cancel(NOTIFICATION_ID)
        }
    }

    private fun refreshTree() { _nodes.value = captureNodes() }

    private fun captureNodes(): List<UiNode> {
        val root = rootInActiveWindow ?: return emptyList()
        return buildList { traverse(root, 0, this) }
    }

    private fun traverse(node: AccessibilityNodeInfo, depth: Int, out: MutableList<UiNode>) {
        val rect = Rect()
        node.getBoundsInScreen(rect)
        val label = listOfNotNull(
            node.text?.toString(),
            node.contentDescription?.toString(),
            (if (Build.VERSION.SDK_INT >= 26) node.hintText?.toString() else null),
            node.viewIdResourceName?.substringAfterLast('/')
        ).firstOrNull { it.isNotBlank() }
        out += UiNode(rect.left, rect.top, rect.right, rect.bottom, label, node.className?.toString(), depth)
        for (i in 0 until node.childCount) node.getChild(i)?.let { child -> traverse(child, depth + 1, out) }
    }

    private fun showCaptureNotification() {
        val intent = Intent(this, ScreenAccessibilityService::class.java).apply { action = ACTION_QUICK_CAPTURE }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
        val pendingIntent = PendingIntent.getService(this, 10, intent, flags)
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle(getString(R.string.quick_capture_title))
            .setContentText(getString(R.string.quick_capture_text))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingIntent)
            .addAction(android.R.drawable.ic_menu_camera, getString(R.string.capture_screen), pendingIntent)
            .build()
        NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
    }

    private fun showOverlayButton() {
        if (overlayButton != null) return
        val type = if (Build.VERSION.SDK_INT >= 22) WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = getSharedPreferences(PREFS_OVERLAY, MODE_PRIVATE).getInt(KEY_OVERLAY_X, 24)
            y = getSharedPreferences(PREFS_OVERLAY, MODE_PRIVATE).getInt(KEY_OVERLAY_Y, 260)
        }
        val button = Button(this).apply {
            text = getString(R.string.overlay_capture)
            alpha = 0.82f
            var startX = 0
            var startY = 0
            var downRawX = 0f
            var downRawY = 0f
            var moved = false
            setOnTouchListener { view, event ->
                val wm = getSystemService(WINDOW_SERVICE) as WindowManager
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = params.x
                        startY = params.y
                        downRawX = event.rawX
                        downRawY = event.rawY
                        moved = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - downRawX).toInt()
                        val dy = (event.rawY - downRawY).toInt()
                        if (kotlin.math.abs(dx) > 8 || kotlin.math.abs(dy) > 8) moved = true
                        params.x = (startX + dx).coerceAtLeast(0)
                        params.y = (startY + dy).coerceAtLeast(0)
                        runCatching { wm.updateViewLayout(view, params) }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (moved) {
                            getSharedPreferences(PREFS_OVERLAY, MODE_PRIVATE).edit()
                                .putInt(KEY_OVERLAY_X, params.x)
                                .putInt(KEY_OVERLAY_Y, params.y)
                                .apply()
                        } else {
                            quickCapture()
                        }
                        true
                    }
                    else -> false
                }
            }
        }
        runCatching {
            val wm = getSystemService(WINDOW_SERVICE) as WindowManager
            wm.addView(button, params)
            overlayButton = button
        }
    }

    private fun removeOverlayButton() {
        val view = overlayButton ?: return
        runCatching { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(view) }
        overlayButton = null
    }

    private fun quickCapture() {
        val hiddenOverlay = overlayButton != null
        removeOverlayButton()
        closeNotificationShade()
        handler.postDelayed({
            val nodes = captureNodes()
            _nodes.value = nodes
            if (nodes.isEmpty()) {
                toast(R.string.empty_tree)
                if (hiddenOverlay && quickControlsEnabled()) showOverlayButton()
                return@postDelayed
            }
            serviceScope.launch {
                runCatching {
                    val wm = getSystemService(WINDOW_SERVICE) as WindowManager
                    @Suppress("DEPRECATION") val display = wm.defaultDisplay
                    val size = android.graphics.Point().also { @Suppress("DEPRECATION") display.getRealSize(it) }
                    repository.renderAndSave(nodes, size.x, size.y)
                }.onSuccess { uri ->
                    toast(R.string.capture_saved)
                    sendBroadcast(Intent(ACTION_CAPTURE_SAVED).setPackage(packageName).putExtra(EXTRA_CAPTURE_URI, uri.toString()))
                    showSavedNotification(uri)
                }.onFailure { toast(R.string.capture_failed) }
                if (hiddenOverlay && quickControlsEnabled()) showOverlayButton()
            }
        }, CAPTURE_DELAY_MS)
    }

    private fun closeNotificationShade() {
        if (Build.VERSION.SDK_INT >= 31) {
            performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
        } else {
            @Suppress("DEPRECATION") sendBroadcast(Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS))
        }
    }

    private fun showSavedNotification(uri: Uri) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, getString(R.string.share_latest)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
        val pending = PendingIntent.getActivity(this, 20, chooser, flags)
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_gallery)
            .setContentTitle(getString(R.string.capture_saved))
            .setContentText(getString(R.string.tap_to_share))
            .setAutoCancel(true)
            .setContentIntent(pending)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        NotificationManagerCompat.from(this).notify(SAVED_NOTIFICATION_ID, notification)
        showCaptureNotification()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, getString(R.string.quick_capture_channel), NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun toast(res: Int) = Toast.makeText(this, res, Toast.LENGTH_SHORT).show()

    companion object {
        private const val CHANNEL_ID = "screen_mapper_capture"
        private const val NOTIFICATION_ID = 1001
        private const val SAVED_NOTIFICATION_ID = 1002
        private const val CAPTURE_DELAY_MS = 650L
        private const val PREFS_OVERLAY = "overlay_button"
        private const val KEY_OVERLAY_X = "x"
        private const val KEY_OVERLAY_Y = "y"
        const val ACTION_QUICK_CAPTURE = "com.vm2st.screenshotmapper.QUICK_CAPTURE"
        const val ACTION_QUICK_CONTROLS_CHANGED = "com.vm2st.screenshotmapper.QUICK_CONTROLS_CHANGED"
        private const val PREFS_QUICK_CONTROLS = "quick_controls"
        private const val KEY_QUICK_CONTROLS_ENABLED = "enabled"
        const val ACTION_CAPTURE_SAVED = "com.vm2st.screenshotmapper.CAPTURE_SAVED"
        const val EXTRA_CAPTURE_URI = "extra_capture_uri"

        private var instance: ScreenAccessibilityService? = null
        private val _nodes = MutableStateFlow<List<UiNode>>(emptyList())
        val nodes: StateFlow<List<UiNode>> = _nodes
        fun requestSnapshot(): List<UiNode>? = instance?.captureNodes()?.also { _nodes.value = it }
    }
}
