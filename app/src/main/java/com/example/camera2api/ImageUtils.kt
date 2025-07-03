package com.example.camera2api

import android.graphics.Bitmap
import com.example.camera2api.ui.theme.ProcessedImageResponse // Import ถูกต้อง
import java.io.ByteArrayOutputStream
import okhttp3.MultipartBody
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

object ImageUtils {

    fun bitmapToMultipart(bitmap: Bitmap): MultipartBody.Part {
        val byteArrayOutputStream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 80, byteArrayOutputStream)
        val byteArray = byteArrayOutputStream.toByteArray()

        val requestBody = byteArray.toRequestBody("image/jpeg".toMediaTypeOrNull())
        return MultipartBody.Part.createFormData("file", "image.jpg", requestBody)
    }

    // ฟังก์ชัน drawDetections ที่แก้ไขแล้ว
    fun drawDetections(image: Mat, detectionResponse: ProcessedImageResponse) {
        // แก้ไข #1: เข้าถึง list of detections ผ่าน detection_data
        detectionResponse.detection_data.detections.forEach { detection ->
            // แก้ไข #2: ใช้ชื่อ property ที่ถูกต้องจากคลาส Detection
            val bbox = detection.bbox // เป็น List<Float> [x1, y1, x2, y2]
            val label = detection.`class` // ใช้ backticks เพราะ class เป็น keyword
            val confidence = detection.confidence

            // ตรวจสอบว่า bbox มีขนาดที่ถูกต้อง (อย่างน้อย 4 elements)
            if (bbox.size < 4) {
                // อาจจะ log error หรือข้าม detection นี้ไป
                System.err.println("Invalid bbox size: ${bbox.size}")
                return@forEach // ข้ามการวนลูปนี้
            }

            // แก้ไข #3: คำนวณ x, y, width, height จาก bbox [x1, y1, x2, y2]
            val x1 = bbox[0].toDouble()
            val y1 = bbox[1].toDouble()
            val x2 = bbox[2].toDouble()
            val y2 = bbox[3].toDouble()

            val x = x1
            val y = y1
            val width = x2 - x1
            val height = y2 - y1

            // ตรวจสอบว่า width และ height เป็นค่าบวก
            if (width <= 0 || height <= 0) {
                System.err.println("Invalid bbox dimensions: width=$width, height=$height")
                return@forEach // ข้ามการวนลูปนี้
            }


            // 1. วาดกรอบ Bounding Box
            val colorBox = Scalar(0.0, 255.0, 0.0, 255.0)
            Imgproc.rectangle(
                image,
                Point(x, y),
                Point(x + width, y + height), // ใช้ x, y, width, height ที่คำนวณใหม่
                colorBox,
                2
            )

            // 2. เตรียมข้อความและตั้งค่าการวาด
            val text = "$label (${String.format("%.2f", confidence)})"
            val fontFace = Imgproc.FONT_HERSHEY_SIMPLEX
            val baseFontScale = 0.7
            val imageWidthForScale = image.width().coerceAtLeast(1)
            val fontScale = (imageWidthForScale / 800.0 * baseFontScale).coerceAtLeast(0.5)
            val thicknessText = (imageWidthForScale / 400.0).coerceAtLeast(1.0).toInt().coerceAtLeast(1)
            val textColor = Scalar(255.0, 255.0, 255.0, 255.0)

            // 3. คำนวณขนาดของข้อความเพื่อสร้างพื้นหลัง
            val baseline = IntArray(1)
            val textSize: Size = Imgproc.getTextSize(text, fontFace, fontScale, thicknessText, baseline)

            // 4. กำหนดตำแหน่งสำหรับพื้นหลังและข้อความ
            val textPadding = 5.0
            var textBgY = y - textSize.height - textPadding - baseline[0]
            if (textBgY < textPadding) {
                textBgY = y + height + textPadding
            }
            val textX = x
            val textBaselineY = textBgY + textSize.height

            // 5. วาดพื้นหลังสำหรับข้อความ
            val backgroundColor = Scalar(0.0, 0.0, 0.0, 180.0)
            Imgproc.rectangle(
                image,
                Point(textX, textBgY),
                Point(textX + textSize.width + textPadding, textBgY + textSize.height + baseline[0] + textPadding),
                backgroundColor,
                Imgproc.FILLED
            )

            // 6. วาดข้อความทับบนพื้นหลัง
            Imgproc.putText(
                image,
                text,
                Point(textX + (textPadding / 2), textBaselineY),
                fontFace,
                fontScale,
                textColor,
                thicknessText,
                Imgproc.LINE_AA
            )
        }
    }
}