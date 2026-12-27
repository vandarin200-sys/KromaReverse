package com.example.update

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI

/** Fetches small metadata documents. Injectable for unit tests. */
interface UpdateMetadataFetcher {
    fun fetchBytes(url: String, maxBytes: Int): ByteArray
}

class HttpStatusException(val status: Int, message: String) : IOException(message)

/**
 * HTTPS-only URL policy. Update traffic may only go to GitHub hosts (including release/CDN
 * redirect hosts) and never over plain HTTP or to arbitrary hosts.
 */
object UpdateUrlPolicy {
    private val ALLOWED_HOSTS = setOf(
        "github.com",
        "api.github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "github-releases.githubusercontent.com",
    )

    @Throws(IOException::class)
    fun requireAllowedHttpsUrl(url: String): URI {
        val uri = try {
            URI(url)
        } catch (_: Exception) {
            throw IOException("Alamat pembaruan tidak valid.")
        }
        if (!"https".equals(uri.scheme, ignoreCase = true)) {
            throw IOException("Pembaruan hanya diizinkan melalui HTTPS.")
        }
        val host = uri.host?.lowercase() ?: throw IOException("Host alamat pembaruan tidak valid.")
        if (uri.userInfo != null) throw IOException("Alamat pembaruan tidak valid.")
        if (host !in ALLOWED_HOSTS) throw IOException("Host pembaruan tidak diizinkan: $host")
        return uri
    }
}

/** One opened HTTP response stream for downloading an APK (possibly resumed with Range). */
interface DownloadConnection : Closeable {
    val inputStream: InputStream

    /** Remaining bytes in this response, or -1 when unknown. */
    val contentLength: Long

    /** Full entity size (from Content-Range or Content-Length), or -1 when unknown. */
    val totalLength: Long

    /** True when the server honored a Range request and this stream continues a partial file. */
    val resumed: Boolean
}

interface UpdateTransport {
    fun open(url: String, rangeStart: Long): DownloadConnection
}

/**
 * Downloads and metadata requests over [HttpURLConnection] with HTTPS-only checks on every
 * redirect hop, explicit timeouts, and no transparent cross-protocol redirects.
 */
class HttpUrlConnectionTransport(
    private val connectTimeoutMs: Int = 20_000,
    private val readTimeoutMs: Int = 60_000,
    private val maxRedirects: Int = 5,
    private val userAgent: String = "KromaReverse-Updater",
) : UpdateTransport {

    override fun open(url: String, rangeStart: Long): DownloadConnection {
        var currentUri = UpdateUrlPolicy.requireAllowedHttpsUrl(url)
        var redirects = 0
        while (true) {
            val connection = (currentUri.toURL().openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                requestMethod = "GET"
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept-Encoding", "identity")
                if (rangeStart > 0) setRequestProperty("Range", "bytes=$rangeStart-")
            }
            try {
                connection.connect()
            } catch (e: IOException) {
                connection.disconnect()
                throw e
            }
            val code = try {
                connection.responseCode
            } catch (e: IOException) {
                connection.disconnect()
                throw e
            }
            when {
                code in REDIRECT_CODES -> {
                    val location = connection.getHeaderField("Location")
                    connection.disconnect()
                    if (location.isNullOrBlank()) throw IOException("Server mengalihkan tanpa alamat tujuan.")
                    redirects++
                    if (redirects > maxRedirects) throw IOException("Terlalu banyak pengalihan.")
                    currentUri = UpdateUrlPolicy.requireAllowedHttpsUrl(currentUri.resolve(location).toString())
                }

                code == HttpURLConnection.HTTP_PARTIAL -> {
                    val total = parseContentRangeTotal(connection.getHeaderField("Content-Range"))
                    return wrap(connection, resumed = rangeStart > 0, totalLength = total)
                }

                code == HttpURLConnection.HTTP_OK -> {
                    return wrap(connection, resumed = false, totalLength = connection.contentLengthLong)
                }

                code == 416 -> {
                    connection.disconnect()
                    throw HttpStatusException(416, "Rentang unduhan tidak valid.")
                }

                else -> {
                    connection.disconnect()
                    throw HttpStatusException(code, "Server mengembalikan HTTP $code.")
                }
            }
        }
    }

    private fun wrap(connection: HttpURLConnection, resumed: Boolean, totalLength: Long): DownloadConnection {
        val input = connection.inputStream
        val length = connection.contentLengthLong
        return object : DownloadConnection {
            override val inputStream: InputStream = input
            override val contentLength: Long = length
            override val totalLength: Long = if (totalLength > 0) totalLength else length
            override val resumed: Boolean = resumed

            override fun close() {
                try {
                    input.close()
                } catch (_: IOException) {
                    // Ignore close failures.
                }
                connection.disconnect()
            }
        }
    }

    private fun parseContentRangeTotal(header: String?): Long {
        if (header.isNullOrBlank()) return -1L
        val match = CONTENT_RANGE_REGEX.find(header) ?: return -1L
        return match.groupValues[1].toLongOrNull() ?: -1L
    }

    companion object {
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        private val CONTENT_RANGE_REGEX = Regex("bytes\\s+\\d+-\\d+/(\\d+)")
    }
}

/**
 * Small-document HTTP client for update metadata with bounded retries and backoff.
 * Retries transient network errors and 408/429/5xx; fails fast on other 4xx responses.
 */
class UpdateHttpClient(
    private val transport: HttpUrlConnectionTransport = HttpUrlConnectionTransport(),
    private val maxRetries: Int = 3,
    private val retryDelayMs: Long = 350L,
) : UpdateMetadataFetcher {

    override fun fetchBytes(url: String, maxBytes: Int): ByteArray = withRetries {
        transport.open(url, 0L).use { connection ->
            val declared = connection.contentLength
            if (declared > maxBytes) throw IOException("Metadata terlalu besar.")
            val input = connection.inputStream
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read == 0) continue
                total += read
                if (total > maxBytes) throw IOException("Metadata terlalu besar.")
                output.write(buffer, 0, read)
            }
            output.toByteArray()
        }
    }

    private inline fun <T> withRetries(block: () -> T): T {
        var attempt = 0
        var last: IOException? = null
        while (attempt < maxRetries) {
            try {
                return block()
            } catch (e: IOException) {
                last = e
                val status = (e as? HttpStatusException)?.status
                val nonRetryable = status != null && status in 400..499 && status != 408 && status != 429
                if (nonRetryable) throw e
                attempt++
                if (attempt < maxRetries) {
                    try {
                        Thread.sleep(retryDelayMs * attempt)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        throw e
                    }
                }
            }
        }
        throw last ?: IOException("Koneksi ke server pembaruan gagal.")
    }
}
