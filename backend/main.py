"""OpenGrab backend — extraction de formats via yt-dlp.

Service auto-hébergé, sans publicité, sans traçage et sans compte.
Endpoints :
  GET  /health     -> état du service + version de yt-dlp
  POST /api/info   -> {"url": "..."} => métadonnées + formats vidéo / audio
"""
from __future__ import annotations

import itertools
import re
from typing import Any, Optional

import yt_dlp
from fastapi import FastAPI, HTTPException
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel, Field

APP_VERSION = "1.0.0"
MAX_VIDEO_FORMATS = 30
MAX_AUDIO_FORMATS = 15

# Protocoles non téléchargeables directement comme fichier autonome (manifestes HLS/DASH, flux temps réel).
UNSAFE_PROTOCOLS = {
    "m3u8", "m3u8_native", "m3u8_frag_urls",
    "dash", "dash_segments",
    "rtmp", "rtmpe", "rtsp", "mhtml", "websocket",
}
ALLOWED_HEADERS = ("User-Agent", "Referer", "Origin", "Accept-Language")

YDL_OPTS: dict[str, Any] = {
    "quiet": True,
    "no_warnings": True,
    "skip_download": True,
    "noplaylist": True,
    "socket_timeout": 25,
    "retries": 3,
    "extractor_retries": 2,
}

app = FastAPI(title="OpenGrab backend", version=APP_VERSION)
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_methods=["*"],
    allow_headers=["*"],
)

URL_RE = re.compile(r"^https?://[^\s]+$", re.IGNORECASE)
ANSI_RE = re.compile(r"\x1b\[[0-9;]*m")


class InfoRequest(BaseModel):
    url: str = Field(min_length=4, max_length=2048)


def _yt_dlp_version() -> str:
    try:
        return yt_dlp.version.__version__  # type: ignore[attr-defined]
    except Exception:
        return "unknown"


def _to_int(value: Any) -> Optional[int]:
    try:
        return int(value) if value is not None else None
    except (TypeError, ValueError):
        return None


def _to_float(value: Any) -> Optional[float]:
    try:
        return float(value) if value is not None else None
    except (TypeError, ValueError):
        return None


def _codec_short(raw: Any) -> Optional[str]:
    if not raw:
        return None
    value = str(raw).lower()
    if value == "none":
        return None
    if value.startswith(("avc", "h264")):
        return "H.264"
    if value.startswith(("hev", "h265")):
        return "H.265"
    if value.startswith(("vp9", "vp09")):
        return "VP9"
    if value.startswith("av01"):
        return "AV1"
    if value.startswith(("mp4a", "aac")):
        return "AAC"
    if value.startswith("opus"):
        return "Opus"
    if value.startswith("vorbis"):
        return "Vorbis"
    if value.startswith("mp3"):
        return "MP3"
    return value.split(".")[0][:16]


def _human_error(exc: Exception) -> str:
    msg = ANSI_RE.sub("", str(exc)).replace("ERROR: ", "").strip()
    lowered = msg.lower()
    hints = (
        ("unsupported url", "Lien non pris en charge par l'extracteur."),
        ("is not a valid url", "Lien invalide."),
        ("private video", "Cette vidéo est privée."),
        ("video unavailable", "Cette vidéo n'est pas disponible."),
        ("sign in to confirm", "Le site demande une connexion (cookies requis) : non géré par ce serveur."),
        ("login required", "Le site demande une connexion : non géré par ce serveur."),
        ("members-only", "Contenu réservé aux membres : non accessible."),
        ("geo restrict", "Contenu bloqué dans votre région."),
        ("not available in your country", "Contenu bloqué dans votre région."),
        ("age", "Contenu soumis à une vérification d'âge : non accessible."),
        ("drm", "Contenu protégé par DRM : non pris en charge."),
        ("timed out", "Le site source n'a pas répondu à temps."),
        ("unable to download webpage", "Impossible de joindre le site source."),
        ("name or service not known", "Impossible de joindre le site source."),
        ("getaddrinfo failed", "Impossible de joindre le site source."),
    )
    for needle, text in hints:
        if needle in lowered:
            return text
    if len(msg) > 320:
        msg = msg[:320] + "…"
    return msg or "Extraction impossible."


def _allowed_headers(*sources: dict[str, Any]) -> dict[str, str]:
    headers: dict[str, str] = {}
    for src in sources:
        for key, value in (src or {}).items():
            for allowed in ALLOWED_HEADERS:
                if key.lower() == allowed.lower() and value and allowed not in headers:
                    headers[allowed] = str(value)
    return headers


def _normalize_format(fmt: dict[str, Any], info: dict[str, Any]) -> Optional[dict[str, Any]]:
    url = fmt.get("url")
    if not url or fmt.get("has_drm"):
        return None

    protocol = str(fmt.get("protocol") or "").lower()
    if protocol in UNSAFE_PROTOCOLS:
        return None
    path_part = str(url).split("?", 1)[0].lower()
    if path_part.endswith((".m3u8", ".mpd", ".ism")) or str(url).lower().startswith(("rtmp", "rtsp", "ws")):
        return None

    vcodec_raw = fmt.get("vcodec")
    acodec_raw = fmt.get("acodec")
    vcodec = str(vcodec_raw or "").lower()
    acodec = str(acodec_raw or "").lower()
    resolution = str(fmt.get("resolution") or "").lower()

    height = _to_int(fmt.get("height"))
    width = _to_int(fmt.get("width"))
    fps = _to_float(fmt.get("fps"))
    abr = _to_float(fmt.get("abr"))
    tbr = _to_float(fmt.get("tbr"))
    filesize = _to_int(fmt.get("filesize"))
    filesize_approx = _to_int(fmt.get("filesize_approx"))

    duration = _to_float(info.get("duration"))
    if not filesize and not filesize_approx and tbr and duration:
        filesize_approx = int(tbr * 1000.0 / 8.0 * duration)

    ext = str(fmt.get("ext") or "bin").lower()
    audio_only = (vcodec == "none") or (resolution == "audio only")
    if not audio_only and vcodec_raw is None and acodec_raw == "none":
        audio_only = True

    if audio_only:
        kind = "audio"
        has_video = False
        has_audio = True
    else:
        kind = "video"
        has_video = True
        # acodec == "none" => flux vidéo seul ; acodec absent => on suppose audio présent.
        has_audio = acodec != "none"

    vcodec_s = _codec_short(vcodec_raw)
    acodec_s = _codec_short(acodec_raw)

    fps_short: Optional[int] = None
    if fps:
        rounded = int(round(fps))
        if 10 <= rounded <= 240:
            fps_short = rounded

    if kind == "video":
        if height:
            quality = f"{height}p" + (f"{fps_short}" if fps_short and fps_short > 35 else "")
        elif fmt.get("format_note"):
            quality = str(fmt["format_note"])[:24]
        else:
            quality = "Vidéo"
        parts = [quality, ext.upper()]
        if vcodec_s:
            parts.append(vcodec_s)
        if fps_short and fps_short > 35:
            parts.append(f"{fps_short} fps")
        parts.append("avec audio" if has_audio else "vidéo seule")
        label = " • ".join(parts)
    else:
        if abr:
            quality = f"{int(round(abr))} kbps"
        elif tbr:
            quality = f"{int(round(tbr))} kbps"
        elif fmt.get("format_note"):
            quality = str(fmt["format_note"])[:24]
        else:
            quality = "Audio"
        parts = [quality, ext.upper()]
        if acodec_s:
            parts.append(acodec_s)
        label = " • ".join(parts)

    headers = _allowed_headers(fmt.get("http_headers") or {}, info.get("http_headers") or {})
    if headers:
        headers.pop("Origin", None)
        headers.pop("Accept-Language", None)

    return {
        "format_id": str(fmt.get("format_id") or f"{kind}-{height or 0}-{ext}"),
        "kind": kind,
        "ext": ext,
        "label": label,
        "quality": quality,
        "height": height if has_video else None,
        "width": width if has_video else None,
        "fps": fps_short if has_video else None,
        "vcodec": vcodec_s,
        "acodec": acodec_s,
        "has_video": has_video,
        "has_audio": has_audio,
        "filesize": filesize,
        "filesize_approx": filesize_approx,
        "abr": round(abr, 1) if abr else None,
        "protocol": protocol or None,
        "url": str(url),
        "headers": headers,
        "note": str(fmt.get("format_note") or "")[:60] or None,
    }


def _select_formats(info: dict[str, Any]) -> tuple[list[dict[str, Any]], list[dict[str, Any]]]:
    raw_formats = info.get("formats") or []
    normalized: list[dict[str, Any]] = []
    for fmt in raw_formats:
        if not isinstance(fmt, dict):
            continue
        item = _normalize_format(fmt, info)
        if item:
            normalized.append(item)

    videos = [f for f in normalized if f["kind"] == "video"]
    audios = [f for f in normalized if f["kind"] == "audio"]

    # Filet de sécurité : certains extracteurs n'exposent qu'une URL directe.
    if not videos and not audios and info.get("url"):
        fallback = _normalize_format({**info, "format_id": info.get("format_id") or "direct"}, info)
        if fallback:
            (videos if fallback["kind"] == "video" else audios).append(fallback)

    def size_key(f: dict[str, Any]) -> int:
        return f.get("filesize") or f.get("filesize_approx") or 0

    # Vidéo : hauteur décroissante, puis avec audio d'abord, puis fps / débit.
    videos.sort(
        key=lambda f: (f.get("height") or 0, 1 if f["has_audio"] else 0, f.get("fps") or 0, size_key(f)),
        reverse=True,
    )
    seen_video: set[tuple[Any, ...]] = set()
    selected_videos: list[dict[str, Any]] = []
    for f in videos:
        key = (
            f.get("height"),
            f["has_audio"],
            f["ext"],
            "hf" if (f.get("fps") or 0) > 35 else "std",
        )
        if key in seen_video:
            continue
        seen_video.add(key)
        selected_videos.append(f)
        if len(selected_videos) >= MAX_VIDEO_FORMATS:
            break

    # Audio : débit décroissant.
    audios.sort(
        key=lambda f: (f.get("abr") or 0, size_key(f), 1 if f["ext"] in ("m4a", "mp3") else 0),
        reverse=True,
    )
    seen_audio: set[tuple[Any, ...]] = set()
    selected_audio: list[dict[str, Any]] = []
    for f in audios:
        bucket = int(round((f.get("abr") or 0) / 32.0))
        key = (f["ext"], bucket)
        if key in seen_audio:
            continue
        seen_audio.add(key)
        selected_audio.append(f)
        if len(selected_audio) >= MAX_AUDIO_FORMATS:
            break

    return selected_videos, selected_audio


def _pick_thumbnail(info: dict[str, Any]) -> Optional[str]:
    thumb = info.get("thumbnail")
    if isinstance(thumb, str) and thumb.startswith(("http://", "https://")):
        return thumb
    best: Optional[str] = None
    best_width = -1
    for t in info.get("thumbnails") or []:
        if not isinstance(t, dict):
            continue
        url = t.get("url")
        if not isinstance(url, str) or not url.startswith(("http://", "https://")):
            continue
        width = _to_int(t.get("width")) or 0
        if width >= best_width:
            best, best_width = url, width
    return best


def _extract(url: str) -> dict[str, Any]:
    with yt_dlp.YoutubeDL(YDL_OPTS) as ydl:
        info = ydl.extract_info(url, download=False)
    if not isinstance(info, dict):
        raise ValueError("Réponse d'extraction vide.")
    # Playlist pure (noplaylist ne s'applique qu'aux URL vidéo+liste) : on prend la première entrée.
    if (info.get("_type") in ("playlist", "multi_video") or not info.get("formats")) and info.get("entries") is not None:
        try:
            first = next(itertools.islice((e for e in info["entries"] if e), 1))
        except StopIteration:
            raise ValueError("Aucune vidéo trouvée dans cette playlist.")
        if isinstance(first, dict):
            info = first
    return info


@app.get("/")
def root() -> dict[str, Any]:
    return {
        "name": "OpenGrab backend",
        "version": APP_VERSION,
        "yt_dlp": _yt_dlp_version(),
        "endpoints": ["GET /health", "POST /api/info"],
    }


@app.get("/health")
def health() -> dict[str, Any]:
    return {
        "ok": True,
        "service": "opengrab-backend",
        "version": APP_VERSION,
        "yt_dlp": _yt_dlp_version(),
    }


@app.post("/api/info")
def api_info(body: InfoRequest) -> dict[str, Any]:
    url = body.url.strip()
    if not URL_RE.match(url):
        raise HTTPException(status_code=422, detail="Lien invalide : collez un lien http(s) complet.")
    try:
        info = _extract(url)
    except HTTPException:
        raise
    except Exception as exc:  # yt-dlp lève DownloadError / ExtractorError
        raise HTTPException(status_code=422, detail=_human_error(exc))

    videos, audios = _select_formats(info)
    if not videos and not audios:
        raise HTTPException(
            status_code=422,
            detail="Aucun format téléchargeable trouvé (contenu protégé, flux HLS/DASH ou site non pris en charge).",
        )

    duration = _to_float(info.get("duration"))
    extractor = str(info.get("extractor_key") or info.get("extractor") or "")
    return {
        "id": str(info.get("id") or ""),
        "title": str(info.get("title") or "Sans titre")[:300],
        "uploader": (str(info.get("uploader") or info.get("channel") or info.get("creator") or "")[:160]) or None,
        "duration": int(round(duration)) if duration else None,
        "thumbnail": _pick_thumbnail(info),
        "webpage_url": str(info.get("webpage_url") or url),
        "extractor": extractor,
        "original_url": url,
        "video_formats": videos,
        "audio_formats": audios,
        "yt_dlp": _yt_dlp_version(),
    }
