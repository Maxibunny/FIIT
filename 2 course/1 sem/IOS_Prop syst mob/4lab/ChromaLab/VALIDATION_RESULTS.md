# Реально выполненная проверка Chroma Lab v3 — 18.10.2026

## Проверки в текущей среде (Linux)

1. **Синтаксис всех семи Swift-файлов:** `swiftc -frontend -parse ChromaLab/*.swift` — PASS. Это *не* iOS-компиляция: типы и доступность API UIKit/PencilKit не проверяются этим действием.
2. **Оба property list:** `plutil -lint -- ChromaLab.xcodeproj/project.pbxproj ChromaLab/Info.plist` — PASS.
3. **Static QA:** `python Scripts/validate_project.py` — **105 из 105 PASS**. Эти проверки включают существование файлов, Xcode-ссылки, текстовые признаки API, комментарии, размеры иконок/фото, права, проверки формулы aspect-fit для 30 комбинаций. Они не эквивалентны 105 тестам запущенного приложения.
4. **Манифесты Assets:** 5 JSON файлов распознаны — PASS.
5. **Файлы проекта:** 48 файлов (включая отчёты) перед финальной упаковкой.
6. **Архив ZIP:** контроль CRC выполняется отдельно после упаковки (отчёт результата выдаётся вместе с файлом).

## Чего здесь нет и что нельзя обещать

- macOS, `xcodebuild`, iOS SDK и работающего Simulator; невозможно подтвердить **Build Succeeded**, отсутствие ошибок Swift typecheck и linker.
- Запуск интерфейса и снимки реальных экранов; нельзя доказать визуальное отсутствие сжатия текста или конфликта жестов PKCanvasView и ScrollView.
- Проверка PhotoKit permission, HEIC, iCloud, PencilKit strokes/undo, производительности и памяти в Instruments.

Для этого в ZIP содержится `Scripts/verify_on_mac.sh` (реальная сборка) и `TESTING.md` (36 дополнительных ручных сценариев). Отчёт о найденных рисках — `AUDIT_REPORT.md`. Для защиты — `DEFENSE_GUIDE.md`.
