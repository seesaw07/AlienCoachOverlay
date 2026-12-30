package com.oruc.aliencoach

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class CaptureConsentActivity : AppCompatActivity() {

    private var launched = false
    private var silent = false

    private val projectionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            ScreenCaptureService.setConsentInFlight(false)
            if (result.resultCode == Activity.RESULT_OK && result.data != null) {
                val initIntent = Intent(this, ScreenCaptureService::class.java).apply {
                    action = ScreenCaptureService.ACTION_INIT_PROJECTION
                    putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                    putExtra(ScreenCaptureService.EXTRA_DATA, result.data)
                    putExtra(ScreenCaptureService.EXTRA_SILENT, silent)
                }
                startForegroundService(initIntent)
            } else if (!silent) {
                val deniedIntent = Intent(this, ScreenCaptureService::class.java).apply {
                    action = ScreenCaptureService.ACTION_INIT_PROJECTION
                    putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                }
                startForegroundService(deniedIntent)
            }
            finish()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        silent = intent?.getBooleanExtra(ScreenCaptureService.EXTRA_SILENT, false) ?: false
        if (launched) return
        launched = true

        val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionLauncher.launch(mgr.createScreenCaptureIntent())
    }

    override fun onDestroy() {
        ScreenCaptureService.setConsentInFlight(false)
        super.onDestroy()
    }
}
