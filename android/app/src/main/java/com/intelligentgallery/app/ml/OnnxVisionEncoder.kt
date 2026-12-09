package com.intelligentgallery.app.ml

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import com.intelligentgallery.app.domain.EmbeddingIndex
import java.io.File
import java.nio.FloatBuffer

/**
 * Runs the exact same openai/clip-vit-base-patch32 INT8 vision encoder (vision_int8.onnx)
 * used to generate dataset/embeddings.fp16.bin, guaranteeing a shared 512-dim vector space.
 */
class OnnxVisionEncoder(
    private val modelDir: File,
) : AutoCloseable {
    private val env: OrtEnvironment = OrtEnvironment.getEnvironment()
    private var session: OrtSession? = null

    var loadTimeMs: Long? = null
        private set

    @Synchronized
    fun ensureLoaded() {
        if (session != null) return
        val t0 = System.nanoTime()
        val modelFile = File(modelDir, "vision_int8.onnx")
        require(modelFile.exists()) {
            "Verified vision_int8.onnx missing in ${modelDir.absolutePath}"
        }
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 4))
        }
        session = env.createSession(modelFile.absolutePath, opts)
        loadTimeMs = (System.nanoTime() - t0) / 1_000_000L
    }

    fun encode(bitmap: Bitmap): Pair<FloatArray, Long> {
        ensureLoaded()
        val ort = checkNotNull(session)

        val t0 = System.nanoTime()
        val chw = ClipImagePreprocessor.preprocessBitmap(bitmap)
        val shape = longArrayOf(
            1L,
            3L,
            ClipImagePreprocessor.IMAGE_SIZE.toLong(),
            ClipImagePreprocessor.IMAGE_SIZE.toLong(),
        )

        OnnxTensor.createTensor(env, FloatBuffer.wrap(chw), shape).use { pixelTensor ->
            ort.run(mapOf("pixel_values" to pixelTensor)).use { outputs ->
                @Suppress("UNCHECKED_CAST")
                val raw = (outputs[0].value as Array<FloatArray>)[0].copyOf()
                EmbeddingIndex.l2NormalizeInPlace(raw)
                val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
                return raw to elapsedMs
            }
        }
    }

    override fun close() {
        session?.close()
        session = null
    }
}
