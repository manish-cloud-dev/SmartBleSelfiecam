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
        val isShutterKey = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
                           event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN

        if (isShutterKey) {
            // Only trigger once when the button is pressed down (ignore release & long-press repeats)
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                if (!isCameraForeground) {
                    launchCameraActivity()
                } else {
                    onShutterKeyEvent?.invoke()
                }
            }
            // Consume both DOWN and UP for both Volume keys so the volume slider never appears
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
