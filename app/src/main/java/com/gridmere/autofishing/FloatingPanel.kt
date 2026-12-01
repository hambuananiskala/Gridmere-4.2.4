package com.gridmere.autofishing

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.roundToInt

/** User-visible control window. No additional overlay permission or hidden controls. */
class FloatingPanel(private val service: FishingAccessibilityService) {
    private val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val prefs = service.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE)
    private val density = service.resources.displayMetrics.density
    private fun dp(n: Int) = (n * density).roundToInt()
    private var root: LinearLayout? = null
    private var body: LinearLayout? = null
    private var status: TextView? = null
    private var toggle: Button? = null
    private var captureButton: Button? = null
    private var captureLabel: TextView? = null
    private var title: TextView? = null
    private var expanded = false
    private data class Control(val key: String, val label: String, val x: Float, val y: Float, val color: Int)
    private val controls = listOf(
        Control("left", "1 • Kiri", 25f, 47f, Color.CYAN),
        Control("right", "2 • Kanan", 75f, 47f, Color.CYAN),
        Control("cast", "3 • Lempar kail", 50f, 55f, Color.YELLOW),
        Control("strike", "4 • Tarik sambaran", 50f, 90f, Color.rgb(255, 160, 70)),
        Control("finish", "5 • Tarik akhir", 50f, 90f, Color.GREEN)
    )
    @Volatile private var calibrating = false
    private var controlIndex = 0
    private var calibrationBody: LinearLayout? = null
    private var normalBody: LinearLayout? = null
    private var calibrationLabel: TextView? = null
    private var marker: TextView? = null
    private var calibrationSize: Pair<Int, Int>? = null
    fun isCalibrating(): Boolean = calibrating
    fun isShowing(): Boolean = root != null

    @Volatile private var bounds: Rect? = null
    private var params: WindowManager.LayoutParams? = null

    fun covers(x: Float, y: Float): Boolean = bounds?.contains(x.toInt(), y.toInt()) == true

    fun update(inGame: Boolean) {
        val capture = CaptureService.sessionActive
        if (!inGame || !prefs.getBoolean("floating_enabled", true)) { hide(); return }
        // Calibration works without MediaProjection. Start still requires capture.
        if (!capture && prefs.getBoolean("auto_enabled", false)) {
            prefs.edit().putBoolean("auto_enabled", false).apply()
            service.setDirection(null)
        }
        if (root == null) show()
        if (calibrating) {
            if (calibrationSize != service.screenSize()) {
                endCalibration()
                android.widget.Toast.makeText(service, "Ukuran layar berubah. Buka kalibrasi kembali.", android.widget.Toast.LENGTH_SHORT).show()
            }
            else { title?.text = "AF • SET"; refreshBounds(); return }
        }
        captureLabel?.text = "Layar: " + CaptureService.captureStatus()
        captureLabel?.setTextColor(if (CaptureService.hasRecentFrame()) Color.rgb(100,230,150) else Color.rgb(255,195,100))
        captureButton?.text = if (capture) "Hentikan tangkapan layar" else "Aktifkan tangkapan layar"
        val active = prefs.getBoolean("auto_enabled", false)
        title?.text = if (active) "AF • ON" else "AF • OFF"
        toggle?.text = if (active) "STOP" else "START"
        toggle?.setBackgroundColor(if (active) Color.rgb(145,45,45) else Color.rgb(25,105,75))
        val phase = prefs.getString("phase", "STOPPED") ?: "STOPPED"
        val progress = prefs.getFloat("progress", -1f)
        val detail = prefs.getString("status", "Siap") ?: "Siap"
        status?.text = if (!capture) "Kalibrasi siap • tangkapan layar belum aktif" else "$phase\n$detail" + if (progress >= 0f) "\n%.1f%%".format(progress) else ""
        refreshBounds()
    }
    private fun refreshBounds() {
        val v = root ?: return
        if (v.width == 0 || v.height == 0) return
        val pos = IntArray(2); v.getLocationOnScreen(pos)
        bounds = Rect(pos[0], pos[1], pos[0]+v.width, pos[1]+v.height)
    }
    private fun button(label: String, action: () -> Unit) = Button(service).apply {
        text = label; textSize = 12f; isAllCaps = false; minHeight = dp(40)
        setTextColor(Color.WHITE); setBackgroundColor(Color.rgb(49,65,85))
        setOnClickListener { action() }
    }
    private fun show() {
        val panel = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(5), dp(5), dp(5), dp(5))
            background = GradientDrawable().apply { setColor(Color.rgb(20,30,43)); cornerRadius = dp(10).toFloat() }
        }
        val header = TextView(service).apply {
            text = "AF • OFF"; textSize = 13f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setPadding(dp(12), dp(10), dp(12), dp(10)); minWidth = dp(82)
        }
        title = header; panel.addView(header)
        val content = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        body = content; panel.addView(content, LinearLayout.LayoutParams(dp(200), -2))
        val normal = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL }
        normalBody = normal; content.addView(normal)
        status = TextView(service).apply { textSize = 11f; setTextColor(Color.WHITE); setPadding(dp(4),dp(5),dp(4),dp(5)); maxLines = 5 }
        normal.addView(status)
        captureLabel = TextView(service).apply {
            textSize = 11f; setPadding(dp(4), dp(4), dp(4), dp(4))
            setTextColor(Color.WHITE)
        }
        normal.addView(captureLabel)
        captureButton = button("Aktifkan tangkapan layar") {
            prefs.edit().putBoolean("auto_enabled", false).apply()
            service.setDirection(null)
            if (CaptureService.sessionActive) {
                service.stopService(Intent(service, CaptureService::class.java))
            } else {
                try {
                    service.startActivity(Intent(service, CapturePermissionActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: Exception) {
                    android.widget.Toast.makeText(service, "Izin layar gagal dibuka. Gunakan menu utama.", android.widget.Toast.LENGTH_LONG).show()
                }
            }
            update(service.isGameForeground())
        }
        normal.addView(captureButton)
        toggle = button("START") {
            val active = prefs.getBoolean("auto_enabled", false)
            if (!active && !CaptureService.hasRecentFrame()) {
                android.widget.Toast.makeText(service, "Aktifkan tangkapan layar dan tunggu frame diterima dahulu.", android.widget.Toast.LENGTH_LONG).show()
                return@button
            }
            prefs.edit().putBoolean("auto_enabled", !active).apply()
            if (active) service.setDirection(null)
            update(service.isGameForeground())
        }
        normal.addView(toggle)
        normal.addView(button("Atur 5 titik sentuh") { beginCalibration() })
        normal.addView(button("Pengaturan") {
            prefs.edit().putBoolean("auto_enabled", false).apply(); service.setDirection(null)
            service.startActivity(Intent(service, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        })
        normal.addView(button("Tutup panel") {
            prefs.edit().putBoolean("auto_enabled", false).putBoolean("floating_enabled", false).apply()
            service.setDirection(null); hide()
        })
        val calibration = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        calibrationBody = calibration; content.addView(calibration)
        calibrationLabel = TextView(service).apply {
            setTextColor(Color.WHITE); textSize = 12f; setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        calibration.addView(calibrationLabel)
        val navigation = LinearLayout(service).apply { orientation = LinearLayout.HORIZONTAL }
        navigation.addView(button("< Sebelum") { selectControl(-1) }, LinearLayout.LayoutParams(0, -2, 1f))
        navigation.addView(button("Berikut >") { selectControl(1) }, LinearLayout.LayoutParams(0, -2, 1f))
        calibration.addView(navigation)
        calibration.addView(button("Simpan titik ini") { saveControl() })
        calibration.addView(button("Selesai / keluar") { endCalibration() })
        val lp = WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT).apply {
                gravity = Gravity.TOP or Gravity.LEFT
                x = dp(8); y = dp(16)
            }
        expanded = false; params = lp
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
        header.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { sx = event.rawX; sy = event.rawY; ox = lp.x; oy = lp.y; moved = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - sx; val dy = event.rawY - sy
                    if (abs(dx) > dp(6) || abs(dy) > dp(6)) moved = true
                    if (moved) {
                        val (w, h) = service.screenSize()
                        lp.x = (ox + dx.roundToInt()).coerceIn(0, (w-panel.width).coerceAtLeast(0))
                        lp.y = (oy + dy.roundToInt()).coerceIn(0, (h-panel.height).coerceAtLeast(0))
                        try { wm.updateViewLayout(panel, lp) } catch (_: Exception) { }
                        refreshBounds()
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        header.performClick(); if (!calibrating) expanded = !expanded
                        content.visibility = if (expanded) View.VISIBLE else View.GONE
                        panel.post { refreshBounds() }
                    }
                    true
                }
                else -> true
            }
        }
        try { wm.addView(panel, lp); root = panel; panel.post { refreshBounds() } }
        catch (error: Exception) {
            root = null; bounds = null
            android.util.Log.e("GridmerePanel", "Panel overlay gagal ditampilkan", error)
            prefs.edit().putString("status", "Panel gagal tampil: ${error.javaClass.simpleName}").apply()
        }
    }
    private fun beginCalibration() {
        if (calibrating) return
        val size = service.screenSize()
        if (size.first <= size.second) {
            android.widget.Toast.makeText(service, "Putar HP ke landscape lalu coba lagi.", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        calibrating = true
        prefs.edit().putBoolean("auto_enabled", false).apply()
        service.setDirection(null)
        calibrationSize = size
        controlIndex = 0
        expanded = true
        body?.visibility = View.VISIBLE
        normalBody?.visibility = View.GONE
        calibrationBody?.visibility = View.VISIBLE
        title?.text = "AF • SET"
        showControl()
    }

    private fun selectControl(delta: Int) {
        if (!calibrating) return
        controlIndex = (controlIndex + delta + controls.size) % controls.size
        showControl()
    }

    private fun removeMarker() {
        val old = marker
        marker = null
        if (old != null) try { wm.removeView(old) } catch (_: Exception) { }
    }

    private fun showControl() {
        removeMarker()
        val (w, h) = calibrationSize ?: return
        val control = controls[controlIndex]
        val pull = control.key == "strike" || control.key == "finish"
        val savedX = prefs.getFloat(control.key + "_x", if (pull) prefs.getFloat("pull_x", control.x) else control.x)
        val savedY = prefs.getFloat(control.key + "_y", if (pull) prefs.getFloat("pull_y", control.y) else control.y)
        val diameter = dp(48)
        val view = TextView(service).apply {
            text = (controlIndex + 1).toString(); gravity = Gravity.CENTER
            textSize = 18f; setTextColor(Color.WHITE)
            contentDescription = control.label + " — geser titik"
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(Color.argb(185, 15, 23, 42)); setStroke(dp(3), control.color)
            }
        }
        val lp = WindowManager.LayoutParams(diameter, diameter, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            this.x = (w * savedX / 100f - diameter / 2f).roundToInt().coerceIn(0, (w - diameter).coerceAtLeast(0))
            this.y = (h * savedY / 100f - diameter / 2f).roundToInt().coerceIn(0, (h - diameter).coerceAtLeast(0))
        }
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0
        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { sx = event.rawX; sy = event.rawY; ox = lp.x; oy = lp.y; true }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = (ox + (event.rawX - sx).roundToInt()).coerceIn(0, (w - diameter).coerceAtLeast(0))
                    lp.y = (oy + (event.rawY - sy).roundToInt()).coerceIn(0, (h - diameter).coerceAtLeast(0))
                    try { wm.updateViewLayout(view, lp) } catch (_: Exception) { }
                    true
                }
                MotionEvent.ACTION_UP -> { view.performClick(); true }
                else -> true
            }
        }
        calibrationLabel?.text = control.label + "\nGeser lingkaran ke pusat tombol, lalu simpan."
        try { wm.addView(view, lp); marker = view }
        catch (error: Exception) {
            android.util.Log.e("GridmerePanel", "Marker gagal ditampilkan", error)
            calibrationLabel?.text = "Gagal menampilkan titik: ${error.javaClass.simpleName}. Keluar dan coba lagi."
        }
    }

    private fun saveControl() {
        val view = marker ?: return
        val (w, h) = calibrationSize ?: return
        if (!calibrating || view.width <= 0 || view.height <= 0 || service.screenSize() != calibrationSize) return
        val pos = IntArray(2); view.getLocationOnScreen(pos)
        val x = ((pos[0] + view.width / 2f) * 100f / w).coerceIn(0f, 100f)
        val y = ((pos[1] + view.height / 2f) * 100f / h).coerceIn(0f, 100f)
        val control = controls[controlIndex]
        prefs.edit().putFloat(control.key + "_x", x).putFloat(control.key + "_y", y)
            .putLong("calibration_revision", prefs.getLong("calibration_revision", 0L) + 1L).apply()
        calibrationLabel?.text = control.label + "\nTersimpan: %.1f%% / %.1f%%".format(x, y)
    }

    private fun endCalibration() {
        if (!calibrating) return
        removeMarker()
        calibrationSize = null
        prefs.edit().putBoolean("auto_enabled", false).apply()
        service.setDirection(null)
        calibrating = false
        calibrationBody?.visibility = View.GONE
        normalBody?.visibility = View.VISIBLE
        title?.text = "AF • OFF"
    }

    fun hide() {
        endCalibration()
        val v = root ?: return
        bounds = null; root = null
        try { wm.removeView(v) } catch (_: Exception) { }
        body = null; status = null; toggle = null; title = null; params = null
        normalBody = null; calibrationBody = null; calibrationLabel = null; captureLabel = null; captureButton = null
    }
}
