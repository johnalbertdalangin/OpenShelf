from pathlib import Path
import sqlite3
import re
import unittest

ROOT = Path(__file__).resolve().parents[1]
SCHEMA = (ROOT / "schema/openshelf.sql").read_text()
BACKEND = next(ROOT.rglob("OpenShelfBackend.kt")).read_text()
DAO = next(ROOT.rglob("LibraryDatabase.kt")).read_text()

class StorageTests(unittest.TestCase):
    def setUp(self):
        self.db = sqlite3.connect(":memory:")
        self.db.executescript(SCHEMA)
        self.addCleanup(self.db.close)

    def test_collection_relationships(self):
        self.db.execute("insert into collections(id,name) values(1,'Class')")
        self.db.execute("insert into collection_items(collectionId,source,editionId) values(1,'archive','a')")
        with self.assertRaises(sqlite3.IntegrityError):
            self.db.execute("insert into collection_items(collectionId,source,editionId) values(1,'archive','a')")
        self.db.execute("delete from collections where id=1")
        self.assertEqual(self.db.execute("select count(*) from collection_items").fetchone(),(0,))
        with self.assertRaises(sqlite3.IntegrityError):
            self.db.execute("insert into collection_items(collectionId,source,editionId) values(1,'archive','a')")

    def test_migration_keeps_marks(self):
        self.db.executescript("alter table collection_items drop column format; drop table offers; drop index index_bookmarks_bookKey_locator; alter table collections drop column description;")
        self.db.executemany("insert into bookmarks(bookKey,locator,label) values(?,?,?)",
                            [('a','4','Page 5'),('a','4','Page 5'),('b','4','Page 5')])
        for statement in re.findall(r'db.execSQL\("([^"]+)"\)',BACKEND):
            self.db.execute(statement)
        self.assertEqual(self.db.execute("select count(*) from bookmarks").fetchone(),(2,))
        with self.assertRaises(sqlite3.IntegrityError):
            self.db.execute("insert into bookmarks(bookKey,locator,label) values('a','4','Page 5')")

    def test_cache_eviction(self):
        self.db.executemany("insert into search_cache values(?,?,?)",[(str(i),'[]',i) for i in range(40)])
        self.db.execute(re.search(r'@Query\("(DELETE FROM search_cache[^"]+)"',DAO)[1])
        self.assertEqual(self.db.execute("select count(*),min(savedAt) from search_cache").fetchone(),(30,10))

    def test_dao_statements_compile(self):
        for sql in re.findall(r'@Query\("([^"]+)"\)',DAO):
            params = {k:1 for k in re.findall(r':(\w+)',sql)}
            self.db.execute('EXPLAIN '+sql,params)

if __name__ == '__main__': unittest.main(verbosity=2)
