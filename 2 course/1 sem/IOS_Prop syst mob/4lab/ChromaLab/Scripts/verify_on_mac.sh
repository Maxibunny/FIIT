#!/bin/bash
# Реальная сборка доступна только на macOS с установленным Xcode/iOS SDK.
# Этот скрипт запускается из Finder Terminal: bash Scripts/verify_on_mac.sh
# Не публикует приложение и не требует Apple Developer Team для симулятора.
set -euo pipefail
cd "$(dirname "$0")/.."
echo "1. Проверяем, установлен ли Xcode"
xcodebuild -version
echo "2. Собираем Debug для любого доступного iPhone Simulator"
xcodebuild \
  -project ChromaLab.xcodeproj \
  -scheme ChromaLab \
  -configuration Debug \
  -destination 'generic/platform=iOS Simulator' \
  -derivedDataPath "${TMPDIR:-/tmp/}/ChromaLabDerivedData" \
  CODE_SIGNING_ALLOWED=NO \
  build
echo "СБОРКА УСПЕШНА. Теперь выберите конкретный iPhone в Xcode и нажмите ⌘R."
echo "Проверку экранов, рисунка и доступа к Фото выполните по TESTING.md."
