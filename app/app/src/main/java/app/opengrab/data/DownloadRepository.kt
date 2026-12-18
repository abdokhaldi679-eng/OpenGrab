package app.opengrab.data

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import app.opengrab.util.buildFileName
import app.opengrab.util.mimeFor
import app.opengrab.util.uniqueFileName
import java.io.File

/** Téléchargements via Android DownloadManager + suivi d'état dans SQLite. */
class DownloadRepository(private val context: Context, private val db: OpenGrabDb) {

    private val dm: DownloadManager
        get() = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    /**
     * Relit la base et interroge le DownloadManager pour les téléchargements actifs.
     * Retourne la liste à jour + la progression (octets) des téléchargements en cours.
     */
    fun refresh(): Pair<List<DownloadItem>, Map<Long, DlProgress>> {
        val items = db.listDownloads()
        val active = items.filter { (it.status == "running" || it.status == "paused") && it.dmId > 0 }
        val progress = HashMap<Long, DlProgress>()
        if (active.isNotEmpty()) {
            val ids = active.map { it.dmId }.toLongArray()
            val byDmId = active.associateBy { it.dmId }
            val seen = HashSet<Long>()
            val cursor = try {
                dm.query(DownloadManager.Query().setFilterById(*ids))
            } catch (e: Exception) {
                null
            }
            cursor?.use { c ->
                val idxId = c.getColumnIndex(DownloadManager.COLUMN_ID)
                val idxStatus = c.getColumnIndex(DownloadManager.COLUMN_STATUS)
                val idxBytes = c.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                val idxTotal = c.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                val idxReason = c.getColumnIndex(DownloadManager.COLUMN_REASON)
                val now = System.currentTimeMillis()
                while (c.moveToNext()) {
                    val dmId = c.getLong(idxId)
                    val item = byDmId[dmId] ?: continue
                    seen.add(dmId)
                    val status = if (idxStatus >= 0) c.getInt(idxStatus) else -1
                    val bytes = if (idxBytes >= 0) c.getLong(idxBytes) else 0L
                    val total = if (idxTotal >= 0) c.getLong(idxTotal) else -1L
                    val reason = if (idxReason >= 0 && !c.isNull(idxReason)) c.getInt(idxReason) else 0
                    when (status) {
                        DownloadManager.STATUS_SUCCESSFUL -> {
                            val uri = runCatching { dm.getUriForDownloadedFile(dmId)?.toString() }.getOrNull()
                            db.updateDownloadDone(item.id, uri, now)
                        }
                        DownloadManager.STATUS_FAILED -> {
                            db.updateDownloadFailed(item.id, reasonText(reason), now)
                        }
                        DownloadManager.STATUS_PAUSED -> {
                            progress[item.id] = DlProgress(bytes, total)
                            if (item.status != "paused") db.updateDownloadStatus(item.id, "paused")
                        }
                        DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PENDING -> {
                            progress[item.id] = DlProgress(bytes, total)
                            if (item.status != "running") db.updateDownloadStatus(item.id, "running")
                        }
                        else -> progress[item.id] = DlProgress(bytes, total)
                    }
                }
            }
            if (cursor != null) {
                // Téléchargements actifs disparus du DownloadManager (purge, app arrêtée, etc.).
                val now = System.currentTimeMillis()
                for (item in active) {
                    if (item.dmId !in seen) {
                        db.updateDownloadFailed(item.id, "Téléchargement introuvable dans le gestionnaire système.", now)
                    }
                }
            }
        }
        return db.listDownloads() to progress
    }

    /** Lance un téléchargement. Lève IllegalStateException avec un message lisible en cas d'échec. */
    fun enqueue(info: MediaInfo, fmt: FormatDto): Long {
        val url = fmt.url.trim()
        if (url.isEmpty()) throw IllegalStateException("Ce format n'a pas d'URL téléchargeable.")

        val isAudio = fmt.isAudio
        val ext = fmt.ext.lowercase().ifBlank { if (isAudio) "m4a" else "mp4" }
        val dirType = if (isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
        val folder = "OpenGrab"

        @Suppress("DEPRECATION")
        val publicDir = Environment.getExternalStoragePublicDirectory(dirType)
        val fileName = uniqueFileName(publicDir, folder, buildFileName(info, fmt), ext)

        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle(info.title.take(120))
            .setDescription(if (isAudio) "OpenGrab • Audio • ${fmt.label}" else "OpenGrab • Vidéo • ${fmt.label}")
            .setMimeType(mimeFor(ext))
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(true)
            .setDestinationInExternalPublicDir(dirType, "$folder/$fileName")

        for ((key, value) in fmt.headers) {
            try {
                request.addRequestHeader(key, value)
            } catch (_: Exception) {
                // En-tête refusé par DownloadManager : on l'ignore.
            }
        }

        val dmId = try {
            dm.enqueue(request)
        } catch (e: Exception) {
            throw IllegalStateException("Impossible de lancer le téléchargement : ${e.message ?: "erreur système"}")
        }
        if (dmId <= 0L) throw IllegalStateException("Le gestionnaire de téléchargement a refusé la requête.")

        val filePath = File(File(publicDir, folder), fileName).absolutePath
        db.insertDownload(
            DownloadItem(
                id = 0,
                dmId = dmId,
                title = info.title,
                url = url,
                sourceUrl = info.webpageUrl,
                thumbnail = info.thumbnail,
                mediaType = if (isAudio) "audio" else "video",
                formatLabel = fmt.label,
                ext = ext,
                status = "running",
                localUri = null,
                filePath = filePath,
                duration = info.duration ?: 0,
                createdAt = System.currentTimeMillis(),
                completedAt = null,
                error = null,
            )
        )
        return dmId
    }

    /** Annule / retire un téléchargement et supprime le fichier associé. */
    fun delete(item: DownloadItem) {
        if (item.dmId > 0) runCatching { dm.remove(item.dmId) }
        val paths = buildList {
            item.filePath?.let { add(it) }
            item.localUri?.let { uri ->
                if (uri.startsWith("file://")) runCatching { Uri.parse(uri).path }.getOrNull()?.let { add(it) }
            }
        }
        for (path in paths) {
            runCatching {
                val f = File(path)
                if (f.exists()) f.delete()
            }
        }
        db.deleteDownload(item.id)
    }

    private fun reasonText(reason: Int): String = when (reason) {
        1001 -> "Erreur d'écriture du fichier."
        1002, 1003 -> "Le serveur a refusé le téléchargement (redirection ou code HTTP)."
        1004 -> "Erreur réseau pendant le téléchargement."
        1005 -> "Trop de redirections."
        1008 -> "Impossible de reprendre le téléchargement."
        1988 -> "Espace de stockage insuffisant."
        1989 -> "Stockage externe introuvable."
        1990 -> "Un fichier du même nom existe déjà."
        else -> if (reason >= 400 && reason < 600) "Erreur HTTP $reason." else "Erreur (code $reason)."
    }
}
