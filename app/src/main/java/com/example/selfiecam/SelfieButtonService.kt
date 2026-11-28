package com.example.selfiecam

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

class SelfieButtonService : AccessibilityService() {

    companion object {
        var isCameraForeground = false
        var onShutterKeyEvent: (() -> Unit)? = null
    }

    private var lastTriggerTime = 0L
    // Minimum gap between distinct physical presses (filters out rapid DOWN+UP pairs)
    private val hardwareDebounceMs = 120L

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            // 1. Accept BOTH ACTION_DOWN and ACTION_UP (toggle-style selfie sticks)
            // 2. Ignore repeatCount > 0 (prevents long-press OS key repeats from firing)
            if ((event.action == KeyEvent.ACTION_DOWN || event.action == KeyEvent.ACTION_UP) 
                && event.repeatCount == 0) {
                
                val now = SystemClock.elapsedRealtime()
                if (now - lastTriggerTime >= hardwareDebounceMs) {
                    lastTriggerTime = now

                    if (!isCameraForeground) {
                        launchCameraActivity()
                    } else {
                        onShutterKeyEvent?.invoke()
                    }
                }
            }
            // Always consume the event so system volume doesn't change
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
