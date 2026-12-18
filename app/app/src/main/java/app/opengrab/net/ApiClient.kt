package app.opengrab.net

import app.opengrab.data.ApiError
import app.opengrab.data.HealthResponse
import app.opengrab.data.InfoRequest
import app.opengrab.data.MediaInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class ApiException(message: String) : Exception(message)

/** Client HTTP minimal vers le backend OpenGrab (FastAPI + yt-dlp). */
class ApiClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(105, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .callTimeout(130, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    private val mediaType = "application/json; charset=utf-8".toMediaType()

    private fun base(url: String): String = url.trim().trimEnd('/')

    suspend fun health(baseUrl: String): HealthResponse = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(base(baseUrl) + "/health")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw ApiException("Le serveur a répondu HTTP ${response.code} sur /health.")
            }
            try {
                json.decodeFromString(HealthResponse.serializer(), body)
            } catch (e: Exception) {
                throw ApiException("Réponse inattendue du serveur : est-ce bien le backend OpenGrab ?")
            }
        }
    }

    suspend fun info(baseUrl: String, url: String): MediaInfo = withContext(Dispatchers.IO) {
        val payload = json.encodeToString(InfoRequest.serializer(), InfoRequest(url))
        val request = Request.Builder()
            .url(base(baseUrl) + "/api/info")
            .post(payload.toRequestBody(mediaType))
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = runCatching { json.decodeFromString(ApiError.serializer(), body).detail }.getOrNull()
                throw ApiException(detail?.takeIf { it.isNotBlank() } ?: "Erreur du serveur (HTTP ${response.code}).")
            }
            try {
                json.decodeFromString(MediaInfo.serializer(), body)
            } catch (e: Exception) {
                throw ApiException("Réponse illisible du serveur : vérifiez que le backend OpenGrab est à jour.")
            }
        }
    }
}
