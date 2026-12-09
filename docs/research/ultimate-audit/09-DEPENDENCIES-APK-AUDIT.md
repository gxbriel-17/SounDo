# Dependencies, APK and build audit

## SounDo dependency snapshot

Static `app/build.gradle.kts` at base: compile/target SDK 36, min SDK 24, AGP/Kotlin resolved via root plugins; Compose BOM 2024.10.01, Room 2.6.1, Coroutines 1.9.0, Coil3 3.0.4, OkHttp 4.12.0, Media3 1.5.1, youtubedl-android + FFmpeg wrapper 0.18.1, Yandex ads 8.7.1, AppMetrica 8.3.0, RuStore review 10.5.2, YooKassa 8.4.0. No dependency resolution was run; this list is declared versions, not resolved/transitive inventory.

## Review

* Coil upstream clone is 3.7.0 (Apache-2.0), SounDo declares 3.0.4. **EXPERIMENT** dependency-only update after release notes/API review; compare image cache/network behavior, resolved graph, APK and startup workload. Do not claim size/perf improvement without measured APK.
* AndroidX Media current release branch latest metadata lists 1.12.0-rc01; SounDo 1.5.1. **DEFER** until stable target/compatibility, behavior tests and isolated version PR. Avoid jumping to RC.
* `:benchmark` has isolated suffix and baseline profile plugin configured. **ALREADY IMPLEMENTED** structure, but profile generated content, R8 mapping, startup coverage and packaged artifacts not checked.
* `jniLibs.useLegacyPackaging = true`, ABI filters arm64-v8a/armeabi-v7a/x86_64. This is a package-size/load constraint to measure, not a defect. 16KB page-size compatibility for bundled native libraries is **NOT INVESTIGATED**.
* Universal benchmark APKs: former PR #99 was 168,677,904 bytes at SHA `B68C805BBEB2303E80B6DA9E78545CDFFB8C5751963CC22D8C193B0023037983`; consolidated PR #109 head `3b664f5` was 168,679,348 bytes at SHA `C9E238FB0141F22A64C9F49143E124EB999C556BF3C425278C565A9F032B5718`. This 1,444-byte delta is not a measured size optimization. The universal benchmark APK contains three ABI copies of large FFmpeg/Python ZIP libraries. It is not a production release/AAB measurement. `llvm-strip` warned it could not strip `libffmpeg.zip.so` / `libpython.zip.so` (archive payloads named `.so`) and AGP retained them. Per-ABI delivery, production APK/AAB, R8 mapping/keep rules, configuration cache, build cache and incremental-build effects remain **NOT INVESTIGATED**.

## High confidence build issue

At audit baseline `c7d858c`, `app/build.gradle.kts:243–286` registered `downloadBundledYtDlp` and wired it into preBuild. It attempted pinned URL then mutable `releases/latest/download/yt-dlp`, accepted only `>1MB`, then wrote the output resource. This meant builds could depend on network and get differing executable bytes; no cryptographic provenance was enforced in that baseline. The fix is implemented in draft PR #109: version and SHA pin, temp download verification and atomic publication. It is not in `origin/master` yet. The PR build verified the expected digest; offline clean-build behavior remains **NOT INVESTIGATED**.

License metadata and native notices require file-level license audit before any dependency addition. See [manifest](01-REPOSITORY-MANIFEST.md) and [security](10-SECURITY-RELIABILITY.md).
