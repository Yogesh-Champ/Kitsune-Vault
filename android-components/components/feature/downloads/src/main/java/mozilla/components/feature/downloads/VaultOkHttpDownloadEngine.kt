/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package mozilla.components.feature.downloads

import android.os.SystemClock
import android.util.Log
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import mozilla.components.concept.fetch.Client
import mozilla.components.concept.fetch.MutableHeaders
import mozilla.components.concept.fetch.Request
import mozilla.components.concept.fetch.Response
import mozilla.components.support.utils.PrivateVaultStorage
import okhttp3.CacheControl
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient

/**
 * High-speed OkHttp 5.5.1 multi-connection download engine for Kitsune Vault.
 * Avoids GeckoView's slow IPC WebResponse pipe for HTTP/HTTPS file transfers while
 * transparently falling back to Gecko only when browser cookies/auth are required.
 */
@Suppress("TooManyFunctions", "LargeClass")
object VaultOkHttpDownloadEngine {
    private const val TAG = "VaultDownloader"
    private const val DEFAULT_USER_AGENT =
        "Mozilla/5.0 (Android 10; Mobile; rv:136.0) Gecko/136.0 Firefox/136.0"
    private const val IO_BUFFER_SIZE = 512 * 1024
    private const val PARALLEL_MIN_SIZE_BYTES = 512L * 1024L
    private const val MEDIUM_FILE_BYTES = 2L * 1024L * 1024L
    private const val LARGE_FILE_BYTES = 8L * 1024L * 1024L
    private const val PROGRESS_UPDATE_MS = 500L
    private const val MAX_SEGMENT_RETRIES = 3
    private const val HTTP_OK = 200
    private const val HTTP_PARTIAL_CONTENT = 206
    private const val HTTP_UNAUTHORIZED = 401
    private const val HTTP_FORBIDDEN = 403
    private const val HTTP_PROXY_AUTH = 407
    private const val HTTP_SERVICE_UNAVAILABLE = 503

    private val sharedClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 32
            maxRequestsPerHost = 16
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .writeTimeout(35, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    /**
     * Wraps [fallbackClient] so all HTTP/HTTPS fetch requests run through OkHttp 5.5.1
     * directly (including private tabs and Range resumes), reserving [fallbackClient] for
     * blob/data URIs or cookie-protected 401/403 responses.
     */
    @Suppress("ReturnCount", "TooGenericExceptionCaught")
    fun createFastFetchClient(fallbackClient: Client): Client {
        return object : Client() {
            override fun fetch(request: Request): Response {
                val lowerUrl = request.url.lowercase()
                if (!lowerUrl.startsWith("http://") && !lowerUrl.startsWith("https://")) {
                    return fallbackClient.fetch(request)
                }

                val builder = okhttp3.Request.Builder()
                    .url(request.url)
                    .cacheControl(CacheControl.FORCE_NETWORK)

                if (request.method == Request.Method.HEAD) {
                    builder.head()
                } else {
                    builder.get()
                }

                var hasUserAgent = false
                request.headers?.forEach { header ->
                    if (header.name.equals("User-Agent", ignoreCase = true)) {
                        hasUserAgent = true
                    }
                    builder.addHeader(header.name, header.value)
                }
                if (!hasUserAgent) {
                    builder.header("User-Agent", DEFAULT_USER_AGENT)
                }
                if (!request.referrerUrl.isNullOrBlank()) {
                    builder.header("Referer", request.referrerUrl!!)
                }

                val okResponse = try {
                    sharedClient.newCall(builder.build()).execute()
                } catch (_: IOException) {
                    return fallbackClient.fetch(request)
                }

                if (okResponse.code == HTTP_UNAUTHORIZED ||
                    okResponse.code == HTTP_FORBIDDEN ||
                    okResponse.code == HTTP_PROXY_AUTH
                ) {
                    okResponse.close()
                    return fallbackClient.fetch(request)
                }

                val mappedHeaders = MutableHeaders()
                for (i in 0 until okResponse.headers.size) {
                    mappedHeaders.append(okResponse.headers.name(i), okResponse.headers.value(i))
                }
                return Response(
                    url = okResponse.request.url.toString(),
                    status = okResponse.code,
                    headers = mappedHeaders,
                    body = Response.Body(okResponse.body.byteStream(), mappedHeaders["Content-Type"]),
                )
            }
        }
    }

    internal data class DownloadResult(
        val handled: Boolean,
        val totalBytes: Long = 0L,
        val resolvedFileName: String? = null,
        val resolvedMimeType: String? = null,
    )

    /**
     * Downloads [candidateUrl] directly into [targetDir]/[fileName] using multi-connection
     * OkHttp 5.5.1 when the server supports HTTP 206 byte ranges, or fast single-stream
     * OkHttp when ranges are unavailable or restricted.
     *
     * Returns [DownloadResult(handled = false)] only when browser session cookies/HTML
     * challenges are detected so the caller can fall back to the existing Gecko stream.
     */
    @Suppress("LongParameterList", "LongMethod", "ReturnCount", "TooGenericExceptionCaught", "NestedBlockDepth", "CyclomaticComplexMethod")
    internal fun downloadToVault(
        candidateUrl: String,
        targetDir: File,
        fileName: String,
        expectedLength: Long,
        expectedContentType: String?,
        userAgent: String?,
        referrerUrl: String?,
        onCancelOldResponse: () -> Unit,
        onKnownTotalLength: (Long) -> Unit,
        onProgress: (Long) -> Unit,
        shouldContinue: () -> Boolean,
    ): DownloadResult {
        val ua = userAgent?.takeIf { it.isNotBlank() } ?: DEFAULT_USER_AGENT
        val activeCalls = Collections.newSetFromMap(ConcurrentHashMap<Call, Boolean>())

        val firstCall = sharedClient.newCall(
            buildRequest(
                url = candidateUrl,
                rangeHeader = "bytes=0-",
                userAgent = ua,
                referrerUrl = referrerUrl,
            ),
        )
        activeCalls.add(firstCall)

        val firstResp = try {
            firstCall.execute()
        } catch (t: Throwable) {
            activeCalls.remove(firstCall)
            Log.w(TAG, "OkHttp initial connect failed, falling back: ${t.message}")
            return DownloadResult(handled = false)
        }

        val statusCode = firstResp.code
        val respContentType = firstResp.header("Content-Type")?.lowercase()?.trim().orEmpty()
        val respContentDisposition = firstResp.header("Content-Disposition")
        val expectedMime = expectedContentType?.lowercase()?.trim().orEmpty()

        val needsBrowserAuth = statusCode == HTTP_UNAUTHORIZED ||
            statusCode == HTTP_FORBIDDEN ||
            statusCode == HTTP_PROXY_AUTH ||
            statusCode == HTTP_SERVICE_UNAVAILABLE ||
            (statusCode !in listOf(HTTP_OK, HTTP_PARTIAL_CONTENT)) ||
            (respContentType.startsWith("text/html") && !expectedMime.startsWith("text/html"))

        if (needsBrowserAuth) {
            Log.i(TAG, "OkHttp status=$statusCode type=$respContentType -> handing back to Gecko session")
            activeCalls.remove(firstCall)
            firstResp.close()
            return DownloadResult(handled = false)
        }

        // Stop Gecko's slow IPC stream now that direct OkHttp transfer is verified.
        onCancelOldResponse()

        val resolvedUrl = firstResp.request.url.toString()
        val totalSize = parseTotalSize(firstResp, expectedLength)
        if (totalSize > 0L) {
            onKnownTotalLength(totalSize)
        }

        targetDir.mkdirs()
        val tempFile = File(targetDir, ".dl_part_${System.currentTimeMillis()}_$fileName")
        val startMs = SystemClock.elapsedRealtime()

        // Fast single-stream path when server returns 200 OK or file is under 512 KB.
        if (statusCode != HTTP_PARTIAL_CONTENT || totalSize < PARALLEL_MIN_SIZE_BYTES) {
            Log.i(TAG, "Starting OkHttp single-stream download (${totalSize / 1024} KB) for $fileName")
            val ok = try {
                val copied = streamSingleResponse(
                    inStream = firstResp.body.byteStream(),
                    outFile = tempFile,
                    onProgress = onProgress,
                    shouldContinue = shouldContinue,
                    onAborted = { firstCall.cancel() },
                )
                finalizeDownload(
                    targetDir = targetDir,
                    tempFile = tempFile,
                    desiredName = fileName,
                    expectedContentType = expectedContentType,
                    respContentType = respContentType,
                    respContentDisposition = respContentDisposition,
                    copied = copied,
                    expectedLength = totalSize,
                    startMs = startMs,
                    threads = 1,
                    shouldContinue = shouldContinue,
                )
            } finally {
                activeCalls.remove(firstCall)
                runCatching { firstResp.close() }
                if (!shouldContinue()) tempFile.delete()
            }
            return if (ok != null) {
                DownloadResult(
                    handled = true,
                    totalBytes = ok.length(),
                    resolvedFileName = ok.name,
                    resolvedMimeType = PrivateVaultStorage.guessMimeType(ok),
                )
            } else {
                tempFile.delete()
                DownloadResult(handled = !shouldContinue(), totalBytes = 0L)
            }
        }

        // Multi-connection Aria2-style segmented download keeping Connection #0 alive for segment 0.
        val segmentCount = when {
            totalSize >= LARGE_FILE_BYTES -> 8
            totalSize >= MEDIUM_FILE_BYTES -> 6
            else -> 4
        }
        val segmentSize = totalSize / segmentCount
        Log.i(TAG, "Starting ${segmentCount}x OkHttp download (${totalSize / 1024} KB) for $fileName")

        val copiedAtomic = AtomicLong(0L)
        val failedFlag = AtomicBoolean(false)
        val latch = CountDownLatch(segmentCount)
        val executor = Executors.newFixedThreadPool(segmentCount)

        return try {
            RandomAccessFile(tempFile, "rw").use { it.setLength(totalSize) }

            // Segment 0 consumes already-open Connection #0 so zero extra probe round-trips are wasted.
            executor.execute {
                try {
                    val segEnd = segmentSize - 1L
                    copyStreamSegment(
                        inStream = firstResp.body.byteStream(),
                        tempFile = tempFile,
                        offset = 0L,
                        length = segEnd + 1L,
                        copiedAtomic = copiedAtomic,
                        failedFlag = failedFlag,
                        shouldContinue = shouldContinue,
                    )
                } catch (t: Throwable) {
                    Log.w(TAG, "OkHttp segment 0 failed: ${t.message}")
                    failedFlag.set(true)
                } finally {
                    activeCalls.remove(firstCall)
                    runCatching { firstResp.close() }
                    latch.countDown()
                }
            }

            // Segments 1..N-1 run concurrently with per-segment byte-range retry.
            for (i in 1 until segmentCount) {
                val segStart = i * segmentSize
                val segEnd = if (i == segmentCount - 1) totalSize - 1L else (segStart + segmentSize - 1L)
                executor.execute {
                    try {
                        downloadSegmentWithRetry(
                            primaryUrl = resolvedUrl,
                            fallbackUrl = candidateUrl,
                            userAgent = ua,
                            referrerUrl = referrerUrl,
                            tempFile = tempFile,
                            segStart = segStart,
                            segEnd = segEnd,
                            copiedAtomic = copiedAtomic,
                            failedFlag = failedFlag,
                            activeCalls = activeCalls,
                            shouldContinue = shouldContinue,
                        )
                    } catch (t: Throwable) {
                        Log.w(TAG, "OkHttp segment $i failed: ${t.message}")
                        failedFlag.set(true)
                    } finally {
                        latch.countDown()
                    }
                }
            }

            while (!latch.await(PROGRESS_UPDATE_MS, TimeUnit.MILLISECONDS)) {
                onProgress(copiedAtomic.get())
                if (failedFlag.get() || !shouldContinue()) {
                    failedFlag.set(true)
                    activeCalls.forEach { runCatching { it.cancel() } }
                    break
                }
            }

            executor.shutdownNow()

            if (!failedFlag.get() && shouldContinue() && copiedAtomic.get() == totalSize) {
                val ok = finalizeDownload(
                    targetDir = targetDir,
                    tempFile = tempFile,
                    desiredName = fileName,
                    expectedContentType = expectedContentType,
                    respContentType = respContentType,
                    respContentDisposition = respContentDisposition,
                    copied = totalSize,
                    expectedLength = totalSize,
                    startMs = startMs,
                    threads = segmentCount,
                    shouldContinue = shouldContinue,
                )
                if (ok != null) {
                    return DownloadResult(
                        handled = true,
                        totalBytes = totalSize,
                        resolvedFileName = ok.name,
                        resolvedMimeType = PrivateVaultStorage.guessMimeType(ok),
                    )
                }
            }

            activeCalls.forEach { runCatching { it.cancel() } }
            tempFile.delete()

            if (!shouldContinue()) {
                return DownloadResult(handled = true, totalBytes = 0L)
            }

            // If multi-connection was rate-limited (e.g. 1 connection/IP), retry cleanly on single OkHttp stream.
            Log.i(TAG, "Retrying with clean single-stream OkHttp download for $fileName")
            val retryCall = sharedClient.newCall(
                buildRequest(url = candidateUrl, rangeHeader = null, userAgent = ua, referrerUrl = referrerUrl),
            )
            retryCall.execute().use { retryResp ->
                if (retryResp.code in listOf(HTTP_OK, HTTP_PARTIAL_CONTENT)) {
                    val retryCopied = streamSingleResponse(
                        inStream = retryResp.body.byteStream(),
                        outFile = tempFile,
                        onProgress = onProgress,
                        shouldContinue = shouldContinue,
                        onAborted = { retryCall.cancel() },
                    )
                    val ok = finalizeDownload(
                        targetDir = targetDir,
                        tempFile = tempFile,
                        desiredName = fileName,
                        expectedContentType = expectedContentType,
                        respContentType = retryResp.header("Content-Type") ?: respContentType,
                        respContentDisposition = retryResp.header("Content-Disposition") ?: respContentDisposition,
                        copied = retryCopied,
                        expectedLength = totalSize,
                        startMs = startMs,
                        threads = 1,
                        shouldContinue = shouldContinue,
                    )
                    if (ok != null) {
                        return DownloadResult(
                            handled = true,
                            totalBytes = retryCopied,
                            resolvedFileName = ok.name,
                            resolvedMimeType = PrivateVaultStorage.guessMimeType(ok),
                        )
                    }
                }
            }
            tempFile.delete()
            DownloadResult(handled = false)
        } catch (t: Throwable) {
            Log.w(TAG, "VaultOkHttpDownloadEngine failed: ${t.message}")
            activeCalls.forEach { runCatching { it.cancel() } }
            executor.shutdownNow()
            runCatching { firstResp.close() }
            tempFile.delete()
            DownloadResult(handled = !shouldContinue(), totalBytes = 0L)
        }
    }

    private fun buildRequest(
        url: String,
        rangeHeader: String?,
        userAgent: String,
        referrerUrl: String?,
    ): okhttp3.Request {
        val builder = okhttp3.Request.Builder()
            .url(url)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("User-Agent", userAgent)
            .header("Accept", "*/*")
            .header("Accept-Encoding", "identity")
        if (!referrerUrl.isNullOrBlank()) {
            builder.header("Referer", referrerUrl)
        }
        if (!rangeHeader.isNullOrBlank()) {
            builder.header("Range", rangeHeader)
        }
        return builder.build()
    }

    private fun parseTotalSize(resp: okhttp3.Response, expectedLength: Long): Long {
        if (resp.code == HTTP_PARTIAL_CONTENT) {
            val contentRange = resp.header("Content-Range").orEmpty()
            val totalStr = contentRange.substringAfter('/', "").trim()
            val parsed = totalStr.toLongOrNull()
            if (parsed != null && parsed > 0L) return parsed
        }
        val headerLen = resp.header("Content-Length")?.toLongOrNull() ?: -1L
        return when {
            headerLen > 0L -> headerLen
            expectedLength > 0L -> expectedLength
            else -> -1L
        }
    }

    @Suppress("LongParameterList", "TooGenericExceptionCaught")
    private fun downloadSegmentWithRetry(
        primaryUrl: String,
        fallbackUrl: String,
        userAgent: String,
        referrerUrl: String?,
        tempFile: File,
        segStart: Long,
        segEnd: Long,
        copiedAtomic: AtomicLong,
        failedFlag: AtomicBoolean,
        activeCalls: MutableSet<Call>,
        shouldContinue: () -> Boolean,
    ) {
        var currentPos = segStart
        var activeUrl = primaryUrl
        var attempt = 0

        while (currentPos <= segEnd && attempt < MAX_SEGMENT_RETRIES && !failedFlag.get() && shouldContinue()) {
            val call = sharedClient.newCall(
                buildRequest(
                    url = activeUrl,
                    rangeHeader = "bytes=$currentPos-$segEnd",
                    userAgent = userAgent,
                    referrerUrl = referrerUrl,
                ),
            )
            activeCalls.add(call)
            try {
                call.execute().use { resp ->
                    if (resp.code != HTTP_PARTIAL_CONTENT) {
                        if (activeUrl != fallbackUrl && (resp.code == HTTP_FORBIDDEN || resp.code == 400 || resp.code == 410)) {
                            activeUrl = fallbackUrl
                        }
                        throw IOException("Unexpected segment status ${resp.code}")
                    }
                    val before = copiedAtomic.get()
                    val expectedSegLen = (segEnd - currentPos) + 1L
                    val written = copyStreamSegment(
                        inStream = resp.body.byteStream(),
                        tempFile = tempFile,
                        offset = currentPos,
                        length = expectedSegLen,
                        copiedAtomic = copiedAtomic,
                        failedFlag = failedFlag,
                        shouldContinue = shouldContinue,
                    )
                    currentPos += written
                    if (currentPos <= segEnd && !failedFlag.get() && shouldContinue()) {
                        attempt++
                    } else {
                        val delta = (copiedAtomic.get() - before).coerceAtLeast(0L)
                        if (delta == 0L && currentPos <= segEnd) attempt++
                    }
                }
            } catch (t: Throwable) {
                attempt++
                if (attempt >= MAX_SEGMENT_RETRIES || !shouldContinue()) {
                    throw t
                }
                Thread.sleep(250L * attempt)
            } finally {
                activeCalls.remove(call)
            }
        }

        if (currentPos <= segEnd && shouldContinue()) {
            failedFlag.set(true)
        }
    }

    @Suppress("LongParameterList")
    private fun copyStreamSegment(
        inStream: InputStream,
        tempFile: File,
        offset: Long,
        length: Long,
        copiedAtomic: AtomicLong,
        failedFlag: AtomicBoolean,
        shouldContinue: () -> Boolean,
    ): Long {
        var writtenTotal = 0L
        var remaining = length
        val buffer = ByteArray(IO_BUFFER_SIZE)
        RandomAccessFile(tempFile, "rw").use { raf ->
            raf.seek(offset)
            while (remaining > 0L && !failedFlag.get() && shouldContinue()) {
                val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                val n = inStream.read(buffer, 0, toRead)
                if (n == -1) break
                raf.write(buffer, 0, n)
                writtenTotal += n
                remaining -= n
                copiedAtomic.addAndGet(n.toLong())
            }
        }
        return writtenTotal
    }

    private fun streamSingleResponse(
        inStream: InputStream,
        outFile: File,
        onProgress: (Long) -> Unit,
        shouldContinue: () -> Boolean,
        onAborted: () -> Unit,
    ): Long {
        var copied = 0L
        var lastProgressMs = SystemClock.elapsedRealtime()
        val buffer = ByteArray(IO_BUFFER_SIZE)
        BufferedOutputStream(FileOutputStream(outFile, false), IO_BUFFER_SIZE).use { out ->
            while (shouldContinue()) {
                val n = inStream.read(buffer)
                if (n == -1) break
                out.write(buffer, 0, n)
                copied += n
                val now = SystemClock.elapsedRealtime()
                if (now - lastProgressMs >= PROGRESS_UPDATE_MS) {
                    lastProgressMs = now
                    onProgress(copied)
                }
            }
            if (!shouldContinue()) {
                onAborted()
            }
            out.flush()
        }
        return copied
    }

    @Suppress("LongParameterList")
    private fun finalizeDownload(
        targetDir: File,
        tempFile: File,
        desiredName: String,
        expectedContentType: String?,
        respContentType: String?,
        respContentDisposition: String?,
        copied: Long,
        expectedLength: Long,
        startMs: Long,
        threads: Int,
        shouldContinue: () -> Boolean,
    ): File? {
        if (!shouldContinue() || copied <= 0L) return null
        if (expectedLength > 0L && copied < expectedLength) return null
        val finalFile = PrivateVaultStorage.resolveVaultTargetFile(
            targetDir = targetDir,
            desiredName = desiredName,
            contentFile = tempFile,
            expectedContentType = expectedContentType,
            responseContentType = respContentType,
            contentDisposition = respContentDisposition,
        )
        if (!tempFile.renameTo(finalFile)) {
            tempFile.copyTo(finalFile, overwrite = true)
            tempFile.delete()
        }
        val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
        val kbps = (copied * 1000L) / (elapsed * 1024L)
        Log.i(TAG, "Completed ${copied / 1024} KB in ${elapsed}ms (${threads}x OkHttp, $kbps KB/s) -> ${finalFile.name}")
        return finalFile
    }
}
