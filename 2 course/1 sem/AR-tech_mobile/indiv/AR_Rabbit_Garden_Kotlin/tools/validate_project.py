#!/usr/bin/env python3
"""Локальная статическая проверка проекта без Android SDK и без сетевого доступа."""
from pathlib import Path
import hashlib
import shutil
import subprocess
import xml.etree.ElementTree as ET
import sys
import re

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT/'app/src/main'
JAVA = APP/'java/com/example/arrabbitgarden'

def check_obj(name):
    path=APP/'assets'/name
    vertices=[];faces=0
    with path.open('r', encoding='utf-8-sig') as fh:
        for line in fh:
            if line.startswith('v '):
                p=line.split()
                assert len(p) >= 4, (name,'invalid vertex')
                vertices.append(tuple(map(float,p[1:4])))
            elif line.startswith('f '):
                ids=[int(s.split('/')[0]) for s in line.split()[1:]]
                assert len(ids)>=3 and all(1<=i<=len(vertices) for i in ids), (name,'invalid face')
                faces+=len(ids)-2
    assert vertices and faces>10, name
    dims=tuple(round(max(v[i] for v in vertices)-min(v[i] for v in vertices),5)
               for i in range(3))
    print('OBJ:',name,len(vertices),'вершин,',faces,'треугольников; bounding box',dims)
    assert all(v>0 for v in dims), name

for item in APP.rglob('*.xml'):
    ET.parse(item)
print('XML: все ресурсы и AndroidManifest синтаксически корректны')
check_obj('geo_bunny.obj')
check_obj('grass.obj')
expected='c93e4a6fc6423194ff8b24de372d0a0632264290302a11d391f832313a0d55ef'
assert hashlib.sha256((APP/'assets/geo_bunny.obj').read_bytes()).hexdigest()==expected
print('Кролик: SHA-256 исходной модели ЛР6 совпал')

required=['ui/MainActivity.kt','ui/ArActivity.kt','ui/SettingsActivity.kt','ui/HistoryActivity.kt',
'core/GardenEngine.kt','core/PlaneGeometry.kt','core/CameraProjection.kt',
'graphics/GeoGlRenderer.kt','graphics/GeoGlSurfaceView.kt','graphics/GeoObjMesh.kt',
'graphics/PlaneOverlayView.kt','graphics/GardenHudView.kt','tracking/OptionalPlaneTracker.kt',
'data/GardenStorage.kt','data/PhotoRepository.kt','geo/OptionalGeoRecorder.kt',
'core/GardenGrid.kt','core/PlacementMode.kt','ui/PhotosActivity.kt','ui/RabbitsActivity.kt']
assert all((JAVA/name).is_file() for name in required)
assert 'com.google.ar:core' not in (ROOT/'app/build.gradle.kts').read_text()
print('Структура: Kotlin-файлы, ресурсы, Huawei/OpenCV без ARCore')

# Проверяем, что все binding-идентификаторы существуют в нужной XML-разметке.
views = {
    'ui/MainActivity.kt': 'activity_main.xml',
    'ui/ArActivity.kt': 'activity_ar.xml',
    'ui/SettingsActivity.kt': 'activity_settings.xml',
    'ui/HistoryActivity.kt': 'activity_history.xml',
    'ui/PhotosActivity.kt': 'activity_photos.xml',
    'ui/RabbitsActivity.kt': 'activity_rabbits.xml',
    'ui/HelpActivity.kt': 'activity_help.xml',
}
for kt, xml in views.items():
    xml_text = (APP/'res/layout'/xml).read_text(encoding='utf-8')
    ids = set(re.findall(r'@\+id/(\w+)', xml_text))
    kotlin_text = (JAVA/kt).read_text(encoding='utf-8')
    used = set(re.findall(r'\bbinding\.(\w+)', kotlin_text)) - {'root','isInitialized'}
    assert used <= ids, f'{kt}: XML missing {used-ids}'
print('ViewBinding: все 7 экранов и использованные ID совпадают с XML')

manifest = (APP/'AndroidManifest.xml').read_text(encoding='utf-8')
for kt in views:
    class_name = kt.removeprefix('ui/').removesuffix('.kt')
    assert f'android:name=".ui.{class_name}"' in manifest, class_name
print('Manifest: все Activity зарегистрированы')


kotlin=shutil.which('kotlinc')
if kotlin:
    sources=[JAVA/'core'/n for n in ('CameraProjection.kt','GardenGrid.kt','PlaneGeometry.kt','GardenEngine.kt','GardenRenderScene.kt','PlacementMode.kt')]
    out=ROOT/'tests/.garden_test.jar'
    try:
        subprocess.run([kotlin,*map(str,sources),str(ROOT/'tests/GardenEngineTest.kt'),
                        '-include-runtime','-d',str(out)],check=True,timeout=90)
        subprocess.run(['java','-jar',str(out)],check=True,timeout=20)
    finally:
        out.unlink(missing_ok=True)
else:
    print('Kotlin CLI не найден — JVM-тест пропущен')
print('PASS. Это НЕ является сборкой Android APK или тестом на телефоне.')
