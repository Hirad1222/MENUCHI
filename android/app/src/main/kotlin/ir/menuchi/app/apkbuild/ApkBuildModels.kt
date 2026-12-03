package ir.menuchi.app.apkbuild

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Wire models for the MENUCHI APK builder API.
 *
 * The build is anonymous and free: the app posts the self-contained menu HTML
 * plus config, receives a build id + access token, then polls until the signed
 * APK is downloadable. Only the token holder can poll/download.
 */

@Serializable
data class ApkBuildRequest(
    @SerialName("appName") val appName: String,
    @SerialName("menuHtmlLight") val menuHtmlLight: String,
    @SerialName("menuHtmlDark") val menuHtmlDark: String? = null,
    @SerialName("iconBase64") val iconBase64: String? = null,
    @SerialName("locale") val locale: String = "fa",
)

@Serializable
data class ApkBuildCreated(
    @SerialName("id") val id: String,
    @SerialName("accessToken") val accessToken: String,
    @SerialName("status") val status: String = "QUEUED",
    @SerialName("stage") val stage: String = "queued",
    @SerialName("progress") val progress: Int = 0,
)

@Serializable
data class ApkBuildStatus(
    @SerialName("id") val id: String,
    @SerialName("status") val status: String,
    @SerialName("stage") val stage: String,
    @SerialName("progress") val progress: Int = 0,
    @SerialName("error") val error: String? = null,
    @SerialName("appName") val appName: String = "",
    @SerialName("applicationId") val applicationId: String = "",
    @SerialName("sizeBytes") val sizeBytes: Long? = null,
    @SerialName("downloadUrl") val downloadUrl: String? = null,
)

/** Transport abstraction so the ViewModel can be unit-tested without network. */
interface ApkBuildApi {
    suspend fun create(baseUrl: String, request: ApkBuildRequest): ApkBuildCreated
    suspend fun status(baseUrl: String, buildId: String, accessToken: String): ApkBuildStatus
}

object ApkBuildJson {
    val json: Json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
}
