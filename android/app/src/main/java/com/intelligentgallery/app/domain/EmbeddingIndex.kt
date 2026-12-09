package com.intelligentgallery.app.domain

import kotlin.math.sqrt

class EmbeddingIndex(
    val dim: Int,
    private val vectors: Array<FloatArray>,
) {
    val size: Int get() = vectors.size

    fun vectorAt(index: Int): FloatArray = vectors[index]

    fun append(extraVectors: List<FloatArray>): EmbeddingIndex {
        if (extraVectors.isEmpty()) return this
        extraVectors.forEach {
            require(it.size == dim) { "Extra vector dim ${it.size} != $dim" }
        }
        val combined = Array(vectors.size + extraVectors.size) { i ->
            if (i < vectors.size) vectors[i] else extraVectors[i - vectors.size]
        }
        return EmbeddingIndex(dim = dim, vectors = combined)
    }

    companion object {
        fun fromFp16Bytes(bytes: ByteArray, count: Int, dim: Int): EmbeddingIndex {
            require(bytes.size == count * dim * 2) {
                "Expected ${count * dim * 2} bytes for ${count}x$dim FP16 index, got ${bytes.size}"
            }
            val vectors = Array(count) { FloatArray(dim) }
            var offset = 0
            for (i in 0 until count) {
                val vec = vectors[i]
                for (j in 0 until dim) {
                    val lo = bytes[offset].toInt() and 0xFF
                    val hi = bytes[offset + 1].toInt() and 0xFF
                    offset += 2
                    vec[j] = halfToFloat((hi shl 8) or lo)
                }
                l2NormalizeInPlace(vec)
            }
            return EmbeddingIndex(dim = dim, vectors = vectors)
        }

        fun l2NormalizeInPlace(vec: FloatArray) {
            var sumSq = 0.0
            for (x in vec) sumSq += x * x
            val norm = sqrt(sumSq).toFloat()
            if (norm > 1e-12f) {
                for (i in vec.indices) vec[i] /= norm
            }
        }

        /** Pure Kotlin IEEE-754 binary16 (little-endian) to binary32 decoder. */
        fun halfToFloat(bits: Int): Float {
            val sign = (bits and 0x8000) shl 16
            val exp = (bits ushr 10) and 0x1F
            val mant = bits and 0x03FF
            val floatBits = when {
                exp == 0 -> {
                    if (mant == 0) {
                        sign
                    } else {
                        var m = mant
                        var e = -14
                        while ((m and 0x0400) == 0) {
                            m = m shl 1
                            e--
                        }
                        m = m and 0x03FF
                        sign or ((e + 127) shl 23) or (m shl 13)
                    }
                }
                exp == 31 -> sign or 0x7F800000 or (mant shl 13)
                else -> sign or ((exp + 112) shl 23) or (mant shl 13)
            }
            return Float.fromBits(floatBits)
        }
    }
}
