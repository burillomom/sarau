package app.sarau.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.ui.graphics.Color
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

object DynamicTintExtractor {
    private const val BUCKET_COUNT = 24
    private const val DEGREES_PER_BUCKET = 360f / BUCKET_COUNT
    private val MONOCHROME_FALLBACK = Color(0xFFC8CCD4)

    suspend fun extractAccent(context: Context, imageUrl: String): Color? =
        withContext(Dispatchers.Default) {
            runCatching {
                val loader = context.imageLoader
                val request = ImageRequest.Builder(context)
                    .data(imageUrl)
                    .size(48, 48)
                    .allowHardware(false)
                    .build()
                val result = loader.execute(request) as? SuccessResult ?: return@withContext null
                val bitmap = (result.drawable as? BitmapDrawable)?.bitmap ?: return@withContext null
                computeDominantAccent(bitmap)
            }.getOrNull()
        }

    private fun computeDominantAccent(bitmap: Bitmap): Color {
        val width = bitmap.width
        val height = bitmap.height
        val hsv = FloatArray(3)

        val bucketWeight = DoubleArray(BUCKET_COUNT)
        val bucketSin = DoubleArray(BUCKET_COUNT)
        val bucketCos = DoubleArray(BUCKET_COUNT)
        val bucketSat = DoubleArray(BUCKET_COUNT)
        val bucketVal = DoubleArray(BUCKET_COUNT)

        for (y in 0 until height) {
            for (x in 0 until width) {
                val pixel = bitmap.getPixel(x, y)
                android.graphics.Color.colorToHSV(pixel, hsv)
                val hue = hsv[0]
                val sat = hsv[1]
                val value = hsv[2]

                // Skip near-black, near-white, and muddy gray pixels.
                if (value < 0.14f) continue
                if (value > 0.97f && sat < 0.18f) continue
                if (sat < 0.14f) continue

                val weight = ((sat * sat * 3.0f + sat * 0.6f) * (0.4f + value * 0.6f)).toDouble()
                val bucket = ((hue / DEGREES_PER_BUCKET).toInt()).coerceIn(0, BUCKET_COUNT - 1)
                val rad = Math.toRadians(hue.toDouble())

                bucketWeight[bucket] += weight
                bucketSin[bucket] += sin(rad) * weight
                bucketCos[bucket] += cos(rad) * weight
                bucketSat[bucket] += sat * weight
                bucketVal[bucket] += value * weight
            }
        }

        var peakIdx = -1
        var peakWeight = 0.0
        for (i in 0 until BUCKET_COUNT) {
            if (bucketWeight[i] > peakWeight) {
                peakWeight = bucketWeight[i]
                peakIdx = i
            }
        }

        if (peakIdx < 0 || peakWeight <= 0.0) {
            return MONOCHROME_FALLBACK
        }

        // Blend immediate neighbor buckets when strong so red wrap-around at 0/360 stays smooth.
        val prevIdx = (peakIdx + BUCKET_COUNT - 1) % BUCKET_COUNT
        val nextIdx = (peakIdx + 1) % BUCKET_COUNT
        val threshold = peakWeight * 0.35

        var totalW = bucketWeight[peakIdx]
        var totalSin = bucketSin[peakIdx]
        var totalCos = bucketCos[peakIdx]
        var totalSat = bucketSat[peakIdx]
        var totalVal = bucketVal[peakIdx]

        for (neighbor in intArrayOf(prevIdx, nextIdx)) {
            if (bucketWeight[neighbor] >= threshold) {
                totalW += bucketWeight[neighbor]
                totalSin += bucketSin[neighbor]
                totalCos += bucketCos[neighbor]
                totalSat += bucketSat[neighbor]
                totalVal += bucketVal[neighbor]
            }
        }

        val avgHue = ((Math.toDegrees(atan2(totalSin / totalW, totalCos / totalW)) + 360.0) % 360.0).toFloat()
        val avgSat = (totalSat / totalW).toFloat().coerceIn(0.48f, 0.76f)
        val avgVal = (totalVal / totalW).toFloat().coerceIn(0.82f, 0.94f)
        return Color(android.graphics.Color.HSVToColor(floatArrayOf(avgHue, avgSat, avgVal)))
    }
}
