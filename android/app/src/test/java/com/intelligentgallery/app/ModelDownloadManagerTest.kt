package com.intelligentgallery.app

import com.intelligentgallery.app.ml.ByteDownloader
import com.intelligentgallery.app.ml.ModelDownloadManager
import com.intelligentgallery.app.ml.ModelFileSpec
import com.intelligentgallery.app.ml.ModelManifest
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ModelDownloadManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun manifestFor(version: String, files: Map<String, ByteArray>): ModelManifest {
        return ModelManifest(
            version = version,
            modelId = "test-model",
            embeddingDim = 512,
            provisionalTextThreshold = 0.2664f,
            totalSizeBytes = files.values.sumOf { it.size.toLong() },
            files = files.map { (name, bytes) ->
                ModelFileSpec(
                    filename = name,
                    sizeBytes = bytes.size.toLong(),
                    sha256 = ModelDownloadManager.sha256Hex(bytes),
                )
            },
        )
    }

    @Test
    fun downloadsVerifiesSha256AndAtomicallyActivatesBundle() = runTest {
        val payloads = mapOf(
            "vision_int8.onnx" to "vision-bytes-v1".toByteArray(),
            "text_int8.onnx" to "text-bytes-v1".toByteArray(),
            "vocab.txt" to "[PAD]\n[UNK]\n[CLS]\n[SEP]\n".toByteArray(),
        )
        val manifest = manifestFor("1.0.0", payloads)
        val downloader = ByteDownloader { filename, destPart, _, onChunk ->
            val bytes = payloads.getValue(filename)
            destPart.writeBytes(bytes)
            onChunk(bytes.size.toLong())
        }

        val manager = ModelDownloadManager(
            modelsRootDir = tempFolder.newFolder("models"),
            baseUrl = "https://example.invalid/models/",
            downloader = downloader,
            freeSpaceProvider = { 1_000_000_000L },
        )

        assertNull(manager.activeBundleDir(manifest))
        val result = manager.ensureInstalled(manifest) {}
        assertTrue("Expected success, got $result", result.isSuccess)

        val active = manager.activeBundleDir(manifest)
        assertNotNull(active)
        assertEquals("vision-bytes-v1", File(active!!, "vision_int8.onnx").readText())
    }

    @Test
    fun rejectsCorruptedDownloadAndPreservesPreviouslyValidModel() = runTest {
        val root = tempFolder.newFolder("models_preserve")
        val v1Payloads = mapOf("text_int8.onnx" to "good-v1".toByteArray())
        val v1Manifest = manifestFor("1.0.0", v1Payloads)

        val goodManager = ModelDownloadManager(
            modelsRootDir = root,
            baseUrl = "https://example.invalid/",
            downloader = { name, dst, _, onChunk ->
                val b = v1Payloads.getValue(name)
                dst.writeBytes(b)
                onChunk(b.size.toLong())
            },
            freeSpaceProvider = { 1_000_000_000L },
        )
        assertTrue(goodManager.ensureInstalled(v1Manifest) {}.isSuccess)
        val v1Dir = goodManager.activeBundleDir(v1Manifest)!!

        // Attempt upgrade to v2.0.0 with corrupted payload
        val v2Expected = mapOf("text_int8.onnx" to "expected-v2".toByteArray())
        val v2Manifest = manifestFor("2.0.0", v2Expected)
        val corruptManager = ModelDownloadManager(
            modelsRootDir = root,
            baseUrl = "https://example.invalid/",
            downloader = { _, dst, _, onChunk ->
                val bad = "CORRUPTED-BYTES".toByteArray()
                dst.writeBytes(bad)
                onChunk(bad.size.toLong())
            },
            freeSpaceProvider = { 1_000_000_000L },
        )
        val upgradeResult = corruptManager.ensureInstalled(v2Manifest) {}
        assertTrue(upgradeResult.isFailure)

        // Previously valid v1.0.0 model is still intact and active
        assertTrue(v1Dir.exists())
        assertEquals("good-v1", File(v1Dir, "text_int8.onnx").readText())
        assertEquals(v1Dir, goodManager.activeBundleDir(v1Manifest))
    }

    @Test
    fun failsGracefullyWhenInsufficientFreeSpace() = runTest {
        val manifest = manifestFor("1.0.0", mapOf("text_int8.onnx" to ByteArray(1024)))
        val manager = ModelDownloadManager(
            modelsRootDir = tempFolder.newFolder("models_low_space"),
            baseUrl = "https://example.invalid/",
            downloader = { _, _, _, _ -> error("Should not start download") },
            freeSpaceProvider = { 10L }, // far below required + buffer
        )
        val result = manager.ensureInstalled(manifest) {}
        assertFalse(result.isSuccess)
        assertTrue(result.exceptionOrNull()?.message?.contains("storage", ignoreCase = true) == true)
    }
}
