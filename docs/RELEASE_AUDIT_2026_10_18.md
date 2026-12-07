# RuStore 1.1 release audit — 2026-10-18

## Verdict
Publication blocked until the APK signing certificate is confirmed against the published RuStore 1.0. The console screenshot explicitly rejects the current certificate as different. The local 1.0 APK previously used for upgrade validation is not proof of the store certificate.

## Artifact identity
- Functional build: SounDo-1.1-release-search-keyboard-a9e66173.apk; SHA256 a9e66173eb8b49c5aa754a834097f06467cd301180806c84cda6b9371fae076d.
- Version 1.1, versionCode 2, package com.gxbriel.soundo, minSdk 24, targetSdk 36; release/debuggable=false; release build and lintVital successful.
- Certificate for release-upload.jks and the functional APK: bfb4f8c24f48739a6c1ebc7eaeba457d56799159bc23c9355dd448dfd62414ff. Compatible with local phone installation, but NOT the published RuStore version according to the console.
- Alternative release-gxbriel.jks certificate: aa3a17b5feed9feac0d3c29269639d0ed479084f487f15258489ae5daf1ce097.
- Prepared SounDo-1.1-rustore-candidate-aa3a17b5.apk, SHA256 ce0a546f2557e86609ac36836a7b7a815e04854e062b75366688639e93a19458. Signature verification successful; all ZIP entries outside META-INF have identical hashes to the functional build. Store compatibility remains unconfirmed. Do not replace the phone installation or uninstall it to test this key.

## Current phone checks
Device OUKITELS11526013, Android 13. Tested installed functional build with the first certificate.
- Find button: keyboard hidden and editable focus cleared.
- Enter key: keyboard hidden and editable focus cleared.
- Search returns results (15 observed for existing query).
- Library and artist detail open. Full-width equal-height playback actions display without broken label wrapping.
- Expanded player metadata, timeline and controls visible. Queue sheet opens; move/remove controls have their own row.
- Closing mini-player retains exact saved queue (12 tracks), index and cursor (20099 ms); startup restores paused playback.
- Before/after private snapshots and UI captures: .gradle/release-audit-20261018. Keyboard evidence: .gradle/search-keyboard-20261018/keyboard-result.json.
- Last upgrade preserved 12 tracks, 1 playlist, settings and queue, verified through before/after private snapshots and installed APK hash.

## Limitations and findings
- 83 JVM tests passed before the final small keyboard change. Debug/test APKs for player polish compile. Focused Android instrumentation tests were not run for the final build; older 21-test result belongs to an earlier APK.
- Cosmetic bug observed: artist detail back label has a mojibake arrow prefix (MainActivity.kt hardcoded text). Not changed during store signature verification.
- Queue rows are now larger; only a few tracks fit in the sheet viewport. Controls are easier to hit, but density could be refined in a later pass.
- No fresh exhaustive network download/cancellation matrix or every theme/font/device combination tested in this quick audit.
- Runtime permissions include media audio/storage compatibility, notifications, foreground playback/data sync and SDK-provided advertising ID/install-referrer. AppMetrica location tracking is disabled. Store data/permission declarations and privacy information need to match analytics/ads use; console fields were not inspected in this audit.
- The screenshot of the Signing page is AAB signing configuration and does not show the historical APK certificate. Confirm the alternative APK by RuStore processing or obtain the actual published APK certificate.

## Store signature resolved
User screenshot confirms successful upload of the alternative APK and disappearance of the previous certificate mismatch warning. Use release-gxbriel.jks (certificate aa3a17b5feed9feac0d3c29269639d0ed479084f487f15258489ae5daf1ce097) for RuStore releases. local.properties RELEASE_KEYSTORE_PATH updated accordingly; passwords and alias unchanged. Archived canonical file: release-artifacts/1.1/SounDo-1.1-RuStore.apk, SHA256 ce0a546f2557e86609ac36836a7b7a815e04854e062b75366688639e93a19458. The phone retains its separate bfb4... local test certificate; never uninstall or clear its data to switch signatures. Historic publication-blocked text above describes the pre-resolution state. Moderation and remaining console fields are not confirmed by this screenshot.

## Back arrow fixed
Replaced the mojibake prefix in artist detail with Icons.AutoMirrored.Rounded.ArrowBack and a separate localized Back label. Release build/lint passed in 2m59s. Latest RuStore artifact: SounDo-1.1-RuStore-back-arrow-5fd59dcd.apk, SHA256 5fd59dcd2a23f931740e44f7dff742e51db8aba09c7bd4af1eda03a1abf7e8c2. Store certificate aa3a17b5... verified. Replace the previously uploaded APK in the draft to include this cosmetic fix.

## Back arrow phone verification
Installed a copy of the final back-arrow build signed with the phone-compatible bfb4... certificate, without changing the RuStore signing configuration. All APK payload entries outside META-INF match the store artifact. Before/after snapshots confirm 12 tracks, 1 playlist, queue 12 and cursor 20099 ms preserved. On device, artist detail shows a normal vector back arrow and clean localized label; tapping Back returns to the artist list. Evidence: .gradle/back-arrow-phone-20261018/artist-arrow.png, arrow-result.json, phone-result.json. RuStore artifact remains SounDo-1.1-RuStore-back-arrow-5fd59dcd.apk.
