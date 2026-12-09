package com.intelligentgallery.app.ml

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

@Serializable
data class ModelManifest(
    val version: String,
    @SerialName("model_id") val modelId: String,
    @SerialName("embedding_dim") val embeddingDim: Int,
    @SerialName("provisional_text_threshold") val provisionalTextThreshold: Float = 0.2664f,
    @SerialName("total_size_bytes") val totalSizeBytes: Long,
    val files: List<ModelFileSpec>,
)

@Serializable
data class ModelFileSpec(
    val filename: String,
    @SerialName("size_bytes") val sizeBytes: Long,
    val sha256: String,
)

data class DownloadProgress(
    val currentFile: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val statusText: String,
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

fun interface ByteDownloader {
    suspend fun download(
        filename: String,
        destPartFile: File,
        expectedBytes: Long,
        onBytesDelta: (Long) -> Unit,
    )
}

class ModelDownloadManager(
    private val modelsRootDir: File,
    private val baseUrl: String = DEFAULT_RELEASE_BASE_URL,
    private val downloader: ByteDownloader = HttpResumeDownloader(baseUrl),
    private val freeSpaceProvider: () -> Long = { modelsRootDir.usableSpace },
) {
    private val activePointerFile = File(modelsRootDir, "active_version.txt")

    fun activeBundleDir(manifest: ModelManifest): File? {
        val activeVersion = activePointerFile.takeIf { it.exists() }?.readText()?.trim()
        if (activeVersion != manifest.version) return null
        val dir = versionDir(manifest.version)
        val allPresent = manifest.files.all { spec ->
            val f = File(dir, spec.filename)
            f.exists() && f.length() == spec.sizeBytes
        }
        return if (allPresent) dir else null
    }

    fun actualBundleSizeBytes(manifest: ModelManifest): Long {
        val dir = activeBundleDir(manifest) ?: return 0L
        return manifest.files.sumOf { File(dir, it.filename).length() }
    }

    suspend fun ensureInstalled(
        manifest: ModelManifest,
        onProgress: (DownloadProgress) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            activeBundleDir(manifest)?.let { return@runCatching it }

            modelsRootDir.mkdirs()
            val requiredBytes = manifest.totalSizeBytes + FREE_SPACE_SAFETY_BUFFER_BYTES
            val availableBytes = freeSpaceProvider()
            if (availableBytes < requiredBytes) {
                val needMb = requiredBytes / (1024 * 1024)
                val haveMb = availableBytes / (1024 * 1024)
                throw IllegalStateException(
                    "Insufficient storage space: need ~$needMb MB free, only $haveMb MB available.",
                )
            }

            val stagingDir = File(modelsRootDir, "staging_v${manifest.version}").apply { mkdirs() }
            var completedBeforeFile = 0L

            for (spec in manifest.files) {
                val partFile = File(stagingDir, "${spec.filename}.part")
                val verifiedFile = File(stagingDir, spec.filename)

                // If already verified from an earlier interrupted run, skip re-downloading this file
                if (verifiedFile.exists() && verifiedFile.length() == spec.sizeBytes &&
                    sha256File(verifiedFile).equals(spec.sha256, ignoreCase = true)
                ) {
                    completedBeforeFile += spec.sizeBytes
                    onProgress(
                        DownloadProgress(
                            currentFile = spec.filename,
                            downloadedBytes = completedBeforeFile,
                            totalBytes = manifest.totalSizeBytes,
                            statusText = "Verified ${spec.filename}",
                        ),
                    )
                    continue
                }

                // Resume from existing .part if smaller than expected; otherwise reset corrupted partial
                if (partFile.exists() && partFile.length() > spec.sizeBytes) {
                    partFile.delete()
                }
                var fileDownloaded = if (partFile.exists()) partFile.length() else 0L
                onProgress(
                    DownloadProgress(
                        currentFile = spec.filename,
                        downloadedBytes = completedBeforeFile + fileDownloaded,
                        totalBytes = manifest.totalSizeBytes,
                        statusText = "Downloading ${spec.filename}…",
                    ),
                )

                downloader.download(spec.filename, partFile, spec.sizeBytes) { delta ->
                    fileDownloaded += delta
                    onProgress(
                        DownloadProgress(
                            currentFile = spec.filename,
                            downloadedBytes = (completedBeforeFile + fileDownloaded).coerceAtMost(manifest.totalSizeBytes),
                            totalBytes = manifest.totalSizeBytes,
                            statusText = "Downloading ${spec.filename}…",
                        ),
                    )
                }

                onProgress(
                    DownloadProgress(
                        currentFile = spec.filename,
                        downloadedBytes = (completedBeforeFile + spec.sizeBytes).coerceAtMost(manifest.totalSizeBytes),
                        totalBytes = manifest.totalSizeBytes,
                        statusText = "Verifying SHA-256 for ${spec.filename}…",
                    ),
                )

                val actualSha = sha256File(partFile)
                if (!actualSha.equals(spec.sha256, ignoreCase = true)) {
                    partFile.delete()
                    throw SecurityException(
                        "SHA-256 verification failed for ${spec.filename}. Corrupted download rejected.",
                    )
                }

                if (verifiedFile.exists()) verifiedFile.delete()
                if (!partFile.renameTo(verifiedFile)) {
                    partFile.copyTo(verifiedFile, overwrite = true)
                    partFile.delete()
                }
                completedBeforeFile += spec.sizeBytes
            }

            // Atomic activation: preserve any prior valid version until replacement is verified & moved
            val targetDir = versionDir(manifest.version)
            if (targetDir.exists()) targetDir.deleteRecursively()
            if (!stagingDir.renameTo(targetDir)) {
                stagingDir.copyRecursively(targetDir, overwrite = true)
                stagingDir.deleteRecursively()
            }

            val previousVersion = activePointerFile.takeIf { it.exists() }?.readText()?.trim()
            val pointerTmp = File(modelsRootDir, "active_version.txt.tmp")
            pointerTmp.writeText(manifest.version)
            if (activePointerFile.exists()) activePointerFile.delete()
            pointerTmp.renameTo(activePointerFile)

            // Clean up old superseded version only after new version is active
            if (!previousVersion.isNullOrBlank() && previousVersion != manifest.version) {
                versionDir(previousVersion).deleteRecursively()
            }

            targetDir
        }
    }

    private fun versionDir(version: String): File = File(modelsRootDir, "v$version")

    companion object {
        const val DEFAULT_RELEASE_BASE_URL =
            "https://github.com/parniiyan/Intelligent-Gallery/releases/download/models-v1.0.0/"
        private const val FREE_SPACE_SAFETY_BUFFER_BYTES = 50L * 1024L * 1024L

        private val json = Json { ignoreUnknownKeys = true }

        fun loadManifestFromAssets(context: Context): ModelManifest {
            val raw = context.assets.open("model_manifest.json").bufferedReader().use { it.readText() }
            return json.decodeFromString(raw)
        }

        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.joinToString("") { "%02x".format(it) }
        }

        fun sha256File(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    md.update(buf, 0, read)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}

class HttpResumeDownloader(private val baseUrl: String) : ByteDownloader {
    override suspend fun download(
        filename: String,
        destPartFile: File,
        expectedBytes: Long,
        onBytesDelta: (Long) -> Unit,
    ) {
        val existingBytes = if (destPartFile.exists()) destPartFile.length() else 0L
        if (existingBytes == expectedBytes && expectedBytes > 0L) return

        val url = URL(baseUrl.trimEnd('/') + "/" + filename)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 20_000
            readTimeout = 30_000
            if (existingBytes > 0L) {
                setRequestProperty("Range", "bytes=$existingBytes-")
            }
        }

        try {
            val code = conn.responseCode
            val append = (code == HttpURLConnection.HTTP_PARTIAL && existingBytes > 0L)
            if (code !in listOf(HttpURLConnection.HTTP_OK, HttpURLConnection.HTTP_PARTIAL)) {
                throw IllegalStateException("HTTP $code downloading $filename from $url")
            }
            conn.inputStream.use { input ->
                FileOutputStream(destPartFile, append).use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        onBytesDelta(read.toLong())
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }
}
