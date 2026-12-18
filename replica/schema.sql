-- OpenGrab — schéma local (SQLite, base "opengrab.db", version 1)
-- Appliqué par app/src/main/java/app/opengrab/data/OpenGrabDb.kt (SQLiteOpenHelper).

CREATE TABLE IF NOT EXISTS downloads (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    dm_id       INTEGER NOT NULL DEFAULT -1,   -- identifiant Android DownloadManager
    title       TEXT    NOT NULL,              -- titre du média
    url         TEXT    NOT NULL,              -- URL directe du fichier (format choisi)
    source_url  TEXT    NOT NULL DEFAULT '',   -- page d'origine (webpage_url)
    thumbnail   TEXT,                          -- URL de la vignette distante
    media_type  TEXT    NOT NULL DEFAULT 'video', -- video | audio
    format_label TEXT   NOT NULL DEFAULT '',   -- ex. "1080p • MP4 • H.264 • avec audio"
    ext         TEXT    NOT NULL DEFAULT 'mp4',
    status      TEXT    NOT NULL DEFAULT 'running', -- running | paused | done | failed
    local_uri   TEXT,                          -- URI content:// renvoyée par DownloadManager une fois terminé
    file_path   TEXT,                          -- chemin public attendu (Movies/OpenGrab/... ou Music/OpenGrab/...)
    duration    INTEGER NOT NULL DEFAULT 0,    -- durée en secondes
    created_at  INTEGER NOT NULL,              -- epoch ms
    completed_at INTEGER,
    error       TEXT                           -- raison d'échec lisible
);

CREATE INDEX IF NOT EXISTS idx_downloads_status  ON downloads(status);
CREATE INDEX IF NOT EXISTS idx_downloads_created ON downloads(created_at DESC);

CREATE TABLE IF NOT EXISTS history (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    url         TEXT    NOT NULL,              -- lien analysé (source_url)
    title       TEXT    NOT NULL,
    uploader    TEXT,
    thumbnail   TEXT,
    extractor   TEXT,
    duration    INTEGER NOT NULL DEFAULT 0,
    media_type  TEXT    NOT NULL DEFAULT 'video', -- type dominant de l'analyse (video | audio)
    created_at  INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_history_created ON history(created_at DESC);
