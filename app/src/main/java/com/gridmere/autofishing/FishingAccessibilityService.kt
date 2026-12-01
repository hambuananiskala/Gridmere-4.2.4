package com.gridmere.autofishing

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

class FishingAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile var instance: FishingAccessibilityService? = null
            private set
    }

    private val handler = Handler(Looper.getMainLooper())
    private val gestureBusy = AtomicBoolean(false)
    private var floating: FloatingPanel? = null
    private val overlayLoop = object : Runnable {
        override fun run() {
            refreshForeground()
            floating?.update(gameForeground)
            handler.postDelayed(this, 180L)
        }
    }
    @Volatile private var direction: String? = null
    @Volatile private var gameForeground = false
    @Volatile private var notificationUntil = 0L
    @Volatile private var directionUpdatedAt = 0L
    // These continuation fields are accessed only on the main handler.
    private var heldStroke: GestureDescription.StrokeDescription? = null
    private var heldDirection: String? = null
    private var heldX = 0f
    private var heldY = 0f
    private var holdInFlight = false
    @Volatile private var destroyed = false
    fun currentDirection(): String? = direction

    // Only read the active root package, never other apps' node text. Fail closed.
    private fun refreshForeground() {
        val pkg = try {
            val usable = windows.filter { it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }
            val focused = usable.firstOrNull { it.isFocused }
            val active = usable.firstOrNull { it.isActive }
            // Keep the draggable non-focusable AF panel usable, but do not click into a system dialog.
            val activePkg = active?.root?.packageName?.toString()
            if (active != null && activePkg != "com.mokkigames.gridmere") null
            else if (focused != null) focused.root?.packageName?.toString()
            else rootInActiveWindow?.packageName?.toString()
        } catch (_: Exception) { null }
        val next = pkg == "com.mokkigames.gridmere" && SystemClock.elapsedRealtime() >= notificationUntil
        if (gameForeground != next) {
            gameForeground = next
            if (!next) setDirection(null)
        }
    }
    fun isGameForeground(): Boolean = gameForeground

    override fun onServiceConnected() {
        super.onServiceConnected()
        destroyed = false
        instance = this
        floating = FloatingPanel(this)
        handler.removeCallbacks(overlayLoop)
        handler.post(overlayLoop)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val e = event ?: return
        if (e.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED &&
            e.packageName?.toString() != packageName) {
            notificationUntil = SystemClock.elapsedRealtime() + 3500L
            gameForeground = false
            setDirection(null)
        }
        if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            e.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            refreshForeground()
        }
    }

    internal fun onSettingsOpened() {
        gameForeground = false
        setDirection(null)
        floating?.hide()
    }
    override fun onInterrupt() {
        gameForeground = false
        setDirection(null)
        floating?.hide()
    }

    override fun onDestroy() {
        destroyed = true
        handler.removeCallbacks(overlayLoop)
        floating?.hide()
        floating = null
        setDirection(null)
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun tapPull(finishing: Boolean = false): Boolean {
        val prefs = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE)
        val key = if (finishing) "finish" else "strike"
        return tapPercent(
            prefs.getFloat("${key}_x", prefs.getFloat("pull_x", 50f)),
            prefs.getFloat("${key}_y", prefs.getFloat("pull_y", 90f)),
            90L
        )
    }

    fun setDirection(next: String?) {
        val valid = next?.takeIf { it == "left" || it == "right" }
        directionUpdatedAt = SystemClock.elapsedRealtime()
        val changed = direction != valid
        direction = valid
        if (changed) {
            getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE).edit().putString("direction", valid).apply()
            handler.removeCallbacks(directionLoop)
            handler.post(directionLoop)
        } else if (valid != null) {
            // Ensure the pump can recover if a temporary obstruction cleared.
            handler.post { if (!holdInFlight && heldStroke == null) { handler.removeCallbacks(directionLoop); handler.post(directionLoop) } }
        }
    }

    private fun allowedDirection(): String? {
        val prefs = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE)
        if (destroyed || !gameForeground || !prefs.getBoolean("auto_enabled", false) ||
            !CaptureService.hasFreshInputFrame() || floating?.isCalibrating() == true ||
            SystemClock.elapsedRealtime() - directionUpdatedAt > 220L) return null
        return direction
    }

    private fun clearHold() {
        heldStroke = null
        heldDirection = null
        holdInFlight = false
        gestureBusy.set(false)
    }

    // Each segment continues the same down event. A final segment with
    // willContinue=false releases it before switching direction or tapping.
    private fun sendHoldSegment(stroke: GestureDescription.StrokeDescription, continuing: Boolean) {
        holdInFlight = true
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val accepted = try {
            dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    holdInFlight = false
                    if (continuing) heldStroke = stroke else clearHold()
                    handler.removeCallbacks(directionLoop)
                    handler.post(directionLoop)
                }
                override fun onCancelled(gestureDescription: GestureDescription?) {
                    clearHold()
                    // A cancellation may be the user's own touch. Do not immediately restart.
                    setDirection(null)
                }
            }, handler)
        } catch (_: Exception) { false }
        if (!accepted) {
            clearHold()
            setDirection(null)
        }
    }

    private val directionLoop = object : Runnable {
        override fun run() {
            if (holdInFlight) return // callback schedules the next segment
            val wanted = allowedDirection()
            val prior = heldStroke
            if (prior != null) {
                val keep = wanted != null && wanted == heldDirection && floating?.covers(heldX, heldY) != true
                val path = Path().apply { moveTo(heldX, heldY) }
                try {
                    sendHoldSegment(prior.continueStroke(path, 0L, if (keep) 55L else 1L, keep), keep)
                } catch (_: Exception) { clearHold(); setDirection(null) }
                return
            }
            if (wanted == null) return
            val prefs = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE)
            val (width, height) = screenSize()
            val xp = prefs.getFloat(if (wanted == "left") "left_x" else "right_x", if (wanted == "left") 25f else 75f)
            val yp = prefs.getFloat(if (wanted == "left") "left_y" else "right_y", 47f)
            val x = (width * xp.coerceIn(0f, 100f) / 100f).coerceIn(1f, (width - 1).toFloat())
            val y = (height * yp.coerceIn(0f, 100f) / 100f).coerceIn(1f, (height - 1).toFloat())
            if (floating?.covers(x, y) == true) return
            if (!gestureBusy.compareAndSet(false, true)) {
                handler.postDelayed(this, 15L)
                return
            }
            heldX = x; heldY = y; heldDirection = wanted
            val path = Path().apply { moveTo(x, y) }
            sendHoldSegment(GestureDescription.StrokeDescription(path, 0L, 55L, true), true)
        }
    }

    fun tapPercent(xPercent: Float, yPercent: Float, durationMs: Long = 90L): Boolean {
        val (width, height) = screenSize()
        val x = (width * (xPercent.coerceIn(0f, 100f) / 100f)).coerceIn(1f, (width - 1).toFloat())
        val y = (height * (yPercent.coerceIn(0f, 100f) / 100f)).coerceIn(1f, (height - 1).toFloat())
        return dispatchPoint(x, y, durationMs)
    }

    private fun dispatchPoint(x: Float, y: Float, durationMs: Long): Boolean {
        val prefs = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE)
        if (!gameForeground || !prefs.getBoolean("auto_enabled", false) ||
            !CaptureService.hasFreshInputFrame()) return false
        if (floating?.isCalibrating() == true || floating?.covers(x, y) == true) return false
        if (!gestureBusy.compareAndSet(false, true)) return false
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs.coerceAtLeast(60L)))
            .build()
        val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                gestureBusy.set(false)
            }
            override fun onCancelled(gestureDescription: GestureDescription?) {
                gestureBusy.set(false)
            }
        }, handler)
        if (!accepted) gestureBusy.set(false)
        return accepted
    }

    @Suppress("DEPRECATION")
    internal fun screenSize(): Pair<Int, Int> {
        val metrics = DisplayMetrics()
        (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
        return metrics.widthPixels to metrics.heightPixels
    }
}
