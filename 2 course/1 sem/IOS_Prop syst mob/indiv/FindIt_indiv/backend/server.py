#!/usr/bin/env python3
"""FindIt educational REST backend. SQLite + files, no third-party dependencies.

Individual assignment: [DATA-SYNC-4] remote sync, [NET-UX-4] HTTP API,
[NET-MEDIA-2] media downloads. Public listings/photos are intentional for this demo.

Run: python3 backend/server.py --host 127.0.0.1 --port 8765
Base URL for iOS Simulator: http://127.0.0.1:8765/api
Use a TLS reverse proxy before exposing to the internet.
"""
# [DATA-SYNC-4] Этот сервер запускается ОТДЕЛЬНО от Xcode: объявления — SQLite,
# фотографии — JPEG-файлы. Клиент ItemAPI.swift передаёт JSON и изображения.
# [NET-UX-4] health /api/health нужен для проверки доступности именно сервера.
from __future__ import annotations
import argparse
from contextlib import contextmanager
import hashlib
import hmac
import json
import math
import os
import re
import sqlite3
import tempfile
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlsplit
from uuid import UUID

APPLE_EPOCH_OFFSET = 978307200
MAX_JSON = 128 * 1024
MAX_IMAGE = 8 * 1024 * 1024
UUID_PATTERN = re.compile(r"^[a-fA-F0-9-]{36}$")
PHOTO_PATTERN = re.compile(r"^[A-Za-z0-9-]{1,90}\.jpg$")
SOF_MARKERS = {0xC0, 0xC1, 0xC2, 0xC3, 0xC5, 0xC6, 0xC7, 0xC9, 0xCA, 0xCB, 0xCD, 0xCE, 0xCF}


def valid_uuid(value: str) -> bool:
    if not isinstance(value, str) or not UUID_PATTERN.fullmatch(value):
        return False
    try:
        UUID(value)
        return True
    except ValueError:
        return False


def looks_like_jpeg(data: bytes) -> bool:
    """[NET-MEDIA-2] Check JPEG segment structure/dimensions without dependencies.

    NOT a full JPEG decoder or malicious-image scanner. The iOS client also checks
    ImageIO dimensions before storing downloads.
    """
    if len(data) < 20 or not data.startswith(b"\xff\xd8\xff") or not data.endswith(b"\xff\xd9"):
        return False
    position = 2
    dimensions = None
    while position < len(data) - 2:
        if data[position] != 0xFF:
            return False
        while position < len(data) - 2 and data[position] == 0xFF:
            position += 1
        marker = data[position]
        position += 1
        if marker == 0xDA:  # SOS: compressed scan starts here.
            if position + 2 > len(data) - 2:
                return False
            header_size = int.from_bytes(data[position:position + 2], "big")
            return dimensions is not None and header_size >= 2 and position + header_size < len(data) - 2
        if marker == 0xD9 or marker == 0xD8 or (0xD0 <= marker <= 0xD7):
            return False  # Unexpected marker before SOS.
        if position + 2 > len(data) - 2:
            return False
        length = int.from_bytes(data[position:position + 2], "big")
        if length < 2 or position + length > len(data) - 2:
            return False
        if marker in SOF_MARKERS:
            if length < 8:
                return False
            height = int.from_bytes(data[position + 3:position + 5], "big")
            width = int.from_bytes(data[position + 5:position + 7], "big")
            if not 1 <= width <= 12000 or not 1 <= height <= 12000:
                return False
            dimensions = (width, height)
        position += length
    return False


def normalized_item(payload: object, listing_id: str, owner_id: str) -> dict:
    # [DATA-SYNC-4] Reject invalid records BEFORE any database write.
    if not isinstance(payload, dict) or not isinstance(payload.get("id"), str) or payload["id"].lower() != listing_id.lower():
        raise ValueError("id mismatch")
    title = payload.get("title")
    note = payload.get("note")
    kind = payload.get("kind")
    owner = payload.get("owner")
    if not isinstance(title, str) or not 1 <= len(title.strip()) <= 90:
        raise ValueError("invalid title")
    if not isinstance(note, str) or len(note) > 2000:
        raise ValueError("invalid note")
    if kind not in ("Потеряно", "Найдено"):
        raise ValueError("invalid kind")
    if not isinstance(owner, str) or not 1 <= len(owner.strip()) <= 80:
        raise ValueError("invalid owner")
    if payload.get("ownerID") != owner_id:
        raise ValueError("ownerID mismatch")
    lat, lon = payload.get("lat"), payload.get("lon")
    if isinstance(lat, bool) or isinstance(lon, bool) or not isinstance(lat, (int, float)) or not isinstance(lon, (int, float)):
        raise ValueError("invalid coordinates")
    if not math.isfinite(lat) or not math.isfinite(lon) or not -90 <= lat <= 90 or not -180 <= lon <= 180:
        raise ValueError("invalid coordinates")
    date = payload.get("date")
    if isinstance(date, bool) or not isinstance(date, (float, int)) or not math.isfinite(date):
        raise ValueError("invalid date")
    photo = payload.get("photo")
    if photo is not None and (not isinstance(photo, str) or not PHOTO_PATTERN.fullmatch(photo)):
        raise ValueError("invalid photo")
    contact = payload.get("contact")
    if contact is not None and (not isinstance(contact, str) or len(contact) > 120):
        raise ValueError("invalid contact")
    if not isinstance(payload.get("resolved"), bool):
        raise ValueError("invalid resolved")
    return dict(id=str(UUID(listing_id)).upper(), title=title.strip(), note=note.strip(),
                kind=kind, owner=owner.strip(), ownerID=owner_id,
                lat=float(lat), lon=float(lon), date=date, photo=photo,
                dirty=False, resolved=payload["resolved"], contact=contact,
                updatedAt=time.time() - APPLE_EPOCH_OFFSET)


# [DATA-SYNC-4] Слой БД: подготовка таблицы, подключения и пути хранения JPEG.
class Database:
    def __init__(self, file: Path, media_dir: Path):
        self.file = Path(file)
        self.media_dir = Path(media_dir)
        self.file.parent.mkdir(parents=True, exist_ok=True)
        self.media_dir.mkdir(parents=True, exist_ok=True)
        with self.connect() as db:
            # [DATA-SYNC-4] Switch to WAL ONCE at startup, not on every HTTP request.
            db.execute("PRAGMA journal_mode=WAL")
            db.execute("""CREATE TABLE IF NOT EXISTS listings (
                id TEXT PRIMARY KEY, json TEXT NOT NULL, owner_id TEXT NOT NULL,
                token_hash TEXT NOT NULL, deleted INTEGER NOT NULL DEFAULT 0,
                updated REAL NOT NULL)""")
            db.execute("CREATE INDEX IF NOT EXISTS idx_listings_active ON listings(deleted, updated)")

    @contextmanager
    def connect(self):
        # [DATA-SYNC-4] WAL permits concurrent readers; transactions protect each write.
        db = sqlite3.connect(str(self.file), timeout=20)
        try:
            db.execute("PRAGMA busy_timeout=20000")
            with db:
                yield db
        finally:
            db.close()

    def listing_path(self, listing_id: str) -> Path:
        return self.media_dir / (str(UUID(listing_id)).upper() + ".jpg")


# [NET-DEL-4] Обработчики REST: GET читает, PUT создаёт/изменяет, DELETE удаляет.
# Этот Python-обработчик НЕ заменяет пользовательский URLSessionDelegate на iPhone.
def make_handler(database: Database):
    class Handler(BaseHTTPRequestHandler):
        server_version = "FindIt/1.0"
        def log_message(self, fmt, *args):
            # No authentication tokens in logs.
            super().log_message(fmt, *args)

        def respond(self, status: int, value: object = None, content_type="application/json"):
            if status == 204:
                data = b""
            elif content_type == "image/jpeg":
                data = value
            else:
                data = json.dumps(value if value is not None else {}, ensure_ascii=False, allow_nan=False).encode("utf-8")
            self.send_response(status)
            self.send_header("Content-Type", content_type)
            self.send_header("Content-Length", str(len(data)))
            self.send_header("Cache-Control", "no-store")
            self.send_header("X-Content-Type-Options", "nosniff")
            self.end_headers()
            if self.command != "HEAD":
                try: self.wfile.write(data)
                except BrokenPipeError: pass

        def error(self, status: int, reason: str):
            self.respond(status, {"error": reason})

        def read_body(self, limit: int):
            # [NET-UX-4] Bound request size to avoid unbounded memory allocation.
            content_length = self.headers.get("Content-Length")
            try: size = int(content_length or "-1")
            except ValueError: size = -1
            if size < 0 or size > limit:
                self.error(413, "invalid request size")
                return None
            return self.rfile.read(size)

        def route(self):
            path = urlsplit(self.path).path.rstrip("/")
            if path == "/api/health": return ("health", None)
            if path == "/api/listings": return ("listings", None)
            if path == "/api/deletions": return ("deletions", None)
            for segment in ("listings", "media"):
                prefix = f"/api/{segment}/"
                if path.startswith(prefix):
                    id_ = path[len(prefix):]
                    if valid_uuid(id_): return (segment[:-1] if segment == "listings" else "media", str(UUID(id_)).upper())
            return (None, None)

        def owner_credentials(self):
            # [NET-UX-4] Only the writer possessing this device secret may edit/delete.
            owner_id = self.headers.get("X-Owner-ID", "")
            token = self.headers.get("X-Device-Token", "")
            if not valid_uuid(owner_id) or not 32 <= len(token) <= 200 or not token.isascii():
                self.error(401, "missing device credentials")
                return None
            return str(UUID(owner_id)).upper(), hashlib.sha256(token.encode("ascii")).hexdigest()

        @staticmethod
        def matches(row, owner_id, token_hash):
            return row[0] == owner_id and hmac.compare_digest(row[1], token_hash)

        def do_GET(self):
            kind, listing_id = self.route()
            if kind == "health":
                self.respond(200, {"ok": True, "service": "FindIt", "version": 1})
            elif kind == "listings":
                with database.connect() as db:
                    rows = db.execute("SELECT json FROM listings WHERE deleted=0 ORDER BY updated DESC LIMIT 5000").fetchall()
                self.respond(200, [json.loads(row[0]) for row in rows])
            elif kind == "deletions":
                # [DATA-SYNC-4] Tombstones propagate server-side deletion to other devices.
                # Do not infer deletions from an incomplete /listings response.
                with database.connect() as db:
                    rows = db.execute("SELECT id FROM listings WHERE deleted=1 ORDER BY updated DESC").fetchall()
                self.respond(200, {"ids": [row[0] for row in rows]})
            elif kind == "media":
                with database.connect() as db:
                    row = db.execute("SELECT json FROM listings WHERE id=? AND deleted=0", (listing_id,)).fetchone()
                if not row or not json.loads(row[0]).get("photo"):
                    return self.error(404, "media not found")
                try: data = database.listing_path(listing_id).read_bytes()
                except FileNotFoundError: return self.error(404, "media not uploaded")
                self.respond(200, data, "image/jpeg")
            else: self.error(404, "not found")

        def do_PUT(self):
            kind, listing_id = self.route()
            if kind not in ("listing", "media"):
                return self.error(404, "not found")
            credentials = self.owner_credentials()
            if credentials is None: return
            owner_id, token_hash = credentials
            if kind == "listing":
                body = self.read_body(MAX_JSON)
                if body is None: return
                if self.headers.get("Content-Type", "").split(";")[0] != "application/json":
                    return self.error(415, "json required")
                try:
                    item = normalized_item(json.loads(body), listing_id, owner_id)
                except (TypeError, ValueError, UnicodeDecodeError) as exc:
                    return self.error(400, str(exc))
                with database.connect() as db:
                    # [DATA-SYNC-4] Serialize check-and-write with DELETE and other PUTs.
                    db.execute("BEGIN IMMEDIATE")
                    row = db.execute("SELECT owner_id, token_hash, deleted FROM listings WHERE id=?", (listing_id,)).fetchone()
                    if row and not self.matches(row, owner_id, token_hash):
                        return self.error(403, "not owner")
                    if row and row[2]: return self.error(409, "listing deleted")
                    previous = db.execute("SELECT json FROM listings WHERE id=?", (listing_id,)).fetchone()
                    previous_photo = json.loads(previous[0]).get("photo") if previous else None
                    db.execute("""INSERT INTO listings(id,json,owner_id,token_hash,deleted,updated)
                        VALUES(?,?,?,?,0,?) ON CONFLICT(id) DO UPDATE SET
                        json=excluded.json, updated=excluded.updated""",
                        (listing_id, json.dumps(item, ensure_ascii=False), owner_id, token_hash, time.time()))
                    # [MEDIA-OPT-6] Remove outdated media while holding the listing write lock.
                    if previous_photo and previous_photo != item["photo"]:
                        database.listing_path(listing_id).unlink(missing_ok=True)
                self.respond(200 if row else 201, {"ok": True})
            else:
                if self.headers.get("Content-Type", "").split(";")[0] != "image/jpeg":
                    return self.error(415, "image/jpeg required")
                body = self.read_body(MAX_IMAGE)
                if body is None: return
                if not looks_like_jpeg(body):
                    return self.error(400, "invalid JPEG")
                with database.connect() as db:
                    db.execute("BEGIN IMMEDIATE")
                    row = db.execute("SELECT owner_id, token_hash, deleted, json FROM listings WHERE id=?", (listing_id,)).fetchone()
                    if not row or row[2] or not json.loads(row[3]).get("photo"):
                        return self.error(409, "listing not ready for media")
                    if not self.matches(row, owner_id, token_hash):
                        return self.error(403, "not owner")
                    # [MEDIA-LOCAL-4 + NET-MEDIA-2] Atomic replace: clients never see a half-written image.
                    with tempfile.NamedTemporaryFile(dir=database.media_dir, delete=False) as f:
                        temporary = Path(f.name)
                        f.write(body)
                    try: os.replace(temporary, database.listing_path(listing_id))
                    finally: temporary.unlink(missing_ok=True)
                self.respond(201, {"ok": True})

        def do_DELETE(self):
            kind, listing_id = self.route()
            if kind != "listing": return self.error(404, "not found")
            credentials = self.owner_credentials()
            if credentials is None: return
            owner_id, token_hash = credentials
            with database.connect() as db:
                # [DATA-SYNC-4] An atomic tombstone prevents an offline client from reviving this ID.
                db.execute("BEGIN IMMEDIATE")
                row = db.execute("SELECT owner_id, token_hash FROM listings WHERE id=?", (listing_id,)).fetchone()
                if row is None: return self.error(404, "not found")
                if not self.matches(row, owner_id, token_hash): return self.error(403, "not owner")
                db.execute("UPDATE listings SET deleted=1, updated=? WHERE id=?", (time.time(), listing_id))
                database.listing_path(listing_id).unlink(missing_ok=True)
            self.respond(204, {})
    return Handler


def make_server(host: str, port: int, data_directory: Path) -> ThreadingHTTPServer:
    database = Database(data_directory / "findit.sqlite3", data_directory / "media")
    return ThreadingHTTPServer((host, port), make_handler(database))


def main():
    parser = argparse.ArgumentParser(description="FindIt local API server")
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=8765)
    parser.add_argument("--data", type=Path, default=Path(os.environ.get("FINDIT_DATA_DIR", "backend/data")))
    args = parser.parse_args()
    server = make_server(args.host, args.port, args.data)
    print(f"FindIt backend: http://{args.host}:{server.server_port}/api", flush=True)
    try: server.serve_forever()
    except KeyboardInterrupt: pass
    finally: server.server_close()


if __name__ == "__main__": main()
