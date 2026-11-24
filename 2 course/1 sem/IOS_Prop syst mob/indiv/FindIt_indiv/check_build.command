#!/bin/bash
# Проверяет оригинальный target indiv в доступном на Mac Xcode.
set -uo pipefail
cd "$(dirname "$0")"
if ! command -v xcodebuild >/dev/null 2>&1; then
  echo "Ошибка: xcodebuild недоступен. Установи Xcode и выбери его: sudo xcode-select -s /Applications/Xcode.app/Contents/Developer"
  exit 1
fi
xcodebuild -project indiv.xcodeproj -list || exit $?
set -o pipefail
xcodebuild -project indiv.xcodeproj -scheme indiv -configuration Debug -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' -derivedDataPath "$PWD/.build-check" CODE_SIGNING_ALLOWED=NO build 2>&1 | tee build-check.log
