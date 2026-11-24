# HUAWEI P Smart 2021 — AR face tutorials v4

This is a Huawei-specific rewrite of the original `sfedu-arfaces` laboratory.

## Why v4 exists

The previous v3 used Scene Kit `FaceView` and generated GLB assets. The camera
worked, but several generated effects were not visible on the P Smart 2021.
The quiz text worked because it was a normal Android UI overlay.

v4 removes those generated GLB effects entirely.

The four tutorials now use the documented HUAWEI ML Kit face detector and its
facial contour points. The camera is opened by `LensEngine`, and a custom
`FaceOverlayView` draws effects directly over the detected face.

## Original -> Huawei mapping

- Makeup: ARCore face mesh texture -> ML Kit eye/lip contours + tracked makeup drawing.
- Glasses: ARCore face region 3D model -> glasses calculated from left/right eye contours.
- Quiz: ARCore forehead ViewRenderable -> tracked card positioned above the ML Kit face box.
- Face Landmarks: ARCore mesh vertex indices -> Huawei eye/eyebrow/nose/lip/face contour points,
  with the original `star_eye.png` and `mustache.png` resources retained.

## Runtime dependencies

No Google ARCore and no Google Play Services for AR.

HUAWEI ML Kit dependencies:
- `com.huawei.hms:ml-computer-vision-face:2.0.5.300`
- `com.huawei.hms:ml-computer-vision-face-shape-point-model:2.0.5.300`

Keep HMS Core installed/up-to-date on the Huawei phone.

## Build

Use:
- Gradle Wrapper 8.5
- Android Gradle Plugin 8.2.2
- JDK 17

Then run:

```
.\gradlew.bat clean assembleDebug
```

After `BUILD SUCCESSFUL`, select the Huawei P Smart 2021 in Android Studio and
run the `app` configuration.
