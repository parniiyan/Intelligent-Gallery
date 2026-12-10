package com.intelligentgallery.app.ml

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.intelligentgallery.app.domain.EmbeddingIndex
import java.io.File
import java.nio.LongBuffer

data class DeviceDiagnostics(
    val modelVersion: String = "not installed",
    val modelStorageMb: Double = 0.0,
    val downloadTimeSec: Double? = null,
    val textModelLoadMs: Long? = null,
    val coldTextLatencyMs: Long? = null,
    val lastTextLatencyMs: Long? = null,
    val visionModelLoadMs: Long? = null,
    val coldVisionLatencyMs: Long? = null,
    val lastVisionLatencyMs: Long? = null,
    val lastEndToEndMs: Long? = null,
    val nativeHeapMb: Double = 0.0,
)

class OnnxTextEncoder(
    private val modelDir: File,
) : AutoCloseable {
    private val env: OrtEnvironment = OrtEnvironment.getEnvironment()
    private var session: OrtSession? = null
    private var tokenizer: WordPieceTokenizer? = null

    var loadTimeMs: Long? = null
        private set

    @Synchronized
    fun ensureLoaded() {
        if (session != null && tokenizer != null) return
        val t0 = System.nanoTime()
        val vocabFile = File(modelDir, "vocab.txt")
        val modelFile = File(modelDir, "text_int8.onnx")
        require(vocabFile.exists() && modelFile.exists()) {
            "Verified model files missing in ${modelDir.absolutePath}"
        }
        tokenizer = WordPieceTokenizer.fromVocabFile(vocabFile, maxLength = 128)
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 4))
        }
        session = env.createSession(modelFile.absolutePath, opts)
        loadTimeMs = (System.nanoTime() - t0) / 1_000_000L
    }

    fun encode(query: String): Pair<FloatArray, Long> {
        ensureLoaded()
        val tok = checkNotNull(tokenizer)
        val ort = checkNotNull(session)

        val t0 = System.nanoTime()
        val encoded = tok.encode(query)
        val shape = longArrayOf(1L, encoded.inputIds.size.toLong())

        OnnxTensor.createTensor(env, LongBuffer.wrap(encoded.inputIds), shape).use { idsTensor ->
            OnnxTensor.createTensor(env, LongBuffer.wrap(encoded.attentionMask), shape).use { maskTensor ->
                ort.run(mapOf("input_ids" to idsTensor, "attention_mask" to maskTensor)).use { outputs ->
                    @Suppress("UNCHECKED_CAST")
                    val raw = (outputs[0].value as Array<FloatArray>)[0].copyOf()
                    EmbeddingIndex.l2NormalizeInPlace(raw)
                    val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
                    return raw to elapsedMs
                }
            }
        }
    }

    /** Encodes a weighted multi-prompt CLIP ensemble and returns the L2-normalized vector + total ms. */
    fun encodeEnsemble(prompts: List<WeightedPrompt>): Pair<FloatArray, Long> {
        require(prompts.isNotEmpty()) { "Prompt list cannot be empty" }
        if (prompts.size == 1) return encode(prompts.first().text)

        val t0 = System.nanoTime()
        var acc: FloatArray? = null
        for (p in prompts) {
            val (vec, _) = encode(p.text)
            if (acc == null) {
                acc = FloatArray(vec.size) { i -> vec[i] * p.weight }
            } else {
                for (i in vec.indices) acc[i] += vec[i] * p.weight
            }
        }
        val combined = checkNotNull(acc)
        EmbeddingIndex.l2NormalizeInPlace(combined)
        val totalMs = (System.nanoTime() - t0) / 1_000_000L
        return combined to totalMs
    }

    override fun close() {
        session?.close()
        session = null
    }
}
