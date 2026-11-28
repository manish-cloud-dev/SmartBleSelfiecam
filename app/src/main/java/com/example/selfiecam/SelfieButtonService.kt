package com.example.selfiecam

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

class SelfieButtonService : AccessibilityService() {

    companion object {
        var isCameraForeground = false
        var onShutterKeyEvent: (() -> Unit)? = null
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                if (!isCameraForeground) {
                    launchCameraActivity()
                } else {
                    onShutterKeyEvent?.invoke()
                }
            }
            // Consume both ACTION_DOWN and ACTION_UP to prevent system volume changes
            return true
        }
        return super.onKeyEvent(event)
    }

    private fun launchCameraActivity() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
        }
        startActivity(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
}
