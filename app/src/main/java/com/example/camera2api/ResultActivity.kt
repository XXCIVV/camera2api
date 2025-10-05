package com.example.camera2api

import android.annotation.SuppressLint
import android.os.Bundle
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.camera2api.ui.theme.ProcessedImageResponse
import kotlinx.coroutines.launch
import okhttp3.MultipartBody
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.android.OpenCVLoader
import androidx.core.graphics.createBitmap

class ResultActivity : AppCompatActivity() {

    private lateinit var imageView: ImageView
    private lateinit var statusTextView: TextView

    @SuppressLint("ShowToast")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_result)

        imageView = findViewById(R.id.resultImageView)
        statusTextView = findViewById(R.id.statusTextView)
        OpenCVLoader.initDebug()

        val bitmap = ImageHolder.bitmap
        val matImage = Mat()
        Utils.bitmapToMat(bitmap, matImage)

        lifecycleScope.launch {
            try {
                val part: MultipartBody.Part? = bitmap?.let { ImageUtils.bitmapToMultipart(it) }
                val response = part?.let { RetrofitClient.apiService.uploadImage(it) }

                if (response != null) {
                    if (response.isSuccessful) {
                        val detectionResponse: ProcessedImageResponse? = response.body()
                        detectionResponse?.let {
                            // วาดกรอบวัตถุที่ตรวจจับได้
                            ImageUtils.drawDetections(matImage, it)

                            // แปลง Mat -> Bitmap
                            val resultBitmap = createBitmap(matImage.cols(), matImage.rows())
                            Utils.matToBitmap(matImage, resultBitmap)
                            imageView.setImageBitmap(resultBitmap)

                            // 🔍 วิเคราะห์ตำแหน่งยา
                            val message = ImageUtils.analyzePillPosition(resultBitmap)
                            statusTextView.text = message
                        }
                    } else {
                        Toast.makeText(
                            this@ResultActivity,
                            "API error: ${response.code()}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(
                    this@ResultActivity,
                    "Upload failed: ${e.message}",
                    Toast.LENGTH_LONG
                )
            }
        }
    }

}
