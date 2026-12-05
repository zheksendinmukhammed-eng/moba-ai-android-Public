package com.mobaai.analyzer

import android.media.Image
import org.json.JSONObject
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * Детектор состояния игры по кадру экрана (OpenCV, только чтение пикселей):
 *  - красные HP-бары => герои противника;
 *  - зелёный/синий HP-бар героя внизу => своё HP и мана;
 *  - миникарта (нижний левый угол) => точки союзников и врагов.
 */
class Detector {

    data class Blob(val cx: Float, val cy: Float, val area: Float)

    fun analyze(image: Image): ScreenState? {
        val width = image.width
        val height = image.height
        val planes = image.planes
        val buffer = planes[0].buffer
        val rowStride = planes[0].rowStride
        val pixelStride = planes[0].pixelStride

        val rgba = Mat(height, width, org.opencv.core.CvType.CV_8UC4)
        val rowBytes = width * pixelStride
        val rowData = ByteArray(rowBytes)
        for (y in 0 until height) {
            buffer.position(y * rowStride)
            buffer.get(rowData, 0, rowBytes)
            rgba.put(y, 0, rowData)
        }
        val hsv = Mat()
        Imgproc.cvtColor(rgba, hsv, Imgproc.COLOR_RGBA2BGR)
        Imgproc.cvtColor(hsv, hsv, Imgproc.COLOR_BGR2HSV)
        rgba.release()

        val enemyBlobs = detectMaskBlobs(
            hsv, Scalar(0.0, 120.0, 120.0), Scalar(8.0, 255.0, 255.0),
            Scalar(170.0, 120.0, 120.0), Scalar(180.0, 255.0, 255.0),
            minArea = 40.0
        )
        val greenBlobs = detectMaskBlobs(
            hsv, Scalar(35.0, 80.0, 120.0), Scalar(85.0, 255.0, 255.0),
            null, null, minArea = 200.0
        )
        val minimapEnemies = detectMaskBlobs(
            crop(hsv, 0.0, 0.62, 0.38, 1.0),
            Scalar(0.0, 100.0, 150.0), Scalar(10.0, 255.0, 255.0),
            Scalar(170.0, 100.0, 150.0), Scalar(180.0, 255.0, 255.0),
            minArea = 6.0
        )
        val minimapAllies = detectMaskBlobs(
            crop(hsv, 0.0, 0.62, 0.38, 1.0),
            Scalar(90.0, 80.0, 150.0), Scalar(130.0, 255.0, 255.0),
            null, null, minArea = 6.0
        )
        hsv.release()

        val selfBar = greenBlobs.filter { it.cy > 0.78f && it.area > 300f }
            .maxByOrNull { it.area }
        val selfHp = if (selfBar != null) estimateBarFraction(selfBar) else 0.5f

        val enemyHeroes = enemyBlobs.filter { it.cy < 0.75f && it.area > 60f }
            .groupBy { (it.cx * 20).toInt() }.size

        val manaPct = 0.5f

        return ScreenState(
            selfHpPct = selfHp.coerceIn(0f, 1f),
            selfManaPct = manaPct,
            enemyHeroes = enemyHeroes,
            allyHeroes = greenBlobs.count { it.cy < 0.75f },
            enemiesOnMinimap = minimapEnemies.map { Blob(it.cx, it.cy, it.area) }.map { it.cx to it.cy },
            alliesOnMinimap = minimapAllies.map { it.cx to it.cy },
            towerBars = 0
        )
    }

    private fun estimateBarFraction(blob: Blob): Float {
        return (blob.area.coerceAtMost(1f)).coerceIn(0.05f, 1f)
    }

    private fun crop(src: Mat, x0: Double, y0: Double, x1: Double, y1: Double): Mat {
        val cols = src.cols()
        val rows = src.rows()
        val region = org.opencv.core.Rect(
            (cols * x0).toInt(), (rows * y0).toInt(),
            (cols * (x1 - x0)).toInt(), (rows * (y1 - y0)).toInt()
        )
        return Mat(src, region)
    }

    private fun detectMaskBlobs(
        hsv: Mat,
        lo1: Scalar, hi1: Scalar,
        lo2: Scalar?, hi2: Scalar?,
        minArea: Double
    ): List<Blob> {
        val mask = Mat()
        Core.inRange(hsv, lo1, hi1, mask)
        if (lo2 != null && hi2 != null) {
            val mask2 = Mat()
            Core.inRange(hsv, lo2, hi2, mask2)
            Core.bitwise_or(mask, mask2, mask)
            mask2.release()
        }
        Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0)))
        val contours = ArrayList<MatOfPoint>()
        val hierarchy = Mat()
        Imgproc.findContours(mask, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
        hierarchy.release()
        mask.release()
        val blobs = ArrayList<Blob>()
        for (c in contours) {
            val area = Imgproc.contourArea(c)
            if (area < minArea) continue
            val mu = Imgproc.moments(c)
            if (mu.m00 == 0.0) continue
            blobs.add(
                Blob(
                    (mu.m10 / mu.m00 / hsv.cols()).toFloat(),
                    (mu.m01 / mu.m00 / hsv.rows()).toFloat(),
                    (area / (hsv.cols() * hsv.rows())).toFloat()
                )
            )
        }
        c_release(contours)
        return blobs
    }

    private fun c_release(contours: List<MatOfPoint>) {
        for (c in contours) c.release()
    }
}

data class ScreenState(
    val selfHpPct: Float,
    val selfManaPct: Float,
    val enemyHeroes: Int,
    val allyHeroes: Int,
    val enemiesOnMinimap: List<Pair<Float, Float>>,
    val alliesOnMinimap: List<Pair<Float, Float>>,
    val towerBars: Int
) {
    fun toJson(): JSONObject = JSONObject()
}
