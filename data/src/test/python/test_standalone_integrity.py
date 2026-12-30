"""Host SQLite checks for upgrades and persistence across abrupt process exit."""

import json
import re
import sqlite3
import subprocess
import sys
import tempfile
import unittest
from contextlib import closing
from pathlib import Path


DATA_MODULE = Path(__file__).resolve().parents[3]
ROOM = DATA_MODULE / "src/main/java/com/desarrollodroide/data/local/room"
DATABASE_SOURCE = (ROOM / "database/BookmarksDatabase.kt").read_text()
V11_SOURCE = (ROOM / "database/Migration10To11.kt").read_text()
BOOKMARKS_DAO = (ROOM / "dao/BookmarksDao.kt").read_text()
LATEST_SCHEMA = DATA_MODULE / "schemas/com.desarrollodroide.data.local.room.database.BookmarksDatabase/16.json"

# Schema of the existing version 7 fixture in StandaloneMigrationTest.
VERSION_SEVEN = """
CREATE TABLE bookmarks (
    id INTEGER NOT NULL PRIMARY KEY, url TEXT NOT NULL, title TEXT NOT NULL,
    excerpt TEXT NOT NULL, author TEXT NOT NULL, is_public INTEGER NOT NULL,
    created_at TEXT NOT NULL DEFAULT '', modified_date TEXT NOT NULL,
    image_url TEXT NOT NULL, has_content INTEGER NOT NULL, has_archive INTEGER NOT NULL,
    has_ebook INTEGER NOT NULL DEFAULT 0, tags TEXT NOT NULL,
    create_archive INTEGER NOT NULL, create_ebook INTEGER NOT NULL DEFAULT 0
);
CREATE TABLE tags (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, n_bookmarks INTEGER NOT NULL);
CREATE TABLE bookmark_html (id INTEGER NOT NULL PRIMARY KEY, url TEXT NOT NULL, readableContentHtml TEXT NOT NULL);
CREATE TABLE bookmark_tag_cross_ref (bookmarkId INTEGER NOT NULL, tagId INTEGER NOT NULL, PRIMARY KEY (bookmarkId, tagId));
PRAGMA user_version=7;
"""

BOOKMARK_URL = "https://example.test/reading"
SAVED_HTML = "<p>A downloaded article for offline reading.</p>"
INITIAL_DATA = """
INSERT INTO bookmarks VALUES (
    10, ?, 'Saved bookmark', '', '', 0, '2025-01-01 01:02:03', '2025-01-01 01:02:03',
    '', 1, 0, 0, '[{"id":2,"name":"Reading","selected":false,"nBookmarks":1}]', 0, 0
)
"""

REPLACE_LIBRARY = (
    "DELETE FROM bookmark_html",
    "DELETE FROM bookmark_tag_cross_ref",
    "DELETE FROM bookmarks",
    "DELETE FROM tags",
)


def migrate(database, target):
    version, = database.execute("PRAGMA user_version").fetchone()
    while version < target:
        next_version = version + 1
        if next_version == 11:
            migrate_v11_sql(database)
            version = 11
            continue
        migration = re.search(
            rf"val MIGRATION_{version}_{next_version}\b(.*?)(?=\n        (?:val|fun) )",
            DATABASE_SOURCE, re.S,
        )
        statements = re.findall(r'\.execSQL\(\s*"([^"]+)"\s*\)', migration.group(1))
        if not statements:
            raise AssertionError(f"Expected SQL for migration {version} to {next_version}")
        database.execute("BEGIN")
        for statement in statements:
            if "VALUES ('rebuild')" in statement and next_version == 16:
                # The Android migration uses Jsoup. Use the same plain text for the one fixture.
                database.execute(
                    "UPDATE bookmark_html SET plain_text = ? WHERE readableContentHtml = ?",
                    ("A downloaded article for offline reading.", SAVED_HTML),
                )
            database.execute(statement)
        if next_version == 16:
            entities = json.loads(LATEST_SCHEMA.read_text())["database"]["entities"]
            index = next(entity for entity in entities if entity["tableName"] == "article_search")
            for trigger in index["contentSyncTriggers"]:
                database.execute(trigger)
        database.execute(f"PRAGMA user_version={next_version}")
        database.commit()
        version = next_version


def migrate_v11_sql(database):
    """Run the exact table rebuild SQL. Android instrumentation covers Kotlin URL and JSON backfill."""
    statements = re.findall(r'\.execSQL\(\s*(?:"""([\s\S]*?)"""|"([^"]+)")', V11_SOURCE)
    if not statements:
        raise AssertionError("Expected Room v11 rebuild SQL")
    database.execute("PRAGMA foreign_keys=ON")
    database.execute("BEGIN")
    for multiline, single in statements:
        database.execute(multiline or single)
    database.execute("PRAGMA user_version=11")
    database.commit()


def create_fixture(path, version):
    with closing(sqlite3.connect(path)) as db:
        db.execute("PRAGMA journal_mode=WAL")
        db.executescript(VERSION_SEVEN)
        db.execute(INITIAL_DATA, (BOOKMARK_URL,))
        db.execute("INSERT INTO tags VALUES (2, 'Reading', 1)")
        db.execute("INSERT INTO bookmark_tag_cross_ref VALUES (10, 2)")
        db.execute("INSERT INTO bookmark_tag_cross_ref VALUES (99, 2)")
        db.execute("INSERT INTO bookmark_html VALUES (99, ?, ?)", (BOOKMARK_URL, "Orphan"))
        db.execute("INSERT INTO bookmark_html VALUES (10, ?, ?)", (BOOKMARK_URL, SAVED_HTML))
        db.commit()
        migrate(db, version)


class StandaloneIntegrityTest(unittest.TestCase):
    def assert_saved_library(self, db, title="Saved bookmark"):
        self.assertEqual(db.execute("PRAGMA integrity_check").fetchall(), [("ok",)])
        self.assertEqual(db.execute("SELECT id, url, title, has_content FROM bookmarks").fetchall(),
                         [(10, BOOKMARK_URL, title, 1)])
        self.assertEqual(db.execute("SELECT id, url, readableContentHtml FROM bookmark_html").fetchall(),
                         [(10, BOOKMARK_URL, SAVED_HTML)])
        self.assertEqual(db.execute("SELECT id, name FROM tags").fetchall(), [(2, "Reading")])
        self.assertEqual(db.execute("SELECT * FROM bookmark_tag_cross_ref").fetchall(), [(10, 2)])

    def test_hidden_bookmarks_stay_excluded_during_search_and_tag_filtering(self):
        predicate = re.search(r'private const val BOOKMARK_FILTER = """(.*?)"""', BOOKMARKS_DAO, re.S).group(1)
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "library.db"
            create_fixture(path, 16)
            with closing(sqlite3.connect(path)) as db:
                db.execute("INSERT INTO tags VALUES (3, 'Hidden', 0)")
                db.execute("""
                    INSERT INTO bookmarks (id, url, title, excerpt, author, created_at, modified_date,
                        image_url, has_content, normalized_url)
                    VALUES (11, 'https://example.test/hidden', 'Saved hidden', '', '', '', '', '', 1,
                        'https://example.test/hidden')
                """)
                db.executemany("INSERT INTO bookmark_tag_cross_ref VALUES (?, ?)", [(11, 2), (11, 3)])
                params = dict(searchText="Saved", tagIds=2, filterByTags=True, onlyHiddenTag=False,
                              hiddenTagId=3, continueReading=False, selectedTagCount=1, quickFilter=0, articleQuery="")
                derived = " FROM bookmarks " + predicate
                self.assertEqual(db.execute("SELECT id" + derived, params).fetchall(), [(10,)])
                self.assertEqual(db.execute("SELECT count(*)" + derived, params).fetchone(), (1,))
                params["tagIds"] = 3
                self.assertEqual(db.execute("SELECT id" + derived, params).fetchall(), [])
                params["onlyHiddenTag"] = True
                self.assertEqual(db.execute("SELECT id" + derived, params).fetchall(), [(11,)])

    def test_search_combines_all_tags_and_matches_article_notes_and_tag_names(self):
        predicate = re.search(r'private const val BOOKMARK_FILTER = """(.*?)"""', BOOKMARKS_DAO, re.S).group(1)
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "library.db"
            create_fixture(path, 16)
            with closing(sqlite3.connect(path)) as db:
                db.execute("PRAGMA foreign_keys=ON")
                db.execute("INSERT INTO tags VALUES (3, 'Research', 0)")
                db.execute("INSERT INTO bookmark_tag_cross_ref VALUES (10, 3)")
                db.execute("""
                    INSERT INTO bookmark_annotations(bookmarkId, note, createdAt, updatedAt)
                    VALUES (10, 'Temporal patterns', '2025', '2025')
                """)
                sql = "SELECT id FROM bookmarks " + predicate.replace("IN (:tagIds)", "IN (2, 3)")
                params = dict(searchText="", filterByTags=True, onlyHiddenTag=False, hiddenTagId=None,
                              selectedTagCount=2, quickFilter=0, articleQuery="")
                for search, fts in (("download", '"download*"'), ("temporal", ""), ("research", "")):
                    params.update(searchText=search, articleQuery=fts)
                    self.assertEqual(db.execute(sql, params).fetchall(), [(10,)])
                params.update(searchText="", articleQuery="", quickFilter=3)
                self.assertEqual(db.execute(sql, params).fetchall(), [(10,)])
                params.update(quickFilter=4)
                self.assertEqual(db.execute(sql, params).fetchall(), [])
                db.execute("DELETE FROM bookmark_tag_cross_ref WHERE tagId = 3")
                params.update(quickFilter=0)
                self.assertEqual(db.execute(sql, params).fetchall(), [])
                params.update(filterByTags=False, searchText="download", articleQuery='"download*"')
                self.assertEqual(db.execute(sql, params).fetchall(), [(10,)])
                db.execute("UPDATE bookmark_html SET plain_text = 'replacement' WHERE id = 10")
                self.assertEqual(db.execute(sql, params).fetchall(), [])
                params.update(searchText="replacement", articleQuery='"replacement*"')
                self.assertEqual(db.execute(sql, params).fetchall(), [(10,)])
                db.execute("DELETE FROM bookmark_html WHERE id = 10")
                self.assertEqual(db.execute(sql, params).fetchall(), [])

    def test_quick_filters_and_backlog_sorting(self):
        predicate = re.search(r'private const val BOOKMARK_FILTER = """(.*?)"""', BOOKMARKS_DAO, re.S).group(1)
        order = BOOKMARKS_DAO.split('fun getSortedPagingBookmarks', 1)[0].rsplit('@Query', 1)[1]
        order = "".join(re.findall(r'"([^"]+)"', order)[1:])
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "library.db"
            create_fixture(path, 16)
            with closing(sqlite3.connect(path)) as db:
                db.executemany("""
                    INSERT INTO bookmarks (id, url, title, excerpt, author, created_at, modified_date,
                        image_url, has_content, normalized_url, word_count, reading_progress, last_read_at)
                    VALUES (?, ?, 'Bookmark', '', '', '', '', '', 1, ?, ?, ?, ?)
                """, [(11, "https://example.test/11", "https://example.test/11", 600, 0.3, 5),
                      (12, "https://example.test/12", "https://example.test/12", 200, 1, 8)])
                db.execute("UPDATE bookmarks SET has_content = 0 WHERE id = 10")
                sql = "SELECT id FROM bookmarks " + predicate + order
                params = dict(searchText="", tagIds=0, filterByTags=False, onlyHiddenTag=False,
                              hiddenTagId=None, selectedTagCount=0, articleQuery="")
                for sort, status, expected in (
                    (1, 0, [10, 11, 12]), (2, 0, [12, 11, 10]), (3, 0, [12, 11, 10]),
                    (1, 1, [10]), (1, 2, [11, 12]), (1, 4, [11, 12]),
                ):
                    self.assertEqual(
                        db.execute(sql, dict(params, sortOrder=sort, quickFilter=status)).fetchall(),
                        [(bookmark,) for bookmark in expected],
                    )

    def test_bookmark_summary_counts_highlights_and_any_nonblank_note(self):
        columns = re.search(r'private const val PAGE_COLUMNS = """(.*?)"""', BOOKMARKS_DAO, re.S).group(1)
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "library.db"
            create_fixture(path, 16)
            with closing(sqlite3.connect(path)) as db:
                db.executemany("""
                    INSERT INTO bookmark_annotations(bookmarkId, startOffset, note, createdAt, updatedAt)
                    VALUES (10, ?, ?, '2025', '2025')
                """, [(None, "Standalone note"), (0, "Attached note"), (4, None), (6, " \t\n\u00a0")])
                self.assertEqual(
                    db.execute("SELECT noteCount, highlightCount FROM (" + columns + ")").fetchone(),
                    (2, 3),
                )

    def test_feed_and_continue_reading_orders_avoid_temporary_sorts(self):
        columns = re.search(r'private const val PAGE_COLUMNS = """(.*?)"""', BOOKMARKS_DAO, re.S).group(1)
        predicate = re.search(r'private const val BOOKMARK_FILTER = """(.*?)"""', BOOKMARKS_DAO, re.S).group(1)
        in_progress = re.search(r'private const val IN_PROGRESS = "(.*?)"', BOOKMARKS_DAO).group(1)
        normal_order = re.search(r'BOOKMARK_FILTER \+ "( ORDER BY id DESC)"', BOOKMARKS_DAO).group(1)
        continue_order = re.search(r'IN_PROGRESS \+ "( ORDER BY last_read_at DESC, id DESC)"', BOOKMARKS_DAO).group(1)
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "library.db"
            create_fixture(path, 16)
            params = dict(searchText="", tagIds=0, filterByTags=False, onlyHiddenTag=False,
                          hiddenTagId=None, selectedTagCount=0, quickFilter=0, articleQuery="")
            with closing(sqlite3.connect(path)) as db:
                def plan(clause):
                    sql = "EXPLAIN QUERY PLAN " + columns + predicate + clause + " LIMIT 30"
                    return " ".join(row[3] for row in db.execute(sql, params))

                self.assertNotIn("TEMP B-TREE", plan(normal_order))
                continue_plan = plan(in_progress + continue_order)
                self.assertNotIn("TEMP B-TREE", continue_plan)
                self.assertIn("index_bookmarks_has_content_last_read_at_id", continue_plan)

    def test_article_size_backfill_uses_utf8_and_the_total_reads_a_covering_index(self):
        dao = (DATA_MODULE / "src/main/java/com/desarrollodroide/data/local/room/dao/BookmarkHtmlDao.kt").read_text()
        query = re.search(r'@Query\("([^"]+)"\)\s+fun observeArticleBytes', dao).group(1)
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "library.db"
            create_fixture(path, 14)
            with closing(sqlite3.connect(path)) as db:
                html = "<p>Café 🐈</p>"
                db.execute("UPDATE bookmark_html SET readableContentHtml = ? WHERE id = 10", (html,))
                db.commit()
                migrate(db, 15)
                self.assertEqual(db.execute(query).fetchone(), (len(html.encode("utf-8")),))
                plan = db.execute("EXPLAIN QUERY PLAN " + query).fetchall()
                self.assertIn("USING COVERING INDEX index_bookmark_html_html_bytes", plan[0][3])
                db.execute("DELETE FROM bookmark_html WHERE id = 10")
                self.assertEqual(db.execute(query).fetchone(), (0,))

    def test_tag_counts_use_only_the_indexed_tag_links(self):
        dao = (DATA_MODULE / "src/main/java/com/desarrollodroide/data/local/room/dao/TagDao.kt").read_text()
        query = re.search(r'@Query\("""([^"]+)"""\)\s+fun observeTagsWithCounts', dao).group(1)
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "library.db"
            create_fixture(path, 16)
            with closing(sqlite3.connect(path)) as db:
                db.execute("PRAGMA foreign_keys = ON")
                db.execute("INSERT INTO tags VALUES (3, 'empty', 0)")
                self.assertEqual(db.execute(query).fetchall(), [(3, "empty", 0), (2, "Reading", 1)])
                plan = " ".join(row[3] for row in db.execute("EXPLAIN QUERY PLAN " + query))
                self.assertIn("COVERING INDEX index_bookmark_tag_cross_ref_tagId", plan)
                self.assertNotIn("bookmarks", plan)
                db.execute("DELETE FROM bookmarks WHERE id = 10")
                self.assertEqual(db.execute(query).fetchall(), [(3, "empty", 0), (2, "Reading", 0)])

    def test_upgrades_preserve_bookmarks_articles_and_tags(self):
        for version in (7, 8, 9, 10, 11, 12, 13, 14, 15):
            with self.subTest(version=version), tempfile.TemporaryDirectory() as folder:
                path = Path(folder) / "library.db"
                create_fixture(path, version)
                with closing(sqlite3.connect(path)) as db:
                    migrate(db, 16)
                with closing(sqlite3.connect(path)) as db:
                    self.assert_saved_library(db)
                    schema = json.loads(LATEST_SCHEMA.read_text())["database"]
                    self.assertEqual(db.execute("PRAGMA user_version").fetchone(), (schema["version"],))
                    for entity in schema["entities"]:
                        name = entity["tableName"]
                        if name == "article_search":
                            self.assertEqual(db.execute(
                                "SELECT rowid FROM article_search WHERE article_search MATCH 'downloaded'"
                            ).fetchall(), [(10,)])
                            continue
                        columns = {row[1]: (row[2], bool(row[3])) for row in db.execute(f'PRAGMA table_info("{name}")')}
                        self.assertEqual(columns, {
                            field["columnName"]: (field["affinity"], field.get("notNull", False))
                            for field in entity["fields"]
                        })
                    self.assertEqual(
                        db.execute("PRAGMA index_info(index_bookmark_tag_cross_ref_tagId)").fetchall(),
                        [(0, 1, "tagId")],
                    )

    def test_deleting_a_bookmark_cascades_and_normalized_urls_are_indexed(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "library.db"
            create_fixture(path, 16)
            with closing(sqlite3.connect(path)) as db:
                db.execute("PRAGMA foreign_keys=ON")
                self.assertEqual(db.execute("PRAGMA foreign_key_check").fetchall(), [])
                self.assertEqual(db.execute("SELECT id FROM bookmarks WHERE normalized_url = ?", (BOOKMARK_URL,)).fetchall(), [(10,)])
                plan = db.execute("EXPLAIN QUERY PLAN SELECT id FROM bookmarks WHERE normalized_url = ?", (BOOKMARK_URL,)).fetchone()
                self.assertIn("index_bookmarks_normalized_url", plan[-1])
                db.execute("""INSERT INTO bookmark_annotations(bookmarkId, note, createdAt, updatedAt)
                              VALUES (10, 'my note', '2025-01-01 01:02:03', '2025-01-01 01:02:03')""")
                db.execute("DELETE FROM bookmarks WHERE id = 10")
                self.assertEqual(db.execute("SELECT COUNT(*) FROM bookmark_annotations").fetchone(), (0,))
                self.assertEqual(db.execute("SELECT * FROM bookmark_html").fetchall(), [])
                self.assertEqual(db.execute("SELECT * FROM bookmark_tag_cross_ref").fetchall(), [])

    def test_interrupted_replacement_rolls_back_after_process_exit(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "library.db"
            create_fixture(path, 16)
            program = f"""
import os
import sqlite3
import sys
db = sqlite3.connect(sys.argv[1])
db.execute('BEGIN IMMEDIATE')
for statement in {REPLACE_LIBRARY!r}:
    db.execute(statement)
os._exit(47)
"""
            child = subprocess.run([sys.executable, "-c", program, str(path)], timeout=15)
            self.assertEqual(child.returncode, 47)
            with closing(sqlite3.connect(path)) as db:
                self.assert_saved_library(db)

    def test_committed_edit_survives_abrupt_exit(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "library.db"
            create_fixture(path, 16)
            program = """
import os
import sqlite3
import sys
db = sqlite3.connect(sys.argv[1])
db.execute("UPDATE bookmarks SET title = 'Committed edit' WHERE id = 10")
db.commit()
os._exit(48)
"""
            child = subprocess.run([sys.executable, "-c", program, str(path)], timeout=15)
            self.assertEqual(child.returncode, 48)
            with closing(sqlite3.connect(path)) as db:
                self.assert_saved_library(db, title="Committed edit")

    def test_interrupted_refresh_cannot_overwrite_saved_article_with_a_stale_request(self):
        mark_saved = re.search(r'@Query\("([^"]+)"\)\s*suspend fun markArticleSaved', BOOKMARKS_DAO).group(1)
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "library.db"
            create_fixture(path, 16)
            with closing(sqlite3.connect(path)) as db:
                db.execute("UPDATE bookmarks SET articleRequestKey = 'superseded' WHERE id = 10")
                db.commit()
                db.execute("UPDATE bookmarks SET articleRequestKey = 'latest' WHERE id = 10")
                db.commit()
            with closing(sqlite3.connect(path)) as db:
                changed = db.execute(mark_saved, {"id": 10, "key": "superseded", "wordCount": 6}).rowcount
                self.assertEqual(changed, 0)
                self.assert_saved_library(db)
                changed = db.execute(mark_saved, {"id": 10, "key": "latest", "wordCount": 6}).rowcount
                self.assertEqual(changed, 1)


if __name__ == "__main__":
    unittest.main()
