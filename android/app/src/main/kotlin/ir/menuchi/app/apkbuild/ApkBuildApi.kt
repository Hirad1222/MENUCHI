package ir.menuchi.app.apkbuild

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Minimal HttpURLConnection client for the APK builder API. Deliberately
 * dependency-free: one upload + one polling endpoint. Every failure surfaces
 * as a typed [ApkApiException] so the UI can show a specific, understandable
 * message instead of crashing.
 */
class HttpApkBuildApi : ApkBuildApi {

    override suspend fun create(baseUrl: String, request: ApkBuildRequest): ApkBuildCreated =
        withContext(Dispatchers.IO) {
            val body = ApkBuildJson.json.encodeToString(ApkBuildRequest.serializer(), request)
            val url = "${baseUrl.trimEnd('/')}/api/apk-builds"
            postJson(url, body)
                .let { response -> ApkBuildJson.json.decodeFromString(ApkBuildCreated.serializer(), response) }
        }

    override suspend fun status(baseUrl: String, buildId: String, accessToken: String): ApkBuildStatus =
        withContext(Dispatchers.IO) {
            val url = "${baseUrl.trimEnd('/')}/api/apk-builds/$buildId?token=$accessToken"
            getJson(url).let { response ->
                ApkBuildJson.json.decodeFromString(ApkBuildStatus.serializer(), response)
            }
        }

    /** Download URL for a finished build (opened by the browser/DownloadManager). */
    fun downloadUrl(baseUrl: String, buildId: String, accessToken: String): String =
        "${baseUrl.trimEnd('/')}/api/apk-builds/$buildId/download?token=$accessToken"

    private fun connection(url: String): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.setRequestProperty("Accept", "application/json")
        return connection
    }

    @Throws(ApkApiException::class)
    private suspend fun postJson(url: String, body: String): String = withContext(Dispatchers.IO) {
        val connection = connection(url)
        try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.connectTimeout = 20_000
            connection.readTimeout = 60_000
            connection.outputStream.use { output -> output.write(body.toByteArray(Charsets.UTF_8)) }
            readBody(connection)
        } catch (throwable: Throwable) {
            throw ApkApiException.map(throwable, url)
        } finally {
            connection.disconnect()
        }
    }

    @Throws(ApkApiException::class)
    private suspend fun getJson(url: String): String = withContext(Dispatchers.IO) {
        val connection = connection(url)
        try {
            readBody(connection)
        } catch (throwable: Throwable) {
            throw ApkApiException.map(throwable, url)
        } finally {
            connection.disconnect()
        }
    }

    private fun readBody(connection: HttpURLConnection): String {
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        if (code !in 200..299) {
            throw ApkApiException.http(code, text)
        }
        return text
    }
}

/** Typed failure with a user-facing category; never escapes to the crash handler. */
class ApkApiException(
    val category: Category,
    val httpCode: Int? = null,
    val serverMessage: String? = null,
    cause: Throwable? = null,
) : Exception(category.name, cause) {

    enum class Category { NETWORK, HTTP, PROTOCOL }

    companion object {
        fun map(throwable: Throwable, url: String): ApkApiException = when (throwable) {
            is ApkApiException -> throwable
            is SerializationException -> ApkApiException(Category.PROTOCOL, cause = throwable)
            is IOException -> ApkApiException(Category.NETWORK, cause = throwable)
            else -> ApkApiException(Category.NETWORK, cause = throwable)
        }

        fun http(code: Int, body: String): ApkApiException {
            // Best effort: extract {"error": "..."} from a JSON error body.
            val serverMessage = Regex("\"error\"\\s*:\\s*\"([^\"]+)\"").find(body)?.groupValues?.get(1)
            return ApkApiException(Category.HTTP, httpCode = code, serverMessage = serverMessage)
        }
    }
}
