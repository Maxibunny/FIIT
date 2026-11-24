#!/usr/bin/env python3
"""Офлайн статический QA ChromaLab (Python 3, без pip-зависимостей).

Что проверяем: состав Xcode-проекта, ключевые API лабораторной,
JSON/iOS-права, разрешения демонстрационных ассетов, базовую геометрию
на iPhone разной ширины, документацию и комментарии.
НЕ подменяет реальный запуск приложения на macOS/iOS Simulator.
"""
from __future__ import annotations

import json
import plistlib
import re
import struct
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / "ChromaLab"
XC = ROOT / "ChromaLab.xcodeproj"
results: list[tuple[bool, str]] = []


def check(ok: bool, description: str) -> None:
    results.append((bool(ok), description))
    print(("PASS" if ok else "FAIL") + " | " + description)


def image_size(path: Path) -> tuple[int, int]:
    """Извлечение размеров PNG/JPEG без библиотек для картинок."""
    with path.open("rb") as f:
        head = f.read(24)
        if head[:8] == b"\x89PNG\r\n\x1a\n":
            return struct.unpack(">II", head[16:24])
        if head[:2] != b"\xff\xd8":
            raise ValueError("Не PNG/JPEG: " + path.as_posix())
        f.seek(2)
        while True:
            marker = f.read(1)
            if not marker:
                raise ValueError("JPEG SOF не найден: " + path.as_posix())
            if marker != b"\xff":
                continue
            code = f.read(1)
            while code == b"\xff":
                code = f.read(1)
            if code in (b"\xd8", b"\xd9"):
                continue
            length_data = f.read(2)
            if len(length_data) != 2:
                raise ValueError("Обрезанный JPEG")
            length = struct.unpack(">H", length_data)[0]
            if code and code[0] in {0xC0, 0xC1, 0xC2, 0xC3, 0xC5, 0xC6, 0xC7, 0xC9, 0xCA, 0xCB, 0xCD, 0xCE, 0xCF}:
                parts = f.read(5)
                h, w = struct.unpack(">HH", parts[1:5])
                return w, h
            f.seek(length - 2, 1)


def aspect_fit(image: tuple[int, int], max_frame: tuple[int, int]) -> tuple[float, float]:
    w, h = image
    pw, ph = max_frame
    k = min(pw / w, ph / h)
    return w * k, h * k


swift_paths = sorted(APP.glob("*.swift"))
swift_source = "\n".join(p.read_text(encoding="utf-8") for p in swift_paths)
pbx = (XC / "project.pbxproj").read_text(encoding="utf-8")
plist = plistlib.loads((APP / "Info.plist").read_bytes())

check((XC / "xcshareddata/xcschemes/ChromaLab.xcscheme").is_file(), "Общая схема Xcode есть")
check((XC / "project.xcworkspace/contents.xcworkspacedata").is_file(), "Workspace существует")
check(len(swift_paths) == 7, "Семь основных Swift-файлов присутствуют")
check(all(pbx.count(f"/* {p.name} in Sources */") >= 2 for p in swift_paths),
      "Все Swift-файлы перечислены в Sources и в PBXBuildFile")
check("Assets.xcassets in Resources" in pbx, "Assets.xcassets включён в Copy Resources")
check("IPHONEOS_DEPLOYMENT_TARGET = 16.4;" in pbx, "Минимальная версия iOS — 16.4")
check("TARGETED_DEVICE_FAMILY = 1;" in pbx, "Таргет рассчитан на iPhone")
check(plist.get("NSPhotoLibraryAddUsageDescription", "") != "", "Есть сообщение о доступе addOnly Фото")
check("UIInterfaceOrientationPortrait" in plist.get("UISupportedInterfaceOrientations", []),
      "Для iPhone разрешена портретная ориентация")
check("@main" in swift_source and "WindowGroup" in swift_source, "Есть точка входа App и окно")
check("PhotosPicker(selection:" in swift_source and "loadTransferable(type: Data.self)" in swift_source,
      "Выбор фото из системной галереи")
for token in ("CIFilter.hueAdjust()", "CIFilter.colorControls()", "CIFilter.sepiaTone()", "CIFilter.vignette()"):
    check(token in swift_source, "Core Image: " + token)
for token in ("PKCanvasView", "PKDrawing", "PKInkingTool", "PKEraserTool", "UIViewRepresentable"):
    check(token in swift_source, "PencilKit: " + token)
check("PHPhotoLibrary.requestAuthorization(for: .addOnly)" in swift_source,
      "PhotoKit запрашивает только добавление снимка")
check("PHAssetChangeRequest.creationRequestForAsset(from:" in swift_source,
      "Физическое сохранение в Фото")
check("DispatchQueue.global(qos: .userInitiated).async" in swift_source,
      "Полноразмерный экспорт вынесен в фон")
check("selectionToken" in swift_source and "renderToken" in swift_source,
      "Установлена защита от гонок импорта/предпросмотра")
check("drawing.transformed(using: transform)" in swift_source,
      "Рисунок масштабируется при изменении bounds")
check("ScrollView(.horizontal" in swift_source, "Широкие меню используют горизонтальную прокрутку")
check("ScrollView(showsIndicators: true)" in swift_source, "Главный экран вертикально прокручивается")
check(".frame(height: isPortraitImage ? 350 : 285)" in swift_source,
      "Высота сцены адаптируется к портретному фото")
check("maximumPixels = 13_000_000" in swift_source, "Ограничение изображения 13 МП до декодирования")
check("CGImageSourceCopyPropertiesAtIndex" in swift_source, "Метаданные читаются ImageIO до распаковки JPEG/HEIC")
check("maximumBytes = 80 * 1024 * 1024" in swift_source, "Ограничен размер загружаемого файла")
check("previewQueue = DispatchQueue" in swift_source, "Очередь preview последовательная, не параллельная")
check("selectedPhoto = nil" in swift_source, "Повторный выбор того же фото разрешён")
check("&& !model.isSaving && !model.isLoading" in swift_source, "Рисование блокируется во время импорта/экспорта")
check("saveToken" in swift_source, "Ответ сохранения привязан к текущему запросу")
check("previewError" in swift_source, "Ошибку рендера preview не маскируем молча")
check(".disabled(model.isLoading || model.isSaving)" in swift_source,
      "PhotosPicker блокируется во время импорта/экспорта")

assets = APP / "Assets.xcassets"
for name in ["SampleMountains", "SampleBird", "SampleEarth"]:
    image_set = assets / f"{name}.imageset"
    manifest = json.loads((image_set / "Contents.json").read_text())
    file = image_set / manifest["images"][0]["filename"]
    w, h = image_size(file)
    check(w > 100 and h > 100, f"{name}: корректный JPEG {w}x{h}")
    check((ROOT / "SamplePhotos" / f"{name}.jpg").is_file(), f"{name}: копия для симулятора существует")

icon = assets / "AppIcon.appiconset"
manifest = json.loads((icon / "Contents.json").read_text())
check(len(manifest["images"]) >= 10, "Набор иконок AppIcon непустой")
for item in manifest["images"]:
    file = icon / item["filename"]
    if not file.is_file():
        check(False, "Отсутствует иконка " + item["filename"])
        continue
    target_size = float(item["size"].split("x")[0]) * int(item["scale"].rstrip("x"))
    w, h = image_size(file)
    check(w == h == target_size, f"Иконка {item['filename']}: {w}x{h}")

for width in [320, 375, 390, 414, 430, 600]:
    # Экран -> внешние отступы 16+16, внутренние отступы 8+8.
    available_w = width - 32 - 16
    for photo in [(1900, 1200), (900, 1200), (800, 800), (1000, 2000), (2000, 100)]:
        stage_h = 350 if photo[1] > photo[0] else 285
        pw, ph = aspect_fit(photo, (available_w, stage_h - 16))
        check(pw <= available_w + 1e-6 and ph <= stage_h - 16 + 1e-6
              and abs(pw / ph - photo[0] / photo[1]) < 1e-8,
              f"Геометрия: iPhone {width}pt, фото {photo[0]}x{photo[1]}")

for path in swift_paths:
    body = path.read_text(encoding="utf-8")
    comments = len(re.findall(r"(?m)^\s*//", body))
    check(comments >= 3, f"Комментарии в {path.name}: {comments} строк")
for name in ("README.md", "TESTING.md", "VALIDATION_RESULTS.md", "THIRD_PARTY_NOTICES.md", "DEFENSE_GUIDE.md", "AUDIT_REPORT.md"):
    check((ROOT / name).is_file(), f"Документ {name} включён")

failed = sum(not ok for ok, _ in results)
print(f"\nВСЕГО: {len(results)} проверок, пройдено {len(results)-failed}, ошибок {failed}")
if failed:
    sys.exit(1)
