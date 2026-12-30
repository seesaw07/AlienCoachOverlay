package com.oruc.aliencoach

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle

class CaptureConsentActivity : Activity() {

    private var moduleIdx = 0
    private var launched = false

    override fun onCreate(savedInstanceState: Bundle?) {
        disableTransitions()
        super.onCreate(savedInstanceState)
        moduleIdx = intent?.getIntExtra(ScreenCaptureService.EXTRA_MODULE_IDX, 0) ?: 0
        if (savedInstanceState != null) {
            launched = savedInstanceState.getBoolean(KEY_LAUNCHED, false)
        }
        if (!launched) {
            launched = true
            val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val captureIntent = mgr.createScreenCaptureIntent().apply {
                addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            @Suppress("DEPRECATION")
            startActivityForResult(captureIntent, REQ_CAPTURE)
            disableTransitions()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_LAUNCHED, launched)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_CAPTURE) {
            ScreenCaptureService.setConsentInFlight(false)
            if (resultCode == RESULT_OK && data != null) {
                val svc = Intent(this, ScreenCaptureService::class.java).apply {
                    action = ScreenCaptureService.ACTION_INIT_PROJECTION
                    putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
                    putExtra(ScreenCaptureService.EXTRA_DATA, data)
                    putExtra(ScreenCaptureService.EXTRA_MODULE_IDX, moduleIdx)
                }
                startForegroundService(svc)
            } else {
                val cancelIntent = Intent(ScreenCaptureService.ACTION_SCAN_RESULT).apply {
                    setPackage(packageName)
                    putExtra(ScreenCaptureService.EXTRA_STATUS, "Capture un-armed — AUTO uses CLIP offline. Tap SCAN to arm.")
                    putExtra(ScreenCaptureService.EXTRA_MOVE_KEY, "CONSENT_CANCELED")
                    putExtra(ScreenCaptureService.EXTRA_ARMED, false)
                    putExtra(ScreenCaptureService.EXTRA_SILENT, true)
                }
                sendBroadcast(cancelIntent)
            }
        }
        finishAndRemoveTask()
        disableTransitions()
    }

    private fun disableTransitions() {
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    companion object {
        const val REQ_CAPTURE = 707
        private const val KEY_LAUNCHED = "launched"
    }
}
