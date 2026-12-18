package app.opengrab.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Base SQLite locale : bibliothèque de téléchargements + historique des analyses. */
class OpenGrabDb(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS downloads (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                dm_id INTEGER NOT NULL DEFAULT -1,
                title TEXT NOT NULL,
                url TEXT NOT NULL,
                source_url TEXT NOT NULL DEFAULT '',
                thumbnail TEXT,
                media_type TEXT NOT NULL DEFAULT 'video',
                format_label TEXT NOT NULL DEFAULT '',
                ext TEXT NOT NULL DEFAULT 'mp4',
                status TEXT NOT NULL DEFAULT 'running',
                local_uri TEXT,
                file_path TEXT,
                duration INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL,
                completed_at INTEGER,
                error TEXT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_downloads_status ON downloads(status)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_downloads_created ON downloads(created_at DESC)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                url TEXT NOT NULL,
                title TEXT NOT NULL,
                uploader TEXT,
                thumbnail TEXT,
                extractor TEXT,
                duration INTEGER NOT NULL DEFAULT 0,
                media_type TEXT NOT NULL DEFAULT 'video',
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_history_created ON history(created_at DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Version 1 uniquement pour l'instant.
    }

    /* ---------- downloads ---------- */

    fun insertDownload(item: DownloadItem): Long {
        val values = ContentValues().apply {
            put("dm_id", item.dmId)
            put("title", item.title)
            put("url", item.url)
            put("source_url", item.sourceUrl)
            put("thumbnail", item.thumbnail)
            put("media_type", item.mediaType)
            put("format_label", item.formatLabel)
            put("ext", item.ext)
            put("status", item.status)
            put("local_uri", item.localUri)
            put("file_path", item.filePath)
            put("duration", item.duration)
            put("created_at", item.createdAt)
            put("completed_at", item.completedAt)
            put("error", item.error)
        }
        return writableDatabase.insert("downloads", null, values)
    }

    fun listDownloads(): List<DownloadItem> {
        val out = ArrayList<DownloadItem>()
        readableDatabase.rawQuery("SELECT * FROM downloads ORDER BY created_at DESC", null).use { c ->
            while (c.moveToNext()) out.add(c.toDownload())
        }
        return out
    }

    fun getDownload(id: Long): DownloadItem? {
        readableDatabase.rawQuery("SELECT * FROM downloads WHERE id = ?", arrayOf(id.toString())).use { c ->
            if (c.moveToFirst()) return c.toDownload()
        }
        return null
    }

    fun updateDownloadStatus(id: Long, status: String) {
        val values = ContentValues().apply { put("status", status) }
        writableDatabase.update("downloads", values, "id = ?", arrayOf(id.toString()))
    }

    fun updateDownloadDone(id: Long, localUri: String?, completedAt: Long) {
        val values = ContentValues().apply {
            put("status", "done")
            put("local_uri", localUri)
            put("completed_at", completedAt)
            putNull("error")
        }
        writableDatabase.update("downloads", values, "id = ?", arrayOf(id.toString()))
    }

    fun updateDownloadFailed(id: Long, error: String, completedAt: Long) {
        val values = ContentValues().apply {
            put("status", "failed")
            put("error", error)
            put("completed_at", completedAt)
        }
        writableDatabase.update("downloads", values, "id = ?", arrayOf(id.toString()))
    }

    fun deleteDownload(id: Long) {
        writableDatabase.delete("downloads", "id = ?", arrayOf(id.toString()))
    }

    private fun Cursor.toDownload(): DownloadItem = DownloadItem(
        id = getLong(getColumnIndexOrThrow("id")),
        dmId = getLong(getColumnIndexOrThrow("dm_id")),
        title = getString(getColumnIndexOrThrow("title")) ?: "",
        url = getString(getColumnIndexOrThrow("url")) ?: "",
        sourceUrl = getString(getColumnIndexOrThrow("source_url")) ?: "",
        thumbnail = getStringOrNull("thumbnail"),
        mediaType = getString(getColumnIndexOrThrow("media_type")) ?: "video",
        formatLabel = getString(getColumnIndexOrThrow("format_label")) ?: "",
        ext = getString(getColumnIndexOrThrow("ext")) ?: "mp4",
        status = getString(getColumnIndexOrThrow("status")) ?: "running",
        localUri = getStringOrNull("local_uri"),
        filePath = getStringOrNull("file_path"),
        duration = getInt(getColumnIndexOrThrow("duration")),
        createdAt = getLong(getColumnIndexOrThrow("created_at")),
        completedAt = getLongOrNull("completed_at"),
        error = getStringOrNull("error"),
    )

    /* ---------- history ---------- */

    fun insertHistory(item: HistoryItem): Long {
        val values = ContentValues().apply {
            put("url", item.url)
            put("title", item.title)
            put("uploader", item.uploader)
            put("thumbnail", item.thumbnail)
            put("extractor", item.extractor)
            put("duration", item.duration)
            put("media_type", item.mediaType)
            put("created_at", item.createdAt)
        }
        return writableDatabase.insert("history", null, values)
    }

    fun listHistory(limit: Int): List<HistoryItem> {
        val out = ArrayList<HistoryItem>()
        readableDatabase.rawQuery("SELECT * FROM history ORDER BY created_at DESC LIMIT ?", arrayOf(limit.toString())).use { c ->
            while (c.moveToNext()) {
                out.add(
                    HistoryItem(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        url = c.getString(c.getColumnIndexOrThrow("url")) ?: "",
                        title = c.getString(c.getColumnIndexOrThrow("title")) ?: "",
                        uploader = c.getStringOrNull("uploader"),
                        thumbnail = c.getStringOrNull("thumbnail"),
                        extractor = c.getStringOrNull("extractor"),
                        duration = c.getInt(c.getColumnIndexOrThrow("duration")),
                        mediaType = c.getString(c.getColumnIndexOrThrow("media_type")) ?: "video",
                        createdAt = c.getLong(c.getColumnIndexOrThrow("created_at")),
                    )
                )
            }
        }
        return out
    }

    fun clearHistory() {
        writableDatabase.delete("history", null, null)
    }

    private fun Cursor.getStringOrNull(column: String): String? {
        val index = getColumnIndexOrThrow(column)
        return if (isNull(index)) null else getString(index)
    }

    private fun Cursor.getLongOrNull(column: String): Long? {
        val index = getColumnIndexOrThrow(column)
        return if (isNull(index)) null else getLong(index)
    }

    companion object {
        private const val DB_NAME = "opengrab.db"
        private const val DB_VERSION = 1
    }
}
