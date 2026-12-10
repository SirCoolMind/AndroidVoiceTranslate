package com.voicetranslate.app.benchmark

import android.content.Context
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class WavAudio(
    val samples: FloatArray,
    val sampleRate: Int,
    val durationMs: Long
)

object WavReader {
    fun readAssetWav(context: Context, assetPath: String): WavAudio {
        context.assets.open(assetPath).use { stream ->
            return parseWav(stream)
        }
    }

    private fun parseWav(stream: InputStream): WavAudio {
        val bytes = stream.readBytes()
        require(bytes.size >= 44) { "WAV file too small" }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        val riff = String(bytes, 0, 4, Charsets.US_ASCII)
        val wave = String(bytes, 8, 4, Charsets.US_ASCII)
        require(riff == "RIFF" && wave == "WAVE") { "Not a valid RIFF/WAVE file" }

        var pos = 12
        var sampleRate = 16000
        var numChannels = 1
        var bitsPerSample = 16
        var dataOffset = -1
        var dataSize = 0

        while (pos + 8 <= bytes.size) {
            val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
            val chunkSize = buf.getInt(pos + 4)
            val payloadStart = pos + 8
            if (chunkId == "fmt " && payloadStart + 16 <= bytes.size) {
                numChannels = buf.getShort(payloadStart + 2).toInt() and 0xFFFF
                sampleRate = buf.getInt(payloadStart + 4)
                bitsPerSample = buf.getShort(payloadStart + 14).toInt() and 0xFFFF
            } else if (chunkId == "data") {
                dataOffset = payloadStart
                dataSize = chunkSize.coerceAtMost(bytes.size - payloadStart)
                break
            }
            val paddedSize = if (chunkSize % 2 == 1) chunkSize + 1 else chunkSize
            pos = payloadStart + paddedSize
        }

        require(dataOffset >= 0 && dataSize > 0) { "WAV data chunk missing" }
        require(bitsPerSample == 16) { "Only 16-bit PCM WAV supported (got $bitsPerSample)" }

        val frameCount = dataSize / (2 * numChannels)
        val floats = FloatArray(frameCount)
        var byteIdx = dataOffset
        for (i in 0 until frameCount) {
            var sum = 0f
            for (ch in 0 until numChannels) {
                val sample = buf.getShort(byteIdx)
                sum += sample / 32768.0f
                byteIdx += 2
            }
            floats[i] = (sum / numChannels).coerceIn(-1f, 1f)
        }

        val durationMs = (frameCount * 1000L) / sampleRate.coerceAtLeast(1)
        return WavAudio(samples = floats, sampleRate = sampleRate, durationMs = durationMs)
    }
}
