package com.oruc.aliencoach

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle

class CaptureConsentActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val moduleIdx = intent?.getIntExtra(ScreenCaptureService.EXTRA_MODULE_IDX, 0) ?: 0
        val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        @Suppress("DEPRECATION")
        startActivityForResult(mgr.createScreenCaptureIntent(), REQ_CAPTURE + moduleIdx)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode >= REQ_CAPTURE && requestCode < REQ_CAPTURE + 32 && resultCode == RESULT_OK && data != null) {
            val moduleIdx = requestCode - REQ_CAPTURE
            val svc = Intent(this, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_INIT_PROJECTION
                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
                putExtra(ScreenCaptureService.EXTRA_DATA, data)
                putExtra(ScreenCaptureService.EXTRA_MODULE_IDX, moduleIdx)
            }
            startForegroundService(svc)
        }
        finish()
    }

    companion object {
        const val REQ_CAPTURE = 707
    }
}
