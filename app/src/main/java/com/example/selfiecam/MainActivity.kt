package com.example.selfiecam

import android.Manifest
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var statusText: TextView

    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var isPaused = false

    // 350ms Debounce & Double-Click State Machine
    private val clickHandler = Handler(Looper.getMainLooper())
    private var clickCount = 0
    private val clickTimeoutMs = 450L

    private val singleClickRunnable = Runnable {
        if (clickCount == 1) {
            handleSingleClick()
        }
        clickCount = 0
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions.all { it.value }) {
            startCamera()
        } else {
            Toast.makeText(this, "Camera & Audio permissions required", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureLockScreenFlags()
        setContentView(R.layout.activity_main)

        previewView = findViewById(R.id.previewView)
        statusText = findViewById(R.id.statusText)

        if (hasPermissions()) {
            startCamera()
        } else {
            requestPermissions()
        }

        checkAccessibilityService()
    }

    override fun onResume() {
        super.onResume()
        SelfieButtonService.isCameraForeground = true
        SelfieButtonService.onShutterKeyEvent = {
            runOnUiThread { onBluetoothClick() }
        }
    }

    override fun onPause() {
        super.onPause()
        SelfieButtonService.isCameraForeground = false
        SelfieButtonService.onShutterKeyEvent = null
    }

    private fun configureLockScreenFlags() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            keyguardManager.requestDismissKeyguard(this, null)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun onBluetoothClick() {
        clickCount++
        if (clickCount == 1) {
            clickHandler.postDelayed(singleClickRunnable, clickTimeoutMs)
        } else if (clickCount >= 2) {
            clickHandler.removeCallbacks(singleClickRunnable)
            clickCount = 0
            handleDoubleClick()
        }
    }

    private fun handleSingleClick() {
        val currentRecording = activeRecording
        if (currentRecording == null) {
            startRecording()
        } else if (!isPaused) {
            currentRecording.pause()
            isPaused = true
            statusText.text = "PAUSED (1x Click: Resume | 2x Click: Save)"
        } else {
            currentRecording.resume()
            isPaused = false
            statusText.text = "RECORDING (1x Click: Pause | 2x Click: Save)"
        }
    }

    private fun handleDoubleClick() {
        if (activeRecording != null) {
            activeRecording?.stop()
            activeRecording = null
            isPaused = false
            statusText.text = "SAVED TO Movies/SelfieVideo"
        }
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()

            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }

            val recorder = Recorder.Builder()
                .setQualitySelector(QualitySelector.from(Quality.FHD))
                .build()
            videoCapture = VideoCapture.withOutput(recorder)

            // Defaulting to back camera; change to DEFAULT_FRONT_CAMERA if preferred
            val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(this, cameraSelector, preview, videoCapture)
                statusText.text = "READY (1x Click: Record)"
            } catch (exc: Exception) {
                statusText.text = "Camera Bind Failed: ${exc.message}"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    @SuppressLint("MissingPermission")
    private fun startRecording() {
        val videoCapture = this.videoCapture ?: return

        val name = "VID_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
            .format(System.currentTimeMillis())

        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/SelfieVideo")
            }
        }

        val mediaStoreOutputOptions = MediaStoreOutputOptions
            .Builder(contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(contentValues)
            .build()

        activeRecording = videoCapture.output
            .prepareRecording(this, mediaStoreOutputOptions)
            .withAudioEnabled()
            .start(ContextCompat.getMainExecutor(this)) { recordEvent ->
                when (recordEvent) {
                    is VideoRecordEvent.Start -> {
                        isPaused = false
                        statusText.text = "RECORDING (1x Click: Pause | 2x Click: Save)"
                    }
                    is VideoRecordEvent.Finalize -> {
                        if (!recordEvent.hasError()) {
                            Toast.makeText(
                                this,
                                "Saved: ${recordEvent.outputResults.outputUri}",
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            activeRecording?.close()
                            activeRecording = null
                            statusText.text = "Recording Error: ${recordEvent.error}"
                        }
                    }
                }
            }
    }

    private fun hasPermissions(): Boolean {
        val required = mutableListOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            required.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        return required.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestPermissions() {
        val required = mutableListOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            required.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        permissionLauncher.launch(required.toTypedArray())
    }

    private fun checkAccessibilityService() {
        val expectedComponent = "$packageName/${SelfieButtonService::class.java.canonicalName}"
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: ""
        if (!enabledServices.contains(expectedComponent)) {
            Toast.makeText(
                this,
                "Enable 'SelfieCam Button Interceptor' in Accessibility Settings",
                Toast.LENGTH_LONG
            ).show()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
    }
}
