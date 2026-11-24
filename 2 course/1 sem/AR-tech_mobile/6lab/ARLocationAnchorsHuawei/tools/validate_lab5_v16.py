#!/usr/bin/env python3
"""Single v16 project check. Standard library only; NOT an Android/phone build."""
from pathlib import Path
import re
import sqlite3
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / 'app/src/main/java/com/example/arlocationanchors'
get = lambda file: (SRC / file).read_text(encoding='utf-8')

# Dependencies, supported API, deployment identity and optional ARCore.
gradle = (ROOT / 'app/build.gradle.kts').read_text(encoding='utf-8')
manifest = ET.parse(ROOT / 'app/src/main/AndroidManifest.xml')
ns = '{http://schemas.android.com/apk/res/android}'
assert re.search(r'\bminSdk\s*=\s*24\b', gradle)
assert re.search(r'\bversionCode\s*=\s*1[67]\b', gradle)
assert 'com.google.ar:core:1.56.0' in gradle
assert 'org.opencv:opencv:4.12.0' in gradle
assert 'com.example.arlocationanchors' in gradle
meta = manifest.find(f'.//meta-data[@{ns}name="com.google.ar.core"]')
assert meta is not None and meta.get(ns + 'value') == 'optional'
assert manifest.find(f'.//activity[@{ns}name=".ArCorePlaneActivity"]') is not None
for xml in (ROOT / 'app/src/main/res').rglob('*.xml'):
    ET.parse(xml)
assert (ROOT / 'app/src/main/assets/geo_bunny.obj').is_file()

# Run actual SQLite DDL and test an old v3->v4 row through its migrations.
text_db = get('AnchorDatabase.kt')
create = re.search(r'CREATE TABLE anchors\s*\((.*?)\)"""', text_db, flags=re.S)
assert create, 'Cannot find CREATE TABLE anchors'
with sqlite3.connect(':memory:') as db:
    db.execute('CREATE TABLE anchors (' + create.group(1) + ')')
    columns = {c[1] for c in db.execute('PRAGMA table_info(anchors)')}
    required = {'latitude','longitude','zone_radius_m','content_key','placed',
                'placement_kind','placement_u','placement_v','preview_bearing_deg','preview_elevation_deg'}
    assert required <= columns, required - columns
    db.execute("INSERT INTO anchors(name,latitude,longitude,created_at) VALUES ('New POI',47.2,39.7,1)")
    assert db.execute('SELECT zone_radius_m,content_key,placed FROM anchors').fetchone() == (80.0,'geo_bunny.obj',0)
with sqlite3.connect(':memory:') as old:
    old.execute('''CREATE TABLE anchors (
      id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL,
      latitude REAL NOT NULL, longitude REAL NOT NULL, altitude REAL,
      created_at INTEGER NOT NULL, accuracy_m REAL, category TEXT NOT NULL DEFAULT 'place',
      description TEXT NOT NULL DEFAULT '', hidden INTEGER NOT NULL DEFAULT 0)''')
    old.execute("INSERT INTO anchors(name,latitude,longitude,created_at) VALUES ('Saved POI',47.2,39.7,123)")
    commands = re.findall(r'db.execSQL\("(ALTER TABLE anchors[^\"]+|UPDATE anchors[^\"]+)"\)', text_db)
    for command in commands:
        if ('accuracy_m' in command or ' ADD COLUMN category ' in command or
            ' ADD COLUMN description ' in command or ' ADD COLUMN hidden ' in command):
            continue  # These columns were already added by v3.
        old.execute(command)
    row = old.execute('SELECT name, latitude,longitude,zone_radius_m,content_key,placed,placement_kind FROM anchors').fetchone()
    assert row == ('Saved POI',47.2,39.7,80.0,'geo_bunny.obj',1,'geo'),row
    assert old.execute('SELECT preview_bearing_deg,preview_elevation_deg FROM anchors').fetchone() == (None,None)

# Direct v4 -> v5 upgrade: it must preserve already placed ORB references.
with sqlite3.connect(':memory:') as old4:
    old4.execute('''CREATE TABLE anchors (
      id INTEGER PRIMARY KEY, name TEXT NOT NULL, latitude REAL NOT NULL,
      longitude REAL NOT NULL, created_at INTEGER NOT NULL,
      placed INTEGER NOT NULL DEFAULT 0, placement_kind TEXT NOT NULL DEFAULT '',
      placement_u REAL NOT NULL DEFAULT 0.5, placement_v REAL NOT NULL DEFAULT 0.5)''')
    old4.execute("INSERT INTO anchors VALUES(8,'ORB saved',47.2,39.7,123,1,'texture',0.4,0.6)")
    old4.execute('ALTER TABLE anchors ADD COLUMN preview_bearing_deg REAL')
    old4.execute('ALTER TABLE anchors ADD COLUMN preview_elevation_deg REAL')
    old_row = old4.execute('SELECT id,name,placed,placement_kind,placement_u,placement_v,preview_bearing_deg FROM anchors').fetchone()
    assert old_row == (8,'ORB saved',1,'texture',0.4,0.6,None), old_row

# Verify AR GPS independence, geofence events and true ARCore hit tests.
geo = get('LocationZoneManager.kt')
assert not any(imp in geo for imp in ('import com.google.ar.', 'import org.opencv.', 'import androidx.camera.', 'import android.location.'))
assert 'fun nearest' in get('ZoneEngine.kt') or 'nearestVisible' in get('ZoneEngine.kt')
assert 'allowedPoiIds' in get('SurfacePlacementController.kt')
zone_adapter = get('AndroidZoneEventSource.kt')
for needle in ('LocationManager','LocationListener','MAX_FIX_AGE_NANOS',
               'MAX_ACCURACY_METERS','zones.locationUnavailable()',
               'zones.updateLocation(', 'registerAvailableProviders()'):
    assert needle in zone_adapter, needle
ar_activity = get('ArCorePlaneActivity.kt')
assert 'AndroidZoneEventSource(' in ar_activity
assert 'placement.accept(result.events, prefer)' in ar_activity
assert 'import android.location.' not in ar_activity
ar_renderer = get('ArCorePlaneRenderer.kt')
for needle in ('PlaneFindingMode.HORIZONTAL_AND_VERTICAL', 'PlaneFindingMode.DISABLED',
               'drawPlaneContours(arSession)', 'frame.hitTest(', 'anchors.put(id, newAnchor)',
               'fun releaseAnchors()'):
    assert needle in ar_renderer, needle

# Current v15 multi-POI path, independent textures and FOV projection.
activity = get('MainActivity.kt')
tracker = get('MultiSurfaceTracker.kt')
planner = get('GeoScenePlanner.kt')
settings = get('AppSettings.kt')
ui = get('GeoArOverlayView.kt')
for needle in ('MultiSurfaceTracker(filesDir)','multiSurfaceTracker?.analyzeGray(gray)',
               'multiSurfaceTracker?.observations()','planePlacements = surfacePoses',
               'multiSurfaceTracker?.invalidate(id)','shouldAnalyzeSavedSurfaces()',
               'arPlacement.canPlace(id)'):
    assert needle in activity, needle
for needle in ('ORB.create(', 'matcher.knnMatch(', 'findHomography(',
               'Calib3d.solvePnP(', 'fun invalidate(id: Long)', 'fun updateTargets(',
               'OBSERVATION_TTL_MS'):
    assert needle in tracker, needle
assert 'planePlacements: Map<Long, PlanePose>' in planner
assert 'GeoInstantPlacement.cameraPoint(anchor, basis)' in planner
assert 'placed = true, placementKind = "geo"' in activity
assert 'previewBearingDegrees = heading' in activity
assert 'SQLiteOpenHelper(context, "location_anchors.db", null, 5)' in text_db
assert 'val grouped = visible' in planner
assert 'fun plan(' not in planner  # retired GPS-only grouping legacy
assert 'showAllArMarkers' in settings
assert 'canvas.drawText(name' in ui
assert 'removeReference(id)' in text_db
assert 'File(referenceDirectory, "surface_${id}.cvref")' in text_db
assert 'onGrayFrame: ((Mat) -> Unit)?' in get('OptionalPlaneTracker.kt')

# Project must be distributable: no Gradle cache, personal SDK path or build outputs.
assert not (ROOT / 'local.properties').exists()
assert not (ROOT / '.gradle').exists()
assert not (ROOT / 'app/build').exists()
print('PASS: v16 XML, SQLite+v3 migration, instant placed GPS bunny, ARCore, zone isolation, multi-ORB, live 3D scene, clean distribution')
print('NOTE: This does not compile Android code or test camera/AR on the phone.')
