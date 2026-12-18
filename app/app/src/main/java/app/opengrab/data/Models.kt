package app.opengrab.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/* ---------- DTO réseau (backend OpenGrab) ---------- */

@Serializable
data class InfoRequest(val url: String)

@Serializable
data class ApiError(val detail: String? = null)

@Serializable
data class HealthResponse(
    val ok: Boolean = false,
    val service: String? = null,
    val version: String? = null,
    @SerialName("yt_dlp") val ytDlp: String? = null,
)

@Serializable
data class FormatDto(
    @SerialName("format_id") val formatId: String = "",
    val kind: String = "video",
    val ext: String = "mp4",
    val label: String = "",
    val quality: String = "",
    val height: Int? = null,
    val width: Int? = null,
    val fps: Int? = null,
    val vcodec: String? = null,
    val acodec: String? = null,
    @SerialName("has_video") val hasVideo: Boolean = true,
    @SerialName("has_audio") val hasAudio: Boolean = true,
    val filesize: Long? = null,
    @SerialName("filesize_approx") val filesizeApprox: Long? = null,
    val abr: Double? = null,
    val protocol: String? = null,
    val url: String = "",
    val headers: Map<String, String> = emptyMap(),
    val note: String? = null,
) {
    val sizeBytes: Long? get() = filesize ?: filesizeApprox
    val isAudio: Boolean get() = kind == "audio"
}

@Serializable
data class MediaInfo(
    val id: String = "",
    val title: String = "Sans titre",
    val uploader: String? = null,
    val duration: Int? = null,
    val thumbnail: String? = null,
    @SerialName("webpage_url") val webpageUrl: String = "",
    val extractor: String = "",
    @SerialName("original_url") val originalUrl: String = "",
    @SerialName("video_formats") val videoFormats: List<FormatDto> = emptyList(),
    @SerialName("audio_formats") val audioFormats: List<FormatDto> = emptyList(),
    @SerialName("yt_dlp") val ytDlp: String? = null,
)

/* ---------- Modèles locaux (SQLite) ---------- */

data class DownloadItem(
    val id: Long,
    val dmId: Long,
    val title: String,
    val url: String,
    val sourceUrl: String,
    val thumbnail: String?,
    val mediaType: String, // video | audio
    val formatLabel: String,
    val ext: String,
    val status: String, // running | paused | done | failed
    val localUri: String?,
    val filePath: String?,
    val duration: Int,
    val createdAt: Long,
    val completedAt: Long?,
    val error: String?,
) {
    val isAudio: Boolean get() = mediaType == "audio"
}

data class HistoryItem(
    val id: Long,
    val url: String,
    val title: String,
    val uploader: String?,
    val thumbnail: String?,
    val extractor: String?,
    val duration: Int,
    val mediaType: String,
    val createdAt: Long,
)

/* ---------- États UI ---------- */

data class DlProgress(val bytes: Long, val total: Long)

data class PlayRequest(val uri: String, val title: String, val isAudio: Boolean)
