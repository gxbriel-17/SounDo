# Dependencies, APK and build audit

## SounDo dependency snapshot

Static `app/build.gradle.kts` at base: compile/target SDK 36, min SDK 24, AGP/Kotlin resolved via root plugins; Compose BOM 2024.10.01, Room 2.6.1, Coroutines 1.9.0, Coil3 3.0.4, OkHttp 4.12.0, Media3 1.5.1, youtubedl-android + FFmpeg wrapper 0.18.1, Yandex ads 8.7.1, AppMetrica 8.3.0, RuStore review 10.5.2, YooKassa 8.4.0. No dependency resolution was run; this list is declared versions, not resolved/transitive inventory.

## Review

* Coil upstream clone is 3.7.0 (Apache-2.0), SounDo declares 3.0.4. **EXPERIMENT** dependency-only update after release notes/API review; compare image cache/network behavior, resolved graph, APK and startup workload. Do not claim size/perf improvement without measured APK.
* AndroidX Media current release branch latest metadata lists 1.12.0-rc01; SounDo 1.5.1. **DEFER** until stable target/compatibility, behavior tests and isolated version PR. Avoid jumping to RC.
* `:benchmark` has isolated suffix and baseline profile plugin configured. **ALREADY IMPLEMENTED** structure, but profile generated content, R8 mapping, startup coverage and packaged artifacts not checked.
* `jniLibs.useLegacyPackaging = true`, ABI filters arm64-v8a/armeabi-v7a/x86_64. This is a package-size/load constraint to measure, not a defect. 16KB page-size compatibility for bundled native libraries is **NOT INVESTIGATED**.
* A universal benchmark APK was built from PR #99 at SHA `2a30630e8bc30f1449a7dfbcd1845c9139fd9738`, and its ZIP entries were inspected (details in [performance](03-PERFORMANCE-AUDIT.md) and [evidence](13-BENCHMARK-EVIDENCE.md)). It was 168,677,904 bytes and contains three ABI copies of the large FFmpeg/Python ZIP libraries. This is a benchmark APK observation, not a production release/AAB size result. `llvm-strip` warned it could not strip `libffmpeg.zip.so` / `libpython.zip.so` (archive payloads named `.so`) and AGP retained them. Per-ABI delivery, production APK/AAB, R8 mapping/keep rules, configuration cache, build cache and incremental-build effects remain **NOT INVESTIGATED**.

## High confidence build issue

`app/build.gradle.kts:243–286` registers `downloadBundledYtDlp` and wires it into preBuild. It attempts pinned URL then mutable `releases/latest/download/yt-dlp`, accepts only `>1MB`, then writes the output resource. This means builds can depend on network and get differing executable bytes while the app runtime labels version from `--version`; no cryptographic provenance is enforced. Existing #98 comment already calls for actual executable SHA and version verification. Recommendation: narrowly pin version and SHA256, validate temp download against exact digest and expected executable, atomically publish, fail clearly if absent; keep binary fetch out of ordinary configuration where feasible. Handle only through reviewed PR/CI and verify offline clean build. Do not execute current task during this audit.

License metadata and native notices require file-level license audit before any dependency addition. See [manifest](01-REPOSITORY-MANIFEST.md) and [security](10-SECURITY-RELIABILITY.md).
