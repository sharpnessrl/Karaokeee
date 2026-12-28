
package com.example.lrcvideo

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlin.math.abs
import kotlin.math.sqrt

object AudioAnalyzer {

    fun analyze(
        context: Context,
        uri: Uri,
        buckets: Int = 600
    ): FloatArray {
        val extractor = MediaExtractor()
        val samples = ArrayList<Float>()

        try {
            extractor.setDataSource(
                context,
                uri,
                null
            )

            var audioTrack = -1

            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME)

                if (mime?.startsWith("audio/") == true) {
                    audioTrack = i
                    break
                }
            }

            if (audioTrack < 0) {
                return FloatArray(buckets)
            }

            extractor.selectTrack(audioTrack)

            val buffer = java.nio.ByteBuffer.allocate(1024 * 1024)

            while (true) {
                buffer.clear()

                val size = extractor.readSampleData(buffer, 0)
                if (size <= 0) break

                val data = ByteArray(size)
                buffer.position(0)
                buffer.get(data)

                var sum = 0.0
                var count = 0

                var i = 0
                while (i + 1 < data.size) {
                    val sample = (
                        (data[i + 1].toInt() shl 8) or
                            (data[i].toInt() and 0xff)
                        ).toShort()

                    sum += sample.toDouble() * sample.toDouble()
                    count++

                    i += 2
                }

                if (count > 0) {
                    samples.add(
                        sqrt(sum / count).toFloat() / 32768f
                    )
                }

                extractor.advance()
            }
        } catch (_: Exception) {
            return FloatArray(buckets)
        } finally {
            extractor.release()
        }

        if (samples.isEmpty()) return FloatArray(buckets)

        val result = FloatArray(buckets)

        for (i in result.indices) {
            val start = i * samples.size / buckets
            val end = ((i + 1) * samples.size / buckets)
                .coerceAtMost(samples.size)

            if (end <= start) continue

            var sum = 0f

            for (j in start until end) {
                sum += samples[j]
            }

            result[i] = (sum / (end - start))
                .coerceIn(0f, 1f)
        }

        return result
    }
}
