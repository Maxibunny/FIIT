"""Desktop sanity/stress test for the bundled AR marker.

This script is NOT used by the Android app. It is included so the laboratory can be
verified independently: we distort MARKER_TO_PRINT.png, run the same ORB + BFMatcher +
Lowe + RANSAC idea as ImageTracker.kt, and compare recovered corners with known corners.

Requirements: Python 3, opencv-python, numpy.
Run from anywhere: python tools/test_marker.py
"""

from pathlib import Path
import cv2
import numpy as np

ROOT = Path(__file__).resolve().parents[1]
MARKER_PATH = ROOT / "MARKER_TO_PRINT.png"

marker = cv2.imread(str(MARKER_PATH), cv2.IMREAD_GRAYSCALE)
if marker is None:
    raise SystemExit(f"Cannot read {MARKER_PATH}")

h, w = marker.shape
src = np.float32([
    [0, 0],
    [w - 1, 0],
    [w - 1, h - 1],
    [0, h - 1],
])

# Несколько геометрий: обычный наклон, сильная перспектива, маленькая метка и т.д.
CASES = {
    "normal_perspective": np.float32([[70, 70], [500, 105], [475, 520], [95, 545]]),
    "right_tilt":        np.float32([[155, 70], [505, 160], [470, 520], [120, 445]]),
    "left_tilt":         np.float32([[80, 155], [455, 75], [520, 455], [145, 535]]),
    "small_marker":      np.float32([[145, 145], [365, 155], [355, 370], [150, 365]]),
    "strong_perspective":np.float32([[205, 75], [455, 155], [505, 500], [95, 435]]),
}

orb = cv2.ORB_create(900, 1.2, 8, 31, 0, 2, cv2.ORB_HARRIS_SCORE, 31, 12)
kp_marker, des_marker = orb.detectAndCompute(marker, None)
if des_marker is None:
    raise SystemExit("Marker has no ORB descriptors")

matcher = cv2.BFMatcher(cv2.NORM_HAMMING)
print(f"Template keypoints: {len(kp_marker)}")
print("-" * 72)

all_ok = True
for name, dst in CASES.items():
    homography = cv2.getPerspectiveTransform(src, dst)
    frame = cv2.warpPerspective(marker, homography, (600, 600), borderValue=185)

    # Небольшое размытие имитирует автофокус/экран монитора.
    frame = cv2.GaussianBlur(frame, (3, 3), 0.7)

    kp_frame, des_frame = orb.detectAndCompute(frame, None)
    if des_frame is None:
        print(f"{name:20s} FAIL: no frame descriptors")
        all_ok = False
        continue

    knn = matcher.knnMatch(des_marker, des_frame, k=2)
    good = [m for m, n in knn if m.distance < 0.75 * n.distance]

    if len(good) < 4:
        print(f"{name:20s} FAIL: only {len(good)} good matches")
        all_ok = False
        continue

    p1 = np.float32([kp_marker[m.queryIdx].pt for m in good])
    p2 = np.float32([kp_frame[m.trainIdx].pt for m in good])
    estimated_h, mask = cv2.findHomography(p1, p2, cv2.RANSAC, 4.0)

    if estimated_h is None:
        print(f"{name:20s} FAIL: homography not recovered")
        all_ok = False
        continue

    corners = cv2.perspectiveTransform(src.reshape(-1, 1, 2), estimated_h).reshape(-1, 2)
    mean_error = float(np.linalg.norm(corners - dst, axis=1).mean())
    inliers = int(mask.sum()) if mask is not None else 0
    ratio = inliers / max(len(good), 1)

    # Те же базовые пороги, что и в Android-проекте, плюс разумная ошибка углов.
    ok = len(good) >= 12 and inliers >= 8 and ratio >= 0.38 and mean_error < 8.0
    all_ok &= ok

    print(
        f"{name:20s} {'OK' if ok else 'FAIL'} | "
        f"frame kp={len(kp_frame):3d} | good={len(good):3d} | "
        f"inliers={inliers:3d} ({ratio:.2f}) | corner err={mean_error:.2f}px"
    )

print("-" * 72)
if not all_ok:
    raise SystemExit("Marker stress test FAILED")
print("All marker stress tests passed")
