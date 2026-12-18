package app.opengrab.util

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.util.Locale

/** Enregistre un statut WhatsApp dans la galerie publique (Pictures/OpenGrab, Movies/OpenGrab, Music/OpenGrab). */
object StatusSaver {

    data class SaveResult(val ok: Boolean, val message: String)

    private const val FOLDER = "OpenGrab"

    fun save(context: Context, source: File): SaveResult {
        if (!source.exists()) return SaveResult(false, "Fichier source introuvable.")
        val ext = source.extension.lowercase(Locale.ROOT)
        val mime = mimeFor(ext)
        val isVideo = mime.startsWith("video/")
        val isAudio = mime.startsWith("audio/")
        val subDir = when {
            isVideo -> Environment.DIRECTORY_MOVIES
            isAudio -> Environment.DIRECTORY_MUSIC
            else -> Environment.DIRECTORY_PICTURES
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveModern(context, source, subDir, mime, isVideo, isAudio)
        } else {
            saveLegacy(context, source, subDir, mime)
        }
    }

    private fun saveModern(
        context: Context,
        source: File,
        subDir: String,
        mime: String,
        isVideo: Boolean,
        isAudio: Boolean,
    ): SaveResult {
        val collection = when {
            isVideo -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            isAudio -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, source.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$subDir/$FOLDER")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = runCatching { resolver.insert(collection, values) }.getOrNull()
            ?: return SaveResult(false, "Impossible de créer le fichier dans la galerie.")
        return try {
            resolver.openOutputStream(uri)?.use { out -> source.inputStream().use { it.copyTo(out) } }
                ?: throw IOException("flux de sortie indisponible")
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            SaveResult(true, "Enregistré dans $subDir/$FOLDER/${source.name}")
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            SaveResult(false, "Échec de l'enregistrement : ${e.message ?: "erreur inconnue"}")
        }
    }

    @Suppress("DEPRECATION")
    private fun saveLegacy(context: Context, source: File, subDir: String, mime: String): SaveResult {
        return try {
            val dir = File(Environment.getExternalStoragePublicDirectory(subDir), FOLDER)
            if (!dir.exists() && !dir.mkdirs()) {
                return SaveResult(false, "Impossible de créer le dossier $subDir/$FOLDER.")
            }
            var dest = File(dir, source.name)
            var i = 1
            while (dest.exists() && i < 200) {
                dest = File(dir, "${source.nameWithoutExtension} ($i).${source.extension}")
                i++
            }
            source.inputStream().use { input -> dest.outputStream().use { out -> input.copyTo(out) } }
            MediaScannerConnection.scanFile(context, arrayOf(dest.absolutePath), arrayOf(mime), null)
            SaveResult(true, "Enregistré dans $subDir/$FOLDER/${dest.name}")
        } catch (e: Exception) {
            SaveResult(false, "Échec de l'enregistrement : ${e.message ?: "erreur inconnue"}")
        }
    }
}
