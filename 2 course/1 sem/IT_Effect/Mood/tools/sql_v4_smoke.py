#!/usr/bin/env python3
"""Host SQLite behavior smoke checks. Not proof of Android SQLCipher/Room integration."""
import sqlite3
import pathlib
import re
ROOT = pathlib.Path(__file__).resolve().parents[1]
code = (ROOT/'app/src/main/java/ru/moodatlas/data/DiaryDatabase.kt').read_text()
assert 'MIGRATION_3_4' in code
migration = re.search(r'val MIGRATION_3_4 =.*?db\.execSQL\("""(.*?)"""\)', code, re.S).group(1)
db = sqlite3.connect(':memory:')
db.executescript('''
CREATE TABLE entries (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, day TEXT NOT NULL,
  text TEXT NOT NULL, tone INTEGER NOT NULL, createdAt INTEGER NOT NULL, tags TEXT NOT NULL DEFAULT '', photoFile TEXT);
CREATE TABLE saved_tags (name TEXT NOT NULL PRIMARY KEY, emoji TEXT NOT NULL);
INSERT INTO entries(day,text,tone,createdAt,tags) VALUES
('2026-10-20','запись A',1,1,'семья,спорт'),
('2026-10-20','запись B',-1,2,'семья'),
('2026-10-21','запись C',0,3,'спорт');
INSERT INTO saved_tags VALUES('семья','❤️'),('спорт','🏃');
''')
before = db.execute('SELECT id,day,text,tone,tags FROM entries ORDER BY id').fetchall()
db.execute(migration)
assert db.execute('SELECT * FROM drafts').fetchall() == []
assert db.execute('SELECT id,day,text,tone,tags FROM entries ORDER BY id').fetchall() == before
print('PASS v3->v4 adds draft without erasing entries/tags')
db.execute('INSERT INTO drafts(id,entryId,day,text,tone,tags,originalPhoto,stagedPhoto,removePhoto,manualTone,updatedAt) VALUES (1,0,?,?,?,?,NULL,NULL,0,0,5)',('2026-10-21','черновик',0,'семья'))
assert db.execute('SELECT text FROM drafts WHERE id=1').fetchone()[0] == 'черновик'
print('PASS private draft columns allow saved text and state')
weekday_sql = re.search(r'@Query\("""(SELECT CAST\(strftime\(\'%w\'.*?)"""\)',code,re.S).group(1)
weekday_rows = db.execute(weekday_sql,{'start':'2026-10-01','end':'2026-10-31'}).fetchall()
assert sum(row[1] for row in weekday_rows)==3
assert sum(row[2] for row in weekday_rows)==1
print('PASS weekday SQL groups three entries')
tag_sql = re.search(r'@Query\("""(SELECT st\.name.*?LIMIT 8)"""\)',code,re.S).group(1)
rows = db.execute(tag_sql,{'start':'2026-10-01','end':'2026-10-31'}).fetchall()
bytag = {row[0]:row for row in rows}
assert bytag['семья'][2:]==(2,1,0,1)
assert bytag['спорт'][2:]==(2,1,1,0)
print('PASS SQL tag statistics and tone distribution')
# model rename transaction updates both linked entries without touching text
for id,tags in db.execute("SELECT id,tags FROM entries WHERE instr(','||tags||',',',семья,')>0").fetchall():
    mapped = ['близкие' if x=='семья' else x for x in tags.split(',')]
    db.execute('UPDATE entries SET tags=? WHERE id=?',(','.join(mapped),id))
db.execute("DELETE FROM saved_tags WHERE name='семья'")
db.execute("INSERT INTO saved_tags VALUES('близкие','❤️')")
assert db.execute('SELECT text FROM entries ORDER BY id').fetchall()==[(x[2],) for x in before]
assert db.execute("SELECT COUNT(*) FROM entries WHERE instr(','||tags||',',',близкие,')>0").fetchone()[0]==2
print('PASS tag rename preserves text and updates linked records')
print('5/5 host SQLite v4 smoke checks passed (unencrypted host SQLite)')
