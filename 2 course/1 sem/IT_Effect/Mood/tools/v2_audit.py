#!/usr/bin/env python3
"""Static checks of code presence and project structure, NOT Android build/runtime tests."""
from pathlib import Path
R=Path(__file__).resolve().parents[1]
java=R/'app/src/main/java/ru/moodatlas'
checks={
 'Complete Android project': all((R/n).exists() for n in ['settings.gradle.kts','build.gradle.kts','app/build.gradle.kts','gradlew','gradlew.bat']),
 'Offline manifest has no INTERNET': 'android.permission.INTERNET' not in (R/'app/src/main/AndroidManifest.xml').read_text().replace('<!-- No INTERNET permission: the model, storage and reminders are offline.\n         Verify the final merged manifest before defense. -->',''),
 'PIN + biometrics': all((java/n).exists() for n in ['security/PinGate.kt','MainActivity.kt']),
 'SQLCipher database': 'SupportOpenHelperFactory' in (java/'security/LocalVault.kt').read_text(),
 'SQLCipher v4 migration': 'MIGRATION_3_4' in (java/'data/DiaryDatabase.kt').read_text(),
 'Ciphered draft table': 'tableName = "drafts"' in (java/'data/DiaryDatabase.kt').read_text(),
 'Encrypted draft photo': 'vault.storePhoto(draft.photoBytes)' in (java/'data/DiaryRepository.kt').read_text(),
 'Draft restoration on unlock': 'r.loadDraft()' in (java/'ui/DiaryViewModel.kt').read_text(),
 'No plaintext savedstate text': 'handle["edit_text"] =' not in (java/'ui/DiaryViewModel.kt').read_text(),
 'No silent overwrite on same day': 'dao.insertNew(new)' in (java/'data/DiaryRepository.kt').read_text(),
 'Review day screen': 'observeDay(day)' in (java/'data/DiaryRepository.kt').read_text(),
 'SQL monthly aggregates': 'fun totals(start:' in (java/'data/DiaryDatabase.kt').read_text(),
 'SQL weekdays': 'fun weekdays(start:' in (java/'data/DiaryDatabase.kt').read_text(),
 'SQL tag moods': 'fun tagMoodStats(start:' in (java/'data/DiaryDatabase.kt').read_text(),
 'Rename tags in transaction': 'suspend fun renameTag' in (java/'data/DiaryRepository.kt').read_text(),
 'Delete tag in transaction': 'suspend fun removeTag' in (java/'data/DiaryRepository.kt').read_text(),
 'Date-based reminder prefs': 'fun setSchedule(' in (java/'reminder/Reminder.kt').read_text(),
 'Reminder Direct Reply': 'class QuickReplyReceiver' in (java/'reminder/Reminder.kt').read_text(),
 'ONNX asset': (R/'app/src/main/assets/mood.onnx').stat().st_size > 1000,
 '60 manually annotated examples': len((R/'app/src/main/assets/evaluation_60.tsv').read_text().splitlines())==60,
 'On-device measurement command': 'fun evaluateModel()' in (java/'ui/DiaryViewModel.kt').read_text(),
 'Backup data encrypted': 'BackupCodec.encrypt' in (java/'data/DiaryRepository.kt').read_text(),
 'Standalone UI screens': all((java/f'ui/{x}Screen.kt').exists() for x in ['Access','Home','Calendar','Stats','Settings']),
 'Editor standalone': (java/'ui/Editor.kt').exists(),
 'Language & theme preference': (java/'ui/LanguageSettings.kt').exists(),
 'Dark theme Material3': 'darkColorScheme(' in (java/'ui/MoodApp.kt').read_text(),
 'Secrets kept from backups': 'android:allowBackup="false"' in (R/'app/src/main/AndroidManifest.xml').read_text(),
 'Secure recents flag': 'FLAG_SECURE' in (java/'MainActivity.kt').read_text(),
 'Instrumented SQLCipher test': (R/'app/src/androidTest/java/ru/moodatlas/EncryptedDiaryTest.kt').exists(),
 'Instrumented v3->v4 migration test': 'encryptedVersionThreeMigratesWithEntriesAndTagsIntact' in (R/'app/src/androidTest/java/ru/moodatlas/EncryptedDiaryTest.kt').read_text(),
 'JVM tests': len(list((R/'app/src/test').rglob('*.kt')))>=1,
 'CI from clean clone': (R/'.github/workflows/android.yml').exists(),
 'Architecture/limitations': '## Архитектура' in (R/'README.md').read_text(),
 'Defense checklist': (R/'docs/DEFENSE_2_0.md').exists(),
 'No prepackaged APK': not any(R.rglob('*.apk')),
}
for name,good in checks.items(): print(('PASS' if good else 'FAIL'),name)
print(f'{sum(checks.values())}/{len(checks)} static checks passed; NOT an Android build.')
raise SystemExit(0 if all(checks.values()) else 1)
