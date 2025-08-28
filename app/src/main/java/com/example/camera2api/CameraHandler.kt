package com.example.camera2api

import android.Manifest
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.util.Size
import android.view.Surface
import android.view.TextureView
import androidx.annotation.RequiresPermission
import androidx.core.app.ActivityCompat
import android.content.pm.PackageManager
import android.hardware.camera2.params.MeteringRectangle

class CameraHandler(
    private val cameraManager: CameraManager,
    private val textureView: TextureView,
    private val onImageCaptured: (Bitmap) -> Unit
) {

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private lateinit var imageReader: ImageReader
    private lateinit var cameraId: String
    private var sensorOrientation: Int = 0
    private var lensFacing: Int = CameraCharacteristics.LENS_FACING_BACK
    var isFlashEnabled: Boolean = false

    private val backgroundThread = HandlerThread("CameraBackground").apply { start() }
    private val backgroundHandler = Handler(backgroundThread.looper)
    private lateinit var mainHandler: Handler

    @RequiresPermission(Manifest.permission.CAMERA)
    fun setupCamera() {
        mainHandler = Handler(textureView.context.mainLooper)

        textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            @RequiresPermission(Manifest.permission.CAMERA)
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                openCamera()
            }
            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {}
            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = false
            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
        }
    }

    @RequiresPermission(Manifest.permission.CAMERA)
    private fun openCamera() {
        try {
            cameraId = cameraManager.cameraIdList[0]
            val characteristics = cameraManager.getCameraCharacteristics(cameraId)
            sensorOrientation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
            lensFacing = characteristics.get(CameraCharacteristics.LENS_FACING) ?: CameraCharacteristics.LENS_FACING_BACK
            val streamConfigMap = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val previewSize = streamConfigMap?.getOutputSizes(SurfaceTexture::class.java)?.get(0) ?: Size(640, 480)

            if (ActivityCompat.checkSelfPermission(textureView.context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return

            cameraManager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    cameraDevice = camera
                    createCameraSession(previewSize)
                }
                override fun onDisconnected(camera: CameraDevice) { camera.close() }
                override fun onError(camera: CameraDevice, error: Int) { camera.close() }
            }, backgroundHandler)
        } catch (e: Exception) {
            Log.e("CameraHandler", "Error opening camera: ${e.message}")
        }
    }

    private fun createCameraSession(previewSize: Size) {
        val surfaceTexture = textureView.surfaceTexture ?: return
        surfaceTexture.setDefaultBufferSize(previewSize.width, previewSize.height)
        val previewSurface = Surface(surfaceTexture)

        imageReader = ImageReader.newInstance(previewSize.width, previewSize.height, ImageFormat.JPEG, 5)
        imageReader.setOnImageAvailableListener({ reader ->
            val image = reader.acquireLatestImage()
            image?.let {
                var bitmap = imageToBitmap(it)
                image.close()
                bitmap = rotateBitmap(bitmap)
                // post to main thread
                mainHandler.post { onImageCaptured(bitmap) }
            }
        }, backgroundHandler)

        cameraDevice?.createCaptureSession(listOf(previewSurface, imageReader.surface),
            object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    captureSession = session
                    val request = cameraDevice!!.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                        addTarget(previewSurface)
                    }
                    session.setRepeatingRequest(request.build(), null, backgroundHandler)
                }
                override fun onConfigureFailed(session: CameraCaptureSession) {}
            }, backgroundHandler)
    }


    fun captureImage(onCaptured: (Bitmap) -> Unit) {
        if (cameraDevice == null) return

        val captureRequest = cameraDevice!!.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
            addTarget(imageReader.surface)

            if (isFlashEnabled) {
                set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_SINGLE)
            } else {
                set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF)
            }
        }

        // ล้าง buffer เก่า
        while (imageReader.acquireNextImage() != null) {}

        imageReader.setOnImageAvailableListener({ reader ->
            val image = reader.acquireLatestImage()
            image?.let {
                var bitmap = imageToBitmap(it)
                image.close()
                bitmap = rotateBitmap(bitmap)
                onCaptured(bitmap)
            }
        }, backgroundHandler)

        captureSession?.capture(captureRequest.build(), null, backgroundHandler)
    }

    private fun imageToBitmap(image: android.media.Image): Bitmap {
        val buffer = image.planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }

    private fun rotateBitmap(bitmap: Bitmap): Bitmap {
        val matrix = Matrix()
        val rotation = if (lensFacing == CameraCharacteristics.LENS_FACING_FRONT)
            (360 - sensorOrientation) % 360 else sensorOrientation
        matrix.postRotate(rotation.toFloat())
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    fun setFocusOnTouch(x: Float, y: Float) {
        val cameraCharacteristics = cameraManager.getCameraCharacteristics(cameraId)
        val sensorArraySize = cameraCharacteristics.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return

        val focusX = (x / textureView.width.toFloat() * sensorArraySize.width()).toInt()
        val focusY = (y / textureView.height.toFloat() * sensorArraySize.height()).toInt()

        val focusRegion = MeteringRectangle(focusX, focusY, 200, 200, MeteringRectangle.METERING_WEIGHT_MAX)

        try {
            val captureRequestBuilder = cameraDevice!!.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
            captureRequestBuilder.addTarget(Surface(textureView.surfaceTexture))
            captureRequestBuilder.set(CaptureRequest.CONTROL_AF_REGIONS, arrayOf(focusRegion))
            captureRequestBuilder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO)
            captureRequestBuilder.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START)
            captureSession?.capture(captureRequestBuilder.build(), null, backgroundHandler)
        } catch (e: Exception) {
            Log.e("CameraHandler", "Manual focus error: ${e.message}")
        }
    }
}
