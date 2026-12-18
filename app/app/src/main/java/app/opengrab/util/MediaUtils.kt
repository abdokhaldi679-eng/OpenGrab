package app.opengrab.util

import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import app.opengrab.data.DownloadItem
import app.opengrab.data.FormatDto
import app.opengrab.data.MediaInfo
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/* ---------- Formatage ---------- */

fun formatBytes(bytes: Long?): String {
    if (bytes == null || bytes <= 0L) return "—"
    val kb = 1024.0
    return when {
        bytes < kb -> "$bytes o"
        bytes < kb * kb -> String.format(Locale.FRENCH, "%.0f Ko", bytes / kb)
        bytes < kb * kb * kb -> String.format(Locale.FRENCH, "%.1f Mo", bytes / (kb * kb))
        else -> String.format(Locale.FRENCH, "%.2f Go", bytes / (kb * kb * kb))
    }
}

fun formatBytesOrUnknown(bytes: Long?): String =
    if (bytes == null || bytes <= 0L) "taille inconnue" else formatBytes(bytes)

fun formatDuration(totalSeconds: Int?): String {
    if (totalSeconds == null || totalSeconds <= 0) return ""
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.ROOT, "%d:%02d", m, s)
}

fun formatDate(ms: Long): String = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRENCH).format(Date(ms))

fun mimeFor(ext: String): String = when (ext.lowercase(Locale.ROOT)) {
    "mp4", "m4v" -> "video/mp4"
    "webm" -> "video/webm"
    "mkv" -> "video/x-matroska"
    "3gp" -> "video/3gpp"
    "mov" -> "video/quicktime"
    "avi" -> "video/x-msvideo"
    "m4a" -> "audio/mp4"
    "mp3" -> "audio/mpeg"
    "aac" -> "audio/aac"
    "opus", "ogg", "oga" -> "audio/ogg"
    "wav" -> "audio/wav"
    "flac" -> "audio/flac"
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "webp" -> "image/webp"
    "gif" -> "image/gif"
    else -> "application/octet-stream"
}

fun isVideoExt(ext: String): Boolean = mimeFor(ext).startsWith("video/")
fun isAudioExt(ext: String): Boolean = mimeFor(ext).startsWith("audio/")
fun isImageExt(ext: String): Boolean = mimeFor(ext).startsWith("image/")

/* ---------- Noms de fichiers ---------- */

fun sanitizeFileName(raw: String): String {
    val cleaned = raw
        .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .trim('.')
        .take(80)
        .trim()
    return cleaned.ifBlank { "media" }
}

/** "Titre (1080p)" — le nom final sera complété par uniqueFileName(). */
fun buildFileName(info: MediaInfo, fmt: FormatDto): String {
    val base = sanitizeFileName(info.title)
    val quality = fmt.quality.trim().takeIf {
        it.isNotEmpty() && !it.equals("Vidéo", ignoreCase = true) && !it.equals("Audio", ignoreCase = true)
    }
    return if (quality != null) "$base (${sanitizeFileName(quality)})" else base
}

/** Choisit un nom non utilisé dans publicDir/folder (vérification "best effort" selon les droits). */
fun uniqueFileName(publicDir: File, folder: String, baseName: String, ext: String): String {
    val dir = File(publicDir, folder)
    val safeBase = baseName.take(90).trim().trim('.').ifBlank { "opengrab_${System.currentTimeMillis()}" }
    var candidate = "$safeBase.$ext"
    var i = 1
    while (i < 200 && runCatching { File(dir, candidate).exists() }.getOrDefault(false)) {
        candidate = "$safeBase ($i).$ext"
        i++
    }
    return candidate
}

/* ---------- URIs, partage, lecteur ---------- */

fun downloadManager(context: Context): DownloadManager? =
    context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager

/** URI lisible par ExoPlayer (content:// de DownloadManager en priorité, sinon fichier local). */
fun resolvePlayerUri(context: Context, item: DownloadItem): Uri? {
    val local = item.localUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
    if (local != null && local.scheme == "content") return local
    val path = local?.path ?: item.filePath
    if (!path.isNullOrBlank()) {
        val file = File(path)
        if (file.exists()) return Uri.fromFile(file)
    }
    val dm = downloadManager(context)
    if (dm != null && item.dmId > 0) {
        val uri = runCatching { dm.getUriForDownloadedFile(item.dmId) }.getOrNull()
        if (uri != null && uri.scheme == "content") return uri
    }
    return item.localUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
}

/** URI partageable via FileProvider (compatible FLAG_GRANT_READ_URI_PERMISSION). */
fun resolveShareUri(context: Context, item: DownloadItem): Uri? {
    val paths = buildList {
        item.localUri?.let { uri ->
            if (uri.startsWith("file://")) runCatching { Uri.parse(uri).path }.getOrNull()?.let { add(it) }
        }
        item.filePath?.let { add(it) }
    }
    for (path in paths) {
        val file = File(path)
        if (file.exists()) {
            val uri = runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }.getOrNull()
            if (uri != null) return uri
        }
    }
    return resolvePlayerUri(context, item)?.takeIf { it.scheme == "content" }
}

fun shareDownload(context: Context, item: DownloadItem) {
    val uri = resolveShareUri(context, item)
    if (uri == null) {
        Toast.makeText(context, "Fichier introuvable sur le stockage.", Toast.LENGTH_SHORT).show()
        return
    }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeFor(item.ext)
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, item.title)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { context.startActivity(Intent.createChooser(intent, "Partager via")) }
        .onFailure { Toast.makeText(context, "Aucune application pour partager ce fichier.", Toast.LENGTH_SHORT).show() }
}

fun shareFile(context: Context, file: File) {
    val uri = runCatching {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }.getOrNull()
    if (uri == null) {
        Toast.makeText(context, "Partage impossible.", Toast.LENGTH_SHORT).show()
        return
    }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeFor(file.extension)
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { context.startActivity(Intent.createChooser(intent, "Partager via")) }
        .onFailure { Toast.makeText(context, "Aucune application pour partager.", Toast.LENGTH_SHORT).show() }
}

fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

/* ---------- Statuts WhatsApp ---------- */

private val STATUS_EXTENSIONS = setOf(
    "jpg", "jpeg", "png", "webp", "mp4", "3gp", "mkv", "webm", "gif",
    "mp3", "m4a", "aac", "ogg", "opus"
)

@Suppress("DEPRECATION")
fun statusDirectories(): List<File> {
    val root = Environment.getExternalStorageDirectory()
    return listOf(
        File(root, "Android/media/com.whatsapp/WhatsApp/Media/.Statuses"),
        File(root, "WhatsApp/Media/.Statuses"),
        File(root, "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses"),
        File(root, "WhatsApp Business/Media/.Statuses"),
    )
}

fun scanStatusFiles(): List<File> {
    val out = ArrayList<File>()
    for (dir in statusDirectories()) {
        val files = runCatching {
            dir.listFiles { f ->
                f.isFile && !f.name.startsWith(".") && f.extension.lowercase(Locale.ROOT) in STATUS_EXTENSIONS
            }
        }.getOrNull() ?: continue
        out.addAll(files)
    }
    return out.sortedByDescending { it.lastModified() }
}

fun isVideoFile(file: File): Boolean = isVideoExt(file.extension)

/** Android 11+ : accès « tous les fichiers » ; Android 10- : permission de lecture du stockage. */
fun hasStatusPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.READ_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
    }
}
