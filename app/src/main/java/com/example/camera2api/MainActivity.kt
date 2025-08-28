package com.example.camera2api

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.os.Bundle
import android.view.MotionEvent
import android.view.TextureView
import android.widget.Button
import android.widget.Switch
import androidx.annotation.RequiresPermission
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var textureView: TextureView
    private lateinit var captureButton: Button
    private lateinit var flashSwitch: Switch
    private lateinit var cameraHandler: CameraHandler

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Init views
        textureView = findViewById(R.id.textureView)
        captureButton = findViewById(R.id.captureButton)
        flashSwitch = findViewById(R.id.flashSwitch)

        flashSwitch.setOnCheckedChangeListener { _, isChecked ->
            cameraHandler.isFlashEnabled = isChecked
        }

        textureView.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                cameraHandler.setFocusOnTouch(event.x, event.y)
            }
            true
        }

        // Camera permission
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 100)
        } else setupCamera()

        captureButton.setOnClickListener {
            // ป้องกันกดรัว
            captureButton.isEnabled = false

            cameraHandler.captureImage {
                // callback เมื่อ capture เสร็จ
                runOnUiThread {
                    captureButton.isEnabled = true
                    ImageHolder.bitmap = it
                    startActivity(Intent(this, ResultActivity::class.java))
                }
            }
        }

    }

    @RequiresPermission(Manifest.permission.CAMERA)
    private fun setupCamera() {
        cameraHandler = CameraHandler(
            cameraManager = getSystemService(CAMERA_SERVICE) as CameraManager,
            textureView = textureView,
            onImageCaptured = { bitmap ->
                ImageHolder.bitmap = bitmap
                startActivity(Intent(this, ResultActivity::class.java))
            }
        )
        cameraHandler.setupCamera()
    }
}
