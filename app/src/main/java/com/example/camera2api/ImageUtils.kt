package com.example.camera2api

import android.graphics.*
import com.example.camera2api.ui.theme.ProcessedImageResponse
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import org.opencv.android.Utils
import org.opencv.core.Scalar
import org.opencv.core.Point
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.random.Random

object ImageUtils {

    // 🔹 แปลง Bitmap → Multipart สำหรับส่ง API
    fun bitmapToMultipart(bitmap: Bitmap): MultipartBody.Part {
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, stream)
        val byteArray = stream.toByteArray()
        val requestFile = byteArray.toRequestBody("image/jpeg".toMediaTypeOrNull())
        return MultipartBody.Part.createFormData("file", "upload.jpg", requestFile)
    }

    // 🔹 วาดกรอบ + Label จาก YOLO detection
    fun drawDetections(mat: Mat, processedImageResponse: ProcessedImageResponse) {
        // สร้างสีประจำคลาส
        val classColors = mutableMapOf<String, Scalar>()

        processedImageResponse.detection_data.detections.forEach { detection ->
            val label = detection.`class`
            val conf = detection.confidence
            val bbox = detection.bbox

            if (bbox.size == 4) {
                // สีประจำคลาส (สุ่ม)
                val color = classColors.getOrPut(label) {
                    Scalar(
                        Random.nextInt(80, 255).toDouble(),
                        Random.nextInt(80, 255).toDouble(),
                        Random.nextInt(80, 255).toDouble()
                    )
                }

                val left = bbox[0].toDouble()
                val top = bbox[1].toDouble()
                val right = bbox[2].toDouble()
                val bottom = bbox[3].toDouble()

                // วาดกรอบ
                Imgproc.rectangle(mat, Point(left, top), Point(right, bottom), color, 3)

                // Label text
                val labelText = "$label ${(conf * 100).toInt()}%"

                // ขนาดข้อความ
                val baseLine = IntArray(1)
                val textSize = Imgproc.getTextSize(labelText, Imgproc.FONT_HERSHEY_SIMPLEX, 0.8, 2, baseLine)

                // วาดพื้นหลังข้อความ
                Imgproc.rectangle(
                    mat,
                    Point(left, top - textSize.height - 10),
                    Point(left + textSize.width + 10, top),
                    color,
                    Imgproc.FILLED
                )

                // คำนวณสีข้อความให้ contrast
                val brightness = 0.299 * color.`val`[2] + 0.587 * color.`val`[1] + 0.114 * color.`val`[0]
                val textColor = if (brightness < 150) Scalar(255.0, 255.0, 255.0) else Scalar(0.0, 0.0, 0.0)

                // วาดข้อความ
                Imgproc.putText(
                    mat,
                    labelText,
                    Point(left + 5, top - 5),
                    Imgproc.FONT_HERSHEY_SIMPLEX,
                    0.8,
                    textColor,
                    2
                )
            }
        }
    }

    // 🔹 วิเคราะห์ตำแหน่งยา
    fun analyzePillPosition(bitmap: Bitmap): String {
        val src = Mat()
        Utils.bitmapToMat(bitmap, src)

        val gray = Mat()
        Imgproc.cvtColor(src, gray, Imgproc.COLOR_BGR2GRAY)
        Imgproc.GaussianBlur(gray, gray, Size(5.0, 5.0), 0.0)

        val thresh = Mat()
        Imgproc.threshold(gray, thresh, 0.0, 255.0, Imgproc.THRESH_BINARY + Imgproc.THRESH_OTSU)

        val contours = mutableListOf<MatOfPoint>()
        val hierarchy = Mat()
        Imgproc.findContours(thresh, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)

        if (contours.isEmpty()) {
            releaseMats(src, gray, thresh, hierarchy)
            return "❌ ไม่พบวัตถุ โปรดวางยาให้ชัดเจนในภาพ"
        }

        val largestContour = contours.maxByOrNull { Imgproc.contourArea(it) } ?: contours[0]
        val rect = Imgproc.boundingRect(largestContour)

        val imageCenterX = src.cols() / 2.0
        val imageCenterY = src.rows() / 2.0
        val pillCenterX = rect.x + rect.width / 2.0
        val pillCenterY = rect.y + rect.height / 2.0

        val dx = abs(pillCenterX - imageCenterX)
        val dy = abs(pillCenterY - imageCenterY)

        val brightness = Core.mean(gray).`val`[0]
        val msg = when {
            brightness < 50 -> "💡 แสงน้อยเกินไป โปรดเพิ่มแสงสว่าง"
            dx > src.cols() * 0.15 || dy > src.rows() * 0.15 -> "📏 โปรดวางยาให้อยู่กลางภาพ"
            rect.width < src.cols() * 0.2 -> "🔍 วัตถุเล็กเกินไป โปรดเข้าใกล้ยาอีกหน่อย"
            else -> "✅ ดีมาก! พร้อมสำหรับการถ่ายภาพ"
        }

        releaseMats(src, gray, thresh, hierarchy)
        return msg
    }

    private fun releaseMats(vararg mats: Mat) {
        for (m in mats) m.release()
    }
}
