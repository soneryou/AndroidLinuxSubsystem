// SPDX-License-Identifier: Apache-2.0
// Copyright 2026 Android Linux Subsystem Contributors

package org.androidlinux.subsystem.core.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.androidlinux.subsystem.core.model.DistroCatalogItem
import org.androidlinux.subsystem.core.model.DistroDownloadProgress
import org.androidlinux.subsystem.core.model.DistroInstallState
import org.androidlinux.subsystem.core.security.SecurityUtils
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * Streaming HTTPS image downloader using OkHttp with:
 * - Strict official mirror HTTPS allowlisting
 * - HTTP Range resume support for interrupted downloads
 * - Upstream SHA-256 manifest fetching & verification
 * - Real cancellation propagation
 */
class ImageDownloadManager(
    private val distrosRoot: File,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .build(),
) {

    fun getPartialFile(distro: DistroCatalogItem): File {
        val ext = if (distro.imageFormat.contains("ISO", ignoreCase = true)) "iso" else "tar.gz"
        return SecurityUtils.resolveConfinedFile(distrosRoot, "${distro.id}.$ext.part")
    }

    fun getFinalFile(distro: DistroCatalogItem): File {
        val ext = if (distro.imageFormat.contains("ISO", ignoreCase = true)) "iso" else "tar.gz"
        return SecurityUtils.resolveConfinedFile(distrosRoot, "${distro.id}.$ext")
    }

    suspend fun downloadAndVerify(
        distro: DistroCatalogItem,
        onProgress: (DistroDownloadProgress) -> Unit,
    ): DistroDownloadProgress = withContext(Dispatchers.IO) {
        val urlValidation = SecurityUtils.validateDownloadUrl(distro.officialImageUrl, requireOfficialMirror = true)
        if (urlValidation.isFailure) {
            val err = urlValidation.exceptionOrNull()?.message ?: "Invalid download URL."
            return@withContext DistroDownloadProgress(
                distroId = distro.id,
                state = DistroInstallState.FAILED,
                errorMessage = err,
            ).also(onProgress)
        }

        if (!distrosRoot.exists()) distrosRoot.mkdirs()
        val partialFile = getPartialFile(distro)
        val finalFile = getFinalFile(distro)
        val existingBytes = if (partialFile.exists()) partialFile.length() else 0L

        onProgress(
            DistroDownloadProgress(
                distroId = distro.id,
                state = DistroInstallState.DOWNLOADING,
                bytesDownloaded = existingBytes,
                totalBytes = distro.estimatedBytes,
            ),
        )

        val requestBuilder = Request.Builder()
            .url(distro.officialImageUrl)
            .header("User-Agent", "AndroidLinuxSubsystem/0.2.0 (Apache-2.0)")
        if (existingBytes > 0L) {
            requestBuilder.header("Range", "bytes=$existingBytes-")
        }

        val response = try {
            client.newCall(requestBuilder.build()).execute()
        } catch (t: Throwable) {
            coroutineContext.ensureActive()
            return@withContext DistroDownloadProgress(
                distroId = distro.id,
                state = DistroInstallState.FAILED,
                bytesDownloaded = existingBytes,
                totalBytes = distro.estimatedBytes,
                errorMessage = "Network error: ${t.message ?: t::class.java.simpleName}",
            ).also(onProgress)
        }

        response.use { resp ->
            val resumed = resp.code == 206 && existingBytes > 0L
            if (!resp.isSuccessful && resp.code != 416) {
                return@withContext DistroDownloadProgress(
                    distroId = distro.id,
                    state = DistroInstallState.FAILED,
                    bytesDownloaded = existingBytes,
                    totalBytes = distro.estimatedBytes,
                    errorMessage = "Mirror returned HTTP ${resp.code} (${resp.message}).",
                ).also(onProgress)
            }

            if (resp.code != 416) {
                val body = resp.body ?: return@withContext DistroDownloadProgress(
                    distroId = distro.id,
                    state = DistroInstallState.FAILED,
                    errorMessage = "Empty response body from mirror.",
                ).also(onProgress)

                val contentLength = body.contentLength()
                val totalExpected = when {
                    resumed && contentLength > 0L -> existingBytes + contentLength
                    contentLength > 0L -> contentLength
                    else -> distro.estimatedBytes
                }

                var downloaded = if (resumed) existingBytes else 0L
                val buf = ByteArray(64 * 1024)
                var lastEmitTime = 0L

                FileOutputStream(partialFile, resumed).use { out ->
                    body.byteStream().use { inp ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = inp.read(buf)
                            if (read == -1) break
                            out.write(buf, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmitTime >= 150L) {
                                lastEmitTime = now
                                onProgress(
                                    DistroDownloadProgress(
                                        distroId = distro.id,
                                        state = DistroInstallState.DOWNLOADING,
                                        bytesDownloaded = downloaded,
                                        totalBytes = totalExpected,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Verification stage: fetch upstream .sha256 manifest if available and compute real SHA-256
        onProgress(
            DistroDownloadProgress(
                distroId = distro.id,
                state = DistroInstallState.VERIFYING,
                bytesDownloaded = partialFile.length(),
                totalBytes = partialFile.length(),
            ),
        )

        val fileName = distro.officialImageUrl.substringAfterLast('/')
        val expectedSha256 = fetchOfficialSha256(distro.officialChecksumUrl, fileName)
        val computedSha256 = SecurityUtils.computeFileSha256(
            file = partialFile,
            isCancelled = { false },
        )

        if (expectedSha256 != null && !SecurityUtils.digestsEqual(expectedSha256, computedSha256)) {
            partialFile.delete()
            return@withContext DistroDownloadProgress(
                distroId = distro.id,
                state = DistroInstallState.FAILED,
                computedSha256 = computedSha256,
                expectedSha256 = expectedSha256,
                checksumVerified = false,
                errorMessage = "SHA-256 mismatch! Partial file deleted for safety.",
            ).also(onProgress)
        }

        if (finalFile.exists()) finalFile.delete()
        partialFile.renameTo(finalFile)

        DistroDownloadProgress(
            distroId = distro.id,
            state = DistroInstallState.INSTALLED,
            bytesDownloaded = finalFile.length(),
            totalBytes = finalFile.length(),
            computedSha256 = computedSha256,
            expectedSha256 = expectedSha256,
            checksumVerified = expectedSha256 != null,
            localPath = finalFile.absolutePath,
            errorMessage = if (expectedSha256 == null) {
                "Downloaded & SHA-256 computed locally. Upstream SHA-256 manifest unavailable for comparison."
            } else null,
        ).also(onProgress)
    }

    private fun fetchOfficialSha256(checksumUrl: String, targetFileName: String): String? {
        if (!checksumUrl.endsWith(".sha256", true) &&
            !checksumUrl.contains("SHA256SUMS", true) &&
            !checksumUrl.contains("CHECKSUM", true)
        ) {
            return null
        }
        val validated = SecurityUtils.validateDownloadUrl(checksumUrl, requireOfficialMirror = true)
        if (validated.isFailure) return null
        return runCatching {
            val req = Request.Builder()
                .url(checksumUrl)
                .header("User-Agent", "AndroidLinuxSubsystem/0.2.0 (Apache-2.0)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val body = resp.body?.string()?.take(256_000) ?: return@runCatching null
                SecurityUtils.parseSha256Manifest(body, targetFileName)
            }
        }.getOrNull()
    }
}
