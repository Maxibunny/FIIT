#!/usr/bin/env python3
"""Checks LAB6 wiring and regressions without an Android SDK or a phone."""
from pathlib import Path
import runpy
import re
import xml.etree.ElementTree as ET
root = Path(__file__).resolve().parent.parent
runpy.run_path(str(root/'tools/validate_lab5_v16.py'),run_name='__main__')
source=root/'app/src/main/java/com/example/arlocationanchors'
get=lambda name:(source/name).read_text(encoding='utf-8')
layout=(root/'app/src/main/res/layout/activity_main.xml').read_text(encoding='utf-8')
ids=set(re.findall(r'@\+id/([A-Za-z0-9_]+)',layout))
for name in ('lab6SearchPanel','lab6SearchProgress','lab6SearchText','lab6FoundPanel',
             'lab6FoundName','lab6OpenButton','lab6EditButton','lab6NextButton'):
    assert name in ids,name
math=get('ArEdgeGuide.kt')
for key in ('point?.within(0.03)', 'atan2(camera.right, camera.forward)',
            'point.xFraction - 0.5', 'point.yFraction - 0.5', 'Math.toDegrees(atan2(dy, dx))',
            'ambiguous = true'):
    assert key in math,key
planner=get('GeoScenePlanner.kt')
assert 'offscreen: List<GeoSceneMarker>' in planner
assert 'offscreen = outside' in planner
hud=get('GeoArOverlayView.kt')
for key in ('drawEdgeArrow(canvas, marker, dir)', 'drawImageFrame(canvas, observation, color)',
            'PlaneViewMapping.imageToView', 'acquiredAt.keys.retainAll(visibleIds)',
            'if (now - acquired < frameTimeMs)'):
    assert key in hud,key
main=get('MainActivity.kt')
for key in ('updateLab6Ui(hudScene, location)', 'binding.lab6SearchPanel.visibility = View.GONE',
            'binding.lab6FoundPanel.visibility', 'headingAccuracy == SensorManager.SENSOR_STATUS_UNRELIABLE',
            'binding.lab6EditButton.setOnClickListener', 'detectedImages[id] = observation'):
    assert key in main,key
arcore=get('ArCorePlaneRenderer.kt')
for key in ('projectTrackedAnchors()', 'Matrix.multiplyMV(camera, 0, cameraView',
            'Matrix.multiplyMV(clip, 0, projection', 'onFrameGuides(projectTrackedAnchors())'):
    assert key in arcore,key
native=get('ArCorePlaneActivity.kt')
for key in ('updateNativeLab6(guides)', 'lab6Overlay.setScene(GeoScene', 'editNativePoi(id: Long)',
            'lab6Search.visibility', 'lab6Found.visibility'):
    assert key in native,key
assert (root/'tools/Lab6DirectionTest.kt').is_file()
assert (root/'docs/LAB6_UI_CHECKLIST.md').is_file()
for f in (root/'app/src/main/res').rglob('*.xml'):ET.parse(f)
print('PASS: LAB6 UI IDs, real camera-space direction math, hiding rules, tracking image frames, ARCore projection, edit actions')
print('LIMITATION: Static checks DO NOT replace Android assembleDebug or on-device AR tests.')
