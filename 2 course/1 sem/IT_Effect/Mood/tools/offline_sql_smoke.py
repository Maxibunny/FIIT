#!/usr/bin/env python3
"""Test SQLite query logic and a v1->v2 migration on host Python (NOT Room instrumentation)."""
import sqlite3
from datetime import date, timedelta

conn = sqlite3.connect(':memory:')
conn.executescript('''
CREATE TABLE entries (
 id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
 day TEXT NOT NULL, text TEXT NOT NULL, tone INTEGER NOT NULL, createdAt INTEGER NOT NULL
);
INSERT INTO entries(day,text,tone,createdAt) VALUES ('2026-10-20','Моя запись',1,42);
ALTER TABLE entries ADD COLUMN tags TEXT NOT NULL DEFAULT '';
ALTER TABLE entries ADD COLUMN photoFile TEXT;
''')
cols = {row[1] for row in conn.execute('PRAGMA table_info(entries)')}
assert {'tags','photoFile'}.issubset(cols)
assert conn.execute('SELECT text,tags,photoFile FROM entries WHERE id=1').fetchone() == ('Моя запись','',None)
print('PASS v1->v2 SQL migration keeps the original row')
conn.executescript('''CREATE TABLE saved_tags (
 name TEXT NOT NULL, emoji TEXT NOT NULL, PRIMARY KEY(name));''')
conn.execute('INSERT INTO saved_tags(name,emoji) VALUES (?,?)',('work','💼'))
assert conn.execute('SELECT emoji FROM saved_tags WHERE name=?',('work',)).fetchone()[0]=='💼'
assert conn.execute('SELECT text FROM entries WHERE id=1').fetchone()[0]=='Моя запись'
print('PASS v2->v3 tag migration keeps entries and emoji labels')
base = date(2026, 9, 1)
conn.executemany('INSERT INTO entries(day,text,tone,createdAt,tags) VALUES (?,?,?,?,?)',
                 [((base+timedelta(days=i%30)).isoformat(), f'Демонстрационная запись #{i}', (i%3)-1, i, 'benchmark')
                  for i in range(1000)])
count = conn.execute('SELECT COUNT(*) FROM entries').fetchone()[0]
assert count == 1001
print('PASS 1000 benchmark entries inserted without dropping personal entry')
rows = conn.execute('''SELECT day,AVG(CAST(tone AS REAL)) AS score,COUNT(*) AS count
FROM entries WHERE day BETWEEN ? AND ? GROUP BY day ORDER BY day''',
('2026-09-01','2026-09-30')).fetchall()
assert len(rows) == 30 and sum(r[2] for r in rows) == 1000
print('PASS SQL aggregates 1000 entries into 30 daily rows')
removed = conn.execute("DELETE FROM entries WHERE tags = 'benchmark' AND text LIKE 'Демонстрационная запись #%' ").rowcount
assert removed == 1000
assert conn.execute('SELECT text FROM entries').fetchone()[0] == 'Моя запись'
print('PASS cleanup removes benchmark records but retains personal row')
# Calendar detail: multiple records for a day, update by ID, never change a sibling.
day = '2026-10-21'
one = conn.execute('INSERT INTO entries(day,text,tone,createdAt) VALUES (?,?,?,?)',
                   (day, 'Утро', 1, 100)).lastrowid
two = conn.execute('INSERT INTO entries(day,text,tone,createdAt) VALUES (?,?,?,?)',
                   (day, 'Evening', -1, 200)).lastrowid
assert one != two
assert conn.execute('SELECT COUNT(*) FROM entries WHERE day=?', (day,)).fetchone()[0] == 2
conn.execute('UPDATE entries SET text=?, tone=? WHERE id=?', ('Новое утро', 0, one))
assert conn.execute('SELECT text FROM entries WHERE id=?', (two,)).fetchone()[0] == 'Evening'
assert conn.execute('SELECT text FROM entries WHERE id=?', (one,)).fetchone()[0] == 'Новое утро'
print('PASS two entries on same date remain separate after editing one')
monthly = conn.execute('SELECT COUNT(*) AS entriesCount, COUNT(DISTINCT day) AS activeDays, COALESCE(AVG(CAST(tone AS REAL)),0.0) AS averageTone FROM entries WHERE day BETWEEN ? AND ?', ('2026-10-01','2026-10-31')).fetchone()
assert monthly[0] == 3 and monthly[1] == 2
print('PASS month insights count SQL rows and unique active days correctly')
print('7/7 host SQLite smoke checks passed (not an Android migration test)')
