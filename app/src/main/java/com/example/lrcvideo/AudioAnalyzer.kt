package com.example.lrcvideo

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlin.math.sqrt

object AudioAnalyzer {

    fun analyze(
        context: Context,
        uri: Uri,
        durationMs: Long,
        bins: Int = 160
    ): FloatArray {
        require(bins > 0)

        val result = FloatArray(bins)
        val counts = IntArray(bins)

        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null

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

            if (audioTrack == -1) {
                throw IllegalStateException(
                    "В выбранном файле не найдена аудиодорожка"
                )
            }

            extractor.selectTrack(audioTrack)

            val inputFormat = extractor.getTrackFormat(audioTrack)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME)
                ?: throw IllegalStateException("Неизвестный аудиоформат")

            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(inputFormat, null, null, 0)
            decoder.start()

            val info = MediaCodec.BufferInfo()

            var inputEnded = false
            var outputEnded = false

            while (!outputEnded) {

                if (!inputEnded) {
                    val inputIndex = decoder.dequeueInputBuffer(10_000)

                    if (inputIndex >= 0) {
                        val inputBuffer =
                            decoder.getInputBuffer(inputIndex)
                                ?: throw IllegalStateException(
                                    "Не удалось получить входной буфер декодера"
                                )

                        val sampleSize = extractor.readSampleData(
                            inputBuffer,
                            0
                        )

                        if (sampleSize < 0) {
                            decoder.queueInputBuffer(
                                inputIndex,
                                0,
                                0,
                                0L,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputEnded = true
                        } else {
                            decoder.queueInputBuffer(
                                inputIndex,
                                0,
                                sampleSize,
                                extractor.sampleTime,
                                0
                            )
                            extractor.advance()
                        }
                    }
                }

                val outputIndex = decoder.dequeueOutputBuffer(
                    info,
                    10_000
                )

                when {
                    outputIndex >= 0 -> {
                        if (info.size > 0) {
                            val outputBuffer =
                                decoder.getOutputBuffer(outputIndex)

                            if (outputBuffer != null) {
                                outputBuffer.position(info.offset)
                                outputBuffer.limit(
                                    info.offset + info.size
                                )

                                val presentationTimeMs =
                                    info.presentationTimeUs / 1000L

                                val bin = (
                                    presentationTimeMs.toDouble() /
                                        durationMs.toDouble() * bins
                                    ).toInt().coerceIn(0, bins - 1)

                                val amplitude = calculateRms(
                                    outputBuffer.slice()
                                )

                                result[bin] += amplitude
                                counts[bin]++
                            }
                        }

                        if (
                            info.flags and
                            MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        ) {
                            outputEnded = true
                        }

                        decoder.releaseOutputBuffer(
                            outputIndex,
                            false
                        )
                    }

                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        // Декодер может изменить формат PCM.
                        // Анализ выполняется по 16-битным PCM-сэмплам.
                    }
                }
            }

            for (i in result.indices) {
                result[i] = if (counts[i] > 0) {
                    (result[i] / counts[i]).coerceIn(0f, 1f)
                } else {
                    0f
                }
            }

            return smooth(result)

        } finally {
            try {
                decoder?.stop()
            } catch (_: Exception) {
            }

            try {
                decoder?.release()
            } catch (_: Exception) {
            }

            extractor.release()
        }
    }

    private fun calculateRms(buffer: java.nio.ByteBuffer): Float {
        val samples = buffer.remaining() / 2

        if (samples <= 0) return 0f

        var sum = 0.0
        var count = 0

        while (buffer.remaining() >= 2) {
            val sample = buffer.short.toInt()
            val normalized = sample / 32768.0

            sum += normalized * normalized
            count++
        }

        if (count == 0) return 0f

        return sqrt(sum / count).toFloat().coerceIn(0f, 1f)
    }

    private fun smooth(input: FloatArray): FloatArray {
        if (input.size < 3) return input

        return FloatArray(input.size) { i ->
            val previous = input[(i - 1).coerceAtLeast(0)]
            val current = input[i]
            val next = input[(i + 1).coerceAtMost(input.lastIndex)]

            (previous * 0.2f + current * 0.6f + next * 0.2f)
                .coerceIn(0f, 1f)
        }
    }
}