# PrepPilot 1.0.0 — Release Checklist

This checklist covers signing-key custody, the GitHub Actions release pipeline,
and the scripted manual smoke pass on a physical Android device.

## 1. Release signing material

- **Keystore:** `preppilot-release.jks` (PKCS12, RSA 2048, alias `preppilot`,
  validity 10,000 days, expires 2054-05-10).
- **Off-repository local copy used for the first release:**
  `/root/.preppilot-release/preppilot-release.jks` with password and base64
  backup in the same directory (`chmod 600`). **Never commit** the keystore,
  password, base64 blob or `keystore.properties` to the repository.
- **Certificate SHA-256:**
  `23:1D:5B:5C:D5:D8:D3:C3:32:D0:8A:DC:FA:A5:65:3F:FE:E1:31:89:B6:37:3F:0B:CA:A0:1D:5A:9C:08:80:0F`
- **GitHub repository secrets** (Settings → Secrets and variables → Actions):
  `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
- **Back up the keystore and passwords to at least two offline, encrypted
  locations before publishing a release.** Losing the key prevents upgrades to
  installed release builds.
- Do not rotate the key between compatible 1.x releases. A new key would require
  a different application ID or a user-side uninstall/reinstall.

## 2. Build and verification commands

### Local signed release build

```bash
cd /root/projects/PrepPilot
cat > keystore.properties <<'EOF'
storeFile=/root/.preppilot-release/preppilot-release.jks
storePassword=<password>
keyAlias=preppilot
keyPassword=<password>
EOF
chmod 600 keystore.properties

./gradlew :app:assembleRelease

BT=/opt/android-sdk/build-tools/35.0.0
$BT/apksigner verify --verbose --print-certs \
  app/build/outputs/apk/release/app-release.apk
$BT/zipalign -c -v 4 app/build/outputs/apk/release/app-release.apk
sha256sum app/build/outputs/apk/release/app-release.apk
```

Expected signer: `CN=PrepPilot, OU=Release, O=PrepPilot, L=Pune, ST=Maharashtra, C=IN`,
certificate SHA-256 matching the fingerprint above, APK Signature Scheme v2 valid.

### Automated checks

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug :app:lintRelease
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
./gradlew :app:connectedDebugAndroidTest   # device/emulator connected
```

Expected for 1.0.0: 297 JVM tests, 49 instrumentation tests, `lintRelease` 0 errors.

### Publish a release tag

```bash
git tag -a v1.0.0 -m "PrepPilot 1.0.0"
git push origin v1.0.0
gh run list --workflow android.yml --limit 5
gh run watch <run-id>
gh release view v1.0.0
```

The `release` job:

1. Decodes `KEYSTORE_BASE64` to `$RUNNER_TEMP/release.keystore` and writes
   `keystore.properties` from the four secrets.
2. Runs `:app:assembleRelease` (R8 + resource shrinking + `lintVitalRelease`).
3. Verifies APK signature, runs `zipalign -c 4`, and generates
   `PrepPilot-v1.0.0-signed.apk.sha256`.
4. Installs the signed APK on an API 34 emulator, launches `MainActivity`, checks
   for `FATAL EXCEPTION` in logcat and captures `release-smoke.png`.
5. Uploads the APK, checksum and screenshot as the release artifacts and
   publishes the GitHub Release.

After the run, download the release asset and re-check:

```bash
gh release download -R tejasmachchhar/PrepPilot v1.0.0 --pattern 'PrepPilot-v1.0.0-signed.apk*'
sha256sum -c PrepPilot-v1.0.0-signed.apk.sha256
apksigner verify --print-certs PrepPilot-v1.0.0-signed.apk
```

For 1.0.0 (tag run
[51269363407](https://github.com/tejasmachchhar/PrepPilot/actions/runs/51269363407)),
the published asset SHA-256 was
`9627acb8325c43952362dd5dd5c9fe00751f798442a073f1627a172fd528dbd3` and the
downloaded APK verified against the production certificate.

## 3. Upgrade from a debug-signed build (destructive — user opt-in)

A production-signed APK cannot be installed over a debug-signed build
(`INSTALL_FAILED_UPDATE_INCOMPATIBLE`). Uninstalling deletes the app database,
preferences and locally stored PDF copies.

1. On the old build: **Settings → Backup → Export JSON** and export sessions and
   syllabus CSV if needed. Save files outside the app.
2. Uninstall the old build **only after explicit confirmation and after verifying
   the exported backup file exists and is readable**.
3. Install `PrepPilot-v1.0.0-signed.apk`.
4. Restore the JSON backup from backlog/Welcome → **Restore from a backup**.
5. Verify projects, topics, sessions, availability, mock tests, recovery state and
   settings; re-attach PDFs if Android reports a stale document URI.
6. Configure the daily reminder permission/time again if the device had denied
   notifications.

## 4. Scripted device smoke checklist (physical device)

Use a disposable test project unless verifying a real upgrade. Record device
model, Android version, build SHA-256 and results. After testing, return the
phone to the OpenCode Mobile app.

| # | Area | Steps | Pass criteria |
| --- | --- | --- | --- |
| 1 | Install & launch | Install signed APK; launch from launcher; check app info version | Version 1.0.0; Welcome or existing Home renders; no crash/ANR |
| 2 | Onboarding save/resume | Welcome → Start guided setup; fill project, stage, subjects/topics; leave app mid-wizard; reopen | Wizard resumes at saved step; existing fields preserved |
| 3 | Planning | Complete wizard → Review and generate; open Planner; move/lock/skip one block; regenerate future only | Feasibility shown; blocks editable; past/logged work unchanged |
| 4 | Focus timer | Start a block timer; pause/resume; force-stop app; reopen | Elapsed time derived correctly; finishing logs a timer session once |
| 5 | Syllabus AI import v2 | Syllabus menu → Import syllabus → generate prompt; paste invalid JSON, then valid JSON; review warnings; commit; repeat as full update with one duplicate and choose skip/update | Field-level validation on invalid input; preview/edit works; commit is transactional; duplicate resolution persists; no double submit |
| 6 | Study & insights | Log a manual session; add mock test + error cause; open Insights | Totals/accuracy update; repeated-error topic appears; no duplicate session |
| 7 | PDF & SAF | Add PDF resource via document picker; open in built-in reader; note page/position; reopen app and resource | Reader renders offline; independent position/completion persists; URI reopens after restart |
| 8 | Backup & restore | Export JSON; alter/delete test data or use a disposable install; restore JSON; export CSVs | Restore validates format and is transactional; warnings shown for dangling rows; CSV opens; PDF URIs flagged if unreadable |
| 9 | Weekly recovery | Seed a completed prior week; open Weekly recovery; note state before confirming; tap Record clean week → cancel, then confirm; leave/reopen screen | Nothing recorded before confirmation; confirmation records once; shield/streak persist; no duplicate Record action |
| 10 | Reminders | Android 13+: grant notification permission; set reminder time near current time; background app; verify notification; deny permission path | Permission prompt/rationale behaves; WorkManager schedules local notification; tapping opens app (exact delivery timing device-dependent) |
| 11 | Settings & theme | Toggle light/dark/system; change week start/ratios; run integrity audit | Theme applies live; settings persist; audit reports totals without changing data |
| 12 | Data integrity | Airplane mode; rotate/background app; verify no network requirement | All core flows work offline; no crash when rotating key screens |

### Upgrade-path rehearsal (optional, destructive)

Repeat §3 on a device with a disposable project and a debug build to confirm the
export → uninstall → install release → restore path end to end.

## 5. Sign-off

- [ ] Keystore backup verified in two offline locations
- [ ] Unit tests, lint and instrumentation green in CI
- [ ] `v1.0.0` GitHub Release published with signed APK + `.sha256`
- [ ] Downloaded release asset checksum and signer certificate verified
- [ ] Physical-device smoke checklist (or agreed subset) completed
- [ ] Known limitations reviewed with stakeholders
