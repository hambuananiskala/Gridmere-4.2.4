package com.gridmere.autofishing

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast

class CapturePermissionActivity : Activity() {
    companion object {
        const val REQUEST = 503
        fun consentIntent(context: Context): Intent {
            val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            return if (Build.VERSION.SDK_INT >= 34) {
                manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
            } else manager.createScreenCaptureIntent()
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE)
        p.edit().putBoolean("auto_enabled", false).apply()
        FishingAccessibilityService.instance?.onSettingsOpened()
        if (CaptureService.sessionActive) { finish(); return }
        if (savedInstanceState == null) {
            try { startActivityForResult(consentIntent(this), REQUEST) }
            catch (e: Exception) {
                Toast.makeText(this, "Tidak dapat membuka izin layar: ${e.javaClass.simpleName}", Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }
    @Deprecated("MediaProjection consent result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST) return
        if (resultCode == RESULT_OK && data != null) {
            try {
                startForegroundService(Intent(this, CaptureService::class.java).apply {
                    putExtra("resultCode", resultCode)
                    putExtra("projectionData", data)
                })
            } catch (e: Exception) {
                Toast.makeText(this, "Gagal memulai tangkapan layar: ${e.javaClass.simpleName}", Toast.LENGTH_LONG).show()
            }
        } else Toast.makeText(this, "Izin tangkapan layar tidak diberikan.", Toast.LENGTH_SHORT).show()
        finish()
    }
}
