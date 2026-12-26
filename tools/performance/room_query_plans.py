"""Inspect representative Room queries against the checked-in schema."""
import json
import sqlite3
from pathlib import Path

root = Path(__file__).resolve().parents[2]
schema = json.loads(next((root / "app/schemas").rglob("16.json")).read_text(encoding="utf-8"))
db = sqlite3.connect(":memory:")
for entity in schema["database"]["entities"]:
    name = entity["tableName"]
    db.execute(entity["createSql"].replace("${TABLE_NAME}", name))
    for index in entity.get("indices", []):
        db.execute(index["createSql"].replace("${TABLE_NAME}", name))

queries = {
    "downloadedBySource": (
        "SELECT * FROM tracks WHERE downloadState='DOWNLOADED' AND sourceUrl IN (?)", ["x"]),
    "downloadedByIdentity": (
        "SELECT * FROM tracks WHERE downloadState='DOWNLOADED' AND sourceUrl IN (?) "
        "UNION SELECT * FROM tracks WHERE downloadState='DOWNLOADED' AND soundcloudId=? "
        "ORDER BY createdAt DESC", ["x", "x"]),
    "metadataCandidates": (
        """SELECT id,title,artist FROM tracks WHERE downloadState='DOWNLOADED'
        AND id >= COALESCE(?, '') AND (? IS NULL OR id != ?)
        AND (? OR title GLOB '*[^ -~]*' OR artist GLOB '*[^ -~]*'
        OR instr(title,char(0))>0 OR instr(artist,char(0))>0
        OR instr(title,'|')>0 OR instr(artist,'|')>0
        OR (lower(trim(artist))=? AND substr(lower(trim(title)),1,length(?))=?))
        ORDER BY id ASC LIMIT ?""", [None, None, None, False, "a", "t", "t", 256]),
    "deleteById": ("DELETE FROM tracks WHERE id=?", ["x"]),
    "deleteEmptyScan": ("DELETE FROM tracks WHERE origin='SOUNDO_DOWNLOAD' AND updatedAt < ?", [1]),
    "artworkReferences": (
        "SELECT EXISTS(SELECT 1 FROM tracks WHERE localArtworkUri=?) "
        "OR EXISTS(SELECT 1 FROM tracks WHERE fileUri=?) "
        "OR EXISTS(SELECT 1 FROM playlists WHERE localCoverUri=?)", ["x", "x", "x"]),
    "allTracks": ("SELECT * FROM tracks ORDER BY createdAt DESC", []),
    "scanStamps": ("SELECT id,updatedAt,origin FROM tracks", []),
}
for name, (query, args) in queries.items():
    plan = " | ".join(row[3] for row in db.execute("EXPLAIN QUERY PLAN " + query, args))
    print(f"{name}: {plan}")
