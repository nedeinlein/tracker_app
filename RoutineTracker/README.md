# Routine Tracker
Native Kotlin / Compose / Room application. Android 8+; compile SDK 35; Java 17; Gradle 8.9. No server or Internet permission. Starts with an empty routine list. Completion history is keyed by local calendar date; midnight never deletes data. Archive takes effect tomorrow; renaming changes the label in history. Statistics use calendar week (Monday), month and year to date. Reminders use approximate WorkManager scheduling (may drift with DST or battery restrictions). Backup JSON contains routines and completions, not appearance/reminder settings. Restore replaces records after confirmation.

## Build on Mac
Install Android Studio, SDK Platform 35 and Build Tools 35.0.0 via SDK Manager. Open this directory as a project and sync with Gradle 8.9 and JDK 17. This archive does not include the Gradle wrapper binary; use an installed Gradle 8.9 (`gradle :app:assembleDebug`) or generate a wrapper with `gradle wrapper --gradle-version 8.9`. Android Studio can also build the debug APK. Output: `app/build/outputs/apk/debug/app-debug.apk`.

## Stable signing (before first installation)
Create a personal signing key outside the repository: `keytool -genkeypair -keystore ~/routine.jks -alias routine -keyalg RSA -keysize 2048 -validity 10000`. Back up the key and passwords securely. Set environment variables ROUTINE_KEYSTORE (absolute path), ROUTINE_STORE_PASSWORD, ROUTINE_KEY_ALIAS, ROUTINE_KEY_PASSWORD before running Gradle. The debug build uses this key when supplied. Otherwise it uses the machine's default debug key, which is not portable across machines. Never commit keys/passwords. Keep application ID com.routinetracker unchanged; increment versionCode for releases. Future schema changes require explicit Room migrations; do not use destructive migrations.

## GitHub
Create a private personal repository and push this directory (git init, git add ., git commit -m 'Initial app', git branch -M main, git remote add origin YOUR_REPO_URL, git push -u origin main). In Settings > Secrets and variables > Actions, add ROUTINE_KEYSTORE_B64 (on Mac: `base64 -i ~/routine.jks | pbcopy`), ROUTINE_STORE_PASSWORD, ROUTINE_KEY_ALIAS, ROUTINE_KEY_PASSWORD. Configure secrets before installing a CI build; without them CI uses an ephemeral debug key and updates may fail. The workflow builds on pushes or manual dispatch. Download RoutineTracker-APK from the Actions run artifacts and unzip it.

## Install via USB
Enable developer options and USB debugging on the phone. On Mac: `brew install android-platform-tools`. Connect and approve the phone prompt. Run `adb devices`, then `adb install app/build/outputs/apk/debug/app-debug.apk` (or point at downloaded APK). For updates use `adb install -r PATH_TO_APK`. Do not uninstall to resolve signature mismatches without exporting a backup first.

## Verification checklist
This source was not compiled in its creation environment. Run CI or local build first. On a device: add two routines, toggle one, force stop/reopen, verify persistence; cross midnight and verify fresh toggles and previous date history; edit a previous day; check calendar filter and streak calculations; reorder and archive; export then restore; test notification permission and approximate reminder; switch theme; install a second build signed with the same key and confirm history persists. No device or automated tests were run.

## Version 1.1: weekday schedules
Choose one or more weekdays when adding or editing a routine. Existing routines default to every day. New routines start today; edits to schedules take effect tomorrow, preserving historical denominators. Unscheduled days are neutral and do not increase or break streaks; streaks count successful scheduled days. A pending incomplete current day does not break a streak until tomorrow. Room migration 1 to 2 preserves existing data. JSON backups version 1 and 2 can be restored; new exports use version 2. Install with `adb install -r` using the original signing key. Back up first.

## Version 1.2
Full-width animated green completion buttons replace routine switches on Today and Calendar. No database changes. Reminder switch remains unchanged.

## Version 1.3
Choose a routine icon in Add/Edit Routine and an accent in Settings. Room migration 2 to 3 adds an icon with a default checkmark; migration 1 to 2 remains available. JSON backups v1 through v3 are accepted; v3 includes routine icons. Accent preference is stored on the device separately from routine backups. Keep your existing signing key and application ID. Build and test before installing; no APK is supplied.
