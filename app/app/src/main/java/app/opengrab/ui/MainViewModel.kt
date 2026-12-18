package app.opengrab.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.opengrab.OpenGrabApp
import app.opengrab.data.DlProgress
import app.opengrab.data.DownloadItem
import app.opengrab.data.DownloadRepository
import app.opengrab.data.FormatDto
import app.opengrab.data.HistoryItem
import app.opengrab.data.MediaInfo
import app.opengrab.data.OpenGrabDb
import app.opengrab.data.PlayRequest
import app.opengrab.data.Prefs
import app.opengrab.net.ApiClient
import app.opengrab.net.ApiException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as OpenGrabApp).container
    private val api: ApiClient = container.api
    private val prefs: Prefs = container.prefs
    private val db: OpenGrabDb = container.db
    private val repo: DownloadRepository = container.repository

    /* ----- Réglages ----- */
    var backendUrl by mutableStateOf(prefs.backendUrl)
        private set
    var testing by mutableStateOf(false)
        private set
    var testResult by mutableStateOf<String?>(null)
        private set
    var testOk by mutableStateOf(false)
        private set

    /* ----- Accueil / analyse ----- */
    var analyzing by mutableStateOf(false)
        private set
    var analyzeError by mutableStateOf<String?>(null)
        private set
    var analysis by mutableStateOf<MediaInfo?>(null)
        private set
    var openFormat by mutableStateOf(false)
    var history by mutableStateOf<List<HistoryItem>>(emptyList())
        private set

    /* ----- Téléchargements ----- */
    var downloads by mutableStateOf<List<DownloadItem>>(emptyList())
        private set
    var progress by mutableStateOf<Map<Long, DlProgress>>(emptyMap())
        private set
    private var refreshJob: Job? = null

    /* ----- Lecteur ----- */
    var playing by mutableStateOf<PlayRequest?>(null)

    init {
        viewModelScope.launch { loadHistory() }
        refreshDownloads()
    }

    private suspend fun loadHistory() {
        history = withContext(Dispatchers.IO) { db.listHistory(40) }
    }

    fun consumeAnalyzeError() {
        analyzeError = null
    }

    fun analyze(rawInput: String) {
        val url = extractFirstUrl(rawInput)
        if (url == null) {
            analyzeError = "Aucun lien http(s) trouvé. Collez un lien complet commençant par http:// ou https://."
            return
        }
        if (analyzing) return
        viewModelScope.launch {
            analyzing = true
            analyzeError = null
            analysis = null
            try {
                val info = api.info(backendUrl, url)
                analysis = info
                withContext(Dispatchers.IO) {
                    db.insertHistory(
                        HistoryItem(
                            id = 0,
                            url = url,
                            title = info.title,
                            uploader = info.uploader,
                            thumbnail = info.thumbnail,
                            extractor = info.extractor,
                            duration = info.duration ?: 0,
                            mediaType = if (info.videoFormats.isNotEmpty()) "video" else "audio",
                            createdAt = System.currentTimeMillis(),
                        )
                    )
                }
                loadHistory()
                openFormat = true
            } catch (e: Exception) {
                analyzeError = friendlyError(e)
            } finally {
                analyzing = false
            }
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.clearHistory() }
            loadHistory()
        }
    }

    fun refreshDownloads() {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            try {
                val (items, prog) = withContext(Dispatchers.IO) { repo.refresh() }
                downloads = items
                progress = prog
            } catch (_: Exception) {
                // Réessayé au prochain rafraîchissement.
            }
        }
    }

    /** Lance le téléchargement ; onResult(null) = lancé, sinon message d'erreur lisible. */
    fun startDownload(info: MediaInfo, fmt: FormatDto, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val error: String? = try {
                withContext(Dispatchers.IO) { repo.enqueue(info, fmt) }
                null
            } catch (e: Exception) {
                e.message ?: "Impossible de lancer le téléchargement."
            }
            if (error == null) {
                try {
                    val (items, prog) = withContext(Dispatchers.IO) { repo.refresh() }
                    downloads = items
                    progress = prog
                } catch (_: Exception) {
                }
            }
            onResult(error)
        }
    }

    fun deleteDownload(item: DownloadItem) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { repo.delete(item) } }
            try {
                val (items, prog) = withContext(Dispatchers.IO) { repo.refresh() }
                downloads = items
                progress = prog
            } catch (_: Exception) {
            }
        }
    }

    fun saveBackendUrl(raw: String) {
        val normalized = Prefs.normalize(raw)
        prefs.backendUrl = normalized
        backendUrl = normalized
        testResult = null
    }

    fun testBackend(raw: String) {
        if (testing) return
        val normalized = Prefs.normalize(raw)
        viewModelScope.launch {
            testing = true
            testResult = null
            try {
                val health = api.health(normalized)
                testOk = health.ok
                testResult = if (health.ok) {
                    "Connecté ✓ — backend ${health.version ?: "?"}, yt-dlp ${health.ytDlp ?: "?"}"
                } else {
                    "Le serveur répond mais signale un problème."
                }
            } catch (e: Exception) {
                testOk = false
                testResult = friendlyError(e)
            } finally {
                testing = false
            }
        }
    }

    companion object {
        private val URL_RE = Regex("https?://[^\\s\"'<>]+", RegexOption.IGNORE_CASE)

        fun extractFirstUrl(text: String): String? {
            val match = URL_RE.find(text.trim()) ?: return null
            return match.value.trimEnd('.', ',', ';', ')', ']', '}', '"', '\'')
        }

        fun friendlyError(e: Throwable): String {
            val raw = e.message?.trim().orEmpty()
            return when (e) {
                is ApiException -> raw.ifBlank { "Le serveur a renvoyé une erreur." }
                is UnknownHostException -> "Serveur introuvable : vérifiez l'URL du backend dans Réglages."
                is ConnectException -> "Connexion refusée : le backend est-il lancé ? Vérifiez Réglages."
                is SocketTimeoutException -> "Le serveur n'a pas répondu à temps (analyse trop longue ou réseau lent)."
                is SocketException -> "Connexion interrompue avec le backend."
                is IllegalArgumentException -> "URL du backend invalide : corrigez-la dans Réglages."
                is IOException -> "Réseau indisponible ou serveur injoignable."
                else -> raw.ifBlank { "Une erreur est survenue." }
            }
        }
    }
}
