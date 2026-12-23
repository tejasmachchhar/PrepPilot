# PrepPilot 1.0.0 — Release Validation Report

**Date:** 23 December 2026  
**Version:** 1.0.0 (versionCode = 1, versionName = `1.0.0`)  
**Base commit:** `76756ac` (weekly recovery, shield engine, AI syllabus import v2)  
**Environment:** Linux ARM64 container on POCO F5 (Android 17, Evolution X), JDK 17, Gradle 8.9, Android SDK platform 35 / build-tools 35.0.0  
**Device:** `127.0.0.1:5555` ADB over TCP loopback

This report records the release-engineering pass: production signing, Compose UI
smoke tests, CI workflow, R8 signed release verification and documentation. It
supersedes the stale test counts and debug-signed `dist/` statements in
`docs/FINAL_VALIDATION_REPORT.md` for release 1.0.0; the earlier report remains
as historical evidence for the 3 December debug-signed build.

---

## 1. Result

All locally executable release checks pass:

- **297 JVM unit tests** across 36 classes, 0 failures, 0 skipped.
- **49 instrumentation tests** across 10 classes on the POCO F5, including 3 new
  Compose UI smoke tests, 0 failures.
- `assembleDebug` and `assembleDebugAndroidTest` successful.
- `lintDebug` successful: **0 errors, 10 warnings**.
- `lintRelease` successful: **0 errors, 24 warnings** (warnings are pre-existing
  style/locale/API-level advisories; no release blocker).
- `assembleRelease` successful with R8 minification, resource shrinking and
  `lintVitalRelease`, signed with the production release key.
- APK signature verified (APK Signature Scheme v2); signer certificate SHA-256
  matches the production fingerprint.
- GitHub Actions workflow added for unit tests, lint, emulator instrumentation,
  signed tag release, signature/checksum verification, release-emulator launch
  smoke and GitHub Release publication.
- Tag run **`v1.0.0`** ([run 51269363407](https://github.com/tejasmachchhar/PrepPilot/actions/runs/51269363407))
  passed all three jobs (build, emulator instrumentation, signed release) and
  published
  [PrepPilot v1.0.0](https://github.com/tejasmachchhar/PrepPilot/releases/tag/v1.0.0).

The production-signed APK was **not installed locally over the debug-signed app**
because that would require uninstalling the app and deleting existing device data
(the device holds a user project, `GSSSB Technical Assistant`). Per project
guardrails, uninstall/clear-data requires explicit user confirmation. The release
pipeline's API 34 emulator launch smoke installed and launched the signed APK,
kept a live PID and found no fatal `AndroidRuntime` entries; the physical-device
checklist remains in `docs/RELEASE_CHECKLIST.md`.

---

## 2. Changes in this pass

| Area | Change |
| --- | --- |
| Signing | `app/build.gradle.kts` reads root `keystore.properties`; guarded release `signingConfig`; release build uses it when present, otherwise remains unsigned. `keystore.properties` added to `.gitignore`. Keystore stored outside the repo at `/root/.preppilot-release/preppilot-release.jks`; four GitHub secrets created. |
| R8 | `app/proguard-rules.pro` keeps the `ReminderWorker` constructor used by WorkManager reflection. |
| Compose UI smoke tests | `WelcomeScreenTest` (primary actions, AI dialog cancel/submit) and `AppNavigationSmokeTest` (real `MainActivity`/DB, disposable project, bottom navigation tabs, Syllabus → Import syllabus step 1, cleanup of only its own project). Uses Compose BOM `ui-test-junit4` and debug-only `ui-test-manifest`. |
| Compose test runtime | Debug-only `debugImplementation kotlinx-coroutines-test` plus
`app/src/debug/resources/META-INF/services/kotlinx.coroutines.CoroutineExceptionHandler`
listing `AndroidExceptionPreHandler` and `ExceptionCollectorAsService`; fixes
`Exception handler was not found via a ServiceLoader` when instrumentation runs
against the app classloader's base.apk resources. Packaging merges both coroutine
service files. Release variant does not include the debug-only addition. |
| CI | New `.github/workflows/android.yml`: push/PR → JVM tests, `lintDebug`, `lintRelease`, debug/androidTest builds and API 34 emulator instrumentation; `v*` tag → keystore decode from secrets, signed release build, signature/zipalign/SHA-256 verification, emulator install+launch smoke, artifact upload and GitHub Release. |
| Distribution | Stale debug-signed `dist/PrepPilot-1.0.0-*.apk` artefacts removed; releases are distributed as signed assets on GitHub Releases. |
| Docs | New `CHANGELOG.md`, `docs/RELEASE_CHECKLIST.md`, this report; README updated for build/signing/tests/storage/features; `docs/IMPLEMENTATION_STATUS.md` appended with §9k. |

---

## 3. Executed verification log

| Command | Result |
| --- | --- |
| `./gradlew :app:testDebugUnitTest --offline` | BUILD SUCCESSFUL — **297 tests**, 0 failures, 36 classes |
| `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest` | BUILD SUCCESSFUL |
| `adb shell am instrument -w -e class ...WelcomeScreenTest,...AppNavigationSmokeTest com.preppilot.app.test/androidx.test.runner.AndroidJUnitRunner` | `OK (3 tests)` |
| `adb shell am instrument -w com.preppilot.app.test/androidx.test.runner.AndroidJUnitRunner` | `OK (49 tests)` (46 pre-existing + 3 new) |
| `./gradlew :app:lintDebug --offline` | BUILD SUCCESSFUL in 4m — 0 errors, 10 warnings (`app/build/reports/lint-results-debug.txt`) |
| `./gradlew :app:lintRelease` | BUILD SUCCESSFUL — 0 errors, 24 warnings (`app/build/reports/lint-results-release.txt`) |
| `./gradlew :app:assembleRelease --offline` | BUILD SUCCESSFUL in 5m 20s — R8 + resource shrink + `lintVitalRelease` |
| `/opt/android-sdk/build-tools/35.0.0/apksigner verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk` | **Verifies** (v2 scheme true; 1 signer) |
| `sha256sum app/build/outputs/apk/release/app-release.apk` | `b4298f1df39d09c17434a2f439230d1597bb1f75574c0018c91cec720ed1c47f` |

Local release APK:

- Path: `app/build/outputs/apk/release/app-release.apk`
- Size: 2,360,422 bytes
- Signer DN: `CN=PrepPilot, OU=Release, O=PrepPilot, L=Pune, ST=Maharashtra, C=IN`
- Certificate SHA-256:
  `23:1D:5B:5C:D5:D8:D3:C3:32:D0:8A:DC:FA:A5:65:3F:FE:E1:31:89:B6:37:3F:0B:CA:A0:1D:5A:9C:08:80:0F`
- Certificate SHA-1: `44:A7:AA:08:78:96:31:25:F4:CD:8F:8A:D1:63:31:B3:29:98:7B:84`
- Key: RSA 2048; keystore valid until 2054-05-10.

Note: the local host's `zipalign`/`aapt2` binaries in build-tools 35.0.0 are
x86_64 and cannot execute in this ARM64 container. APK alignment is performed by
AGP packaging and is checked by the CI step `zipalign -c -v 4` on the x86_64
runner. `apksigner` (JVM-based) executed successfully locally.

### Compose UI smoke coverage

- `WelcomeScreenTest`: verifies `Import my syllabus with AI`,
  `Start guided setup` and `Restore from a backup`; opens the AI dialog, checks
  title/field, Cancel hides dialog without callback, then Create and import
  invokes the callback with empty exam name.
- `AppNavigationSmokeTest`: launches real `MainActivity`, creates disposable
  project `Compose Smoke`, waits for selected project, clicks all five bottom tabs
  (`Planner`, `Study`, `Syllabus`, `Insights`, `Home`) and opens
  Syllabus → Import syllabus, checking step 1. Cleans up only its own project and
  restores the previous selection.

---

## 4. Release pipeline

`.github/workflows/android.yml`:

- **build** job (all pushes/PRs/manual): JDK 17, `testDebugUnitTest`, `lintDebug`,
  `lintRelease`, `assembleDebug`, `assembleDebugAndroidTest`; uploads test and
  lint reports.
- **instrumented** job: API 34 `google_apis` x86_64 Pixel 6 emulator, animations
  disabled, `connectedDebugAndroidTest`.
- **release** job (`refs/tags/v*`, after build and instrumented): validates and
  decodes the four signing secrets to a temporary keystore and gitignored
  `keystore.properties`; builds signed release; verifies signer, zipalign and
  SHA-256; installs the signed APK on an API 34 emulator, launches `MainActivity`,
  checks `AndroidRuntime` logcat for `FATAL EXCEPTION`, captures a screenshot;
  uploads artifacts and creates the GitHub Release with install/upgrade notes and
  the certificate fingerprint.

### Executed `v1.0.0` tag pipeline (23 December 2026)

Run: <https://github.com/tejasmachchhar/PrepPilot/actions/runs/51269363407>
(commit `eff21a4`)

| Job | Result |
| --- | --- |
| Unit tests, lint & debug build | Success — JVM tests, `lintDebug`, `lintRelease`, debug APK, androidTest APK |
| On-device tests (emulator) | Success — API 34 emulator `connectedDebugAndroidTest` |
| Signed release APK (tag) | Success — secrets decode, signed R8 release, `apksigner` + `zipalign` + SHA-256 checks, API 34 emulator install/launch smoke, artifact upload and GitHub Release publication |

Published GitHub Release: <https://github.com/tejasmachchhar/PrepPilot/releases/tag/v1.0.0>

| Asset | Size | Notes |
| --- | ---: | --- |
| `PrepPilot-v1.0.0-signed.apk` | 2,360,422 bytes | Downloaded from the Release, `sha256sum -c` **OK**, `apksigner verify` valid v2 signature with production certificate SHA-256 `23:1D:...:80:0F` |
| `PrepPilot-v1.0.0-signed.apk.sha256` | 94 bytes | SHA-256 `9627acb8325c43952362dd5dd5c9fe00751f798442a073f1627a172fd528dbd3` |
| `release-smoke.png` | 301,541 bytes | Emulator launch screenshot from the release job |

CI hardening discovered and fixed during the first tag attempt:

- The phone-tuned 1 GB Kotlin daemon heap caused a clean CI compile OOM; CI now
  appends `org.gradle.jvmargs=-Xmx2g` and `kotlin.daemon.jvmargs=-Xmx2g` to
  `gradle.properties` in each job.
- GitHub-hosted Ubuntu runners need KVM permissions enabled before
  `reactivecircus/android-emulator-runner`; both emulator jobs now apply a udev
  rule for `/dev/kvm` first.
- `android-emulator-runner`'s script parser executes script lines separately, so
  the release smoke `if grep ... fi` check is kept on one line.

---

## 5. Residual manual validation

These items remain manual device checks, scripted in `docs/RELEASE_CHECKLIST.md`:

- Physical-device signed release install (or debug→release upgrade rehearsal with
  backup/restore).
- PDF SAF URI persistence across process death/reboot and cross-device caveat.
- Reminder notification permission flows and exact delivery timing.
- Live TalkBack traversal and large font-scale checks.
- Release-build frame-rate/Macrobenchmark (previous syllabus timing evidence is a
  debug microbenchmark only).
