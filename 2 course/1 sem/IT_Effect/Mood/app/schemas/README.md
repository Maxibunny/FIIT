# Room schema snapshots

`DiaryDatabase` is version **4**. KSP is configured in `app/build.gradle.kts` to write actual schema JSON to `app/schemas/ru.moodatlas.data.DiaryDatabase/` during a successful Android Studio build.

No Room/KSP-generated JSON has been fabricated here: Android SDK, Android Gradle tooling and dependency downloads were not available in the archive-building environment. On the development machine run:

```powershell
.\gradlew.bat :app:kspDebugKotlin
```

Then inspect and commit the genuinely generated `4.json` (and any earlier versions available) to Git. Preserve schema files in version control for future migrations; run the instrumented `DiaryMigrationTest` and `EncryptedDiaryTest` for 1→4, 2→4 and encrypted 3→4 upgrade paths.
