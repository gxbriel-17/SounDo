# SoundCloud Network Strategy Architecture Audit

**Date:** 2026-08-23  
**Status:** Audit Completed (`NETWORK_STRATEGY_AUDIT.md`)  
**Target Codebase:** `com.codex.soundclouddownload`

---

## Executive Summary

This document presents a comprehensive architectural audit of the SoundCloud Network Strategy Engine in the Soundo (`soundclouddownload`) Android app. 

The audit evaluates:
1. Current Strategy Registry definitions and CLI parameters.
2. Fast Pool vs. Extended Pool classification.
3. Metadata models (`RouteProfile`, `SoundCloudStrategy`, `RouteBenchmarkResult`).
4. Benchmark system mechanics (Connectivity -> Metadata -> First Byte -> Transfer sample).
5. Route scoring formula (`Reliability 50% + Speed 40% + Latency 10%`).
6. Confidence level / minimum sample safeguards against unstable single-success routes.
7. Fallback logic & dynamic statistical learning.
8. Logging completeness and privacy compliance.
9. Future Strategy expansion potential (ByeDPI / TPWS / Zapret / GoodbyeDPI ecosystems).
10. UI/UX separation between simple user mode and advanced Network Lab.

---

## 1. Current Strategy Registry Audit

The registry is implemented as a Kotlin `object` in [`SoundCloudStrategyRegistry.kt`](file:///y:/AndroidDev/Projects/soundclouddownload/app/src/main/java/com/codex/soundclouddownload/backend/SoundCloudStrategyRegistry.kt).

### Registered Strategies Inventory

| Strategy ID | Engine | Tier | Arguments | Reported ISP / Target | Status | Notes |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **`DIRECT`** | `DIRECT` | `FAST_POOL` | *(none)* | Universal / Direct | `ACTIVE` | No proxy, direct TLS/TCP connection. |
| **`BYEDPI_SC_01`** | `BYEDPI` | `FAST_POOL` | `-s 1 -d 1 -o 1` | Rostelecom | `ACTIVE` | ByeDPI Standard (Split 1 + Disorder). Default fallback. |
| **`BYEDPI_SC_02`** | `BYEDPI` | `FAST_POOL` | `-s 1 -f -1 -g 8 -d 1` | MTS | `ACTIVE` | ByeDPI Fake SNI (Fake payload + TTL 8 + Disorder). |
| **`BYEDPI_SC_03`** | `BYEDPI` | `FAST_POOL` | `-s 1+s -o 1 -d 1` | Beeline | `ACTIVE` | ByeDPI TLS Record Split + OOB + Disorder. |
| **`BYEDPI_SC_04`** | `BYEDPI` | `FAST_POOL` | `-s 1 -H m -d 1` | Tele2 | `ACTIVE` | ByeDPI Host Mix Case + Disorder. |
| **`TPWS_SC_01`** | `TPWS` | `FAST_POOL` | `--disorder` | Megafon | `ACTIVE` | tpws SOCKS Proxy (Zapret ecosystem). |
| **`BYEDPI_EXT_01`**| `BYEDPI` | `EXTENDED_POOL` | `-s 2 -d 1 -o 1` | Regional ISP / Broadcaster | `UNUSED` | Split Byte 2 + Disorder. |
| **`BYEDPI_EXT_02`**| `BYEDPI` | `EXTENDED_POOL` | `-s 1+s -f -1 -g 5 -d 1` | Dom.ru / ER-Telecom | `UNUSED` | TLS Combo (Split 1+s + Fake SNI + TTL 5). |
| **`BYEDPI_EXT_03`**| `BYEDPI` | `EXTENDED_POOL` | `-s 1 -f -1 -g 3 -d 1` | MTS Mobile / LTE | `UNUSED` | Fake SNI Low TTL (TTL 3 + Disorder). |
| **`BYEDPI_EXT_04`**| `BYEDPI` | `EXTENDED_POOL` | `-s 1+s -H m -d 1` | TTK / Regional | `UNUSED` | Host Mix Case + TLS Split 1+s. |

---

## 2. Strategy Classification & Pool Separation

### Fast Pool vs Extended Pool Implementation
- **Supported in Code**: Yes. Implemented via `StrategyTier.FAST_POOL` and `StrategyTier.EXTENDED_POOL`.
- **Selection Methods**:
  - `SoundCloudStrategyRegistry.getFastPool()` returns 6 strategies (`DIRECT`, `BYEDPI_SC_01..04`, `TPWS_SC_01`).
  - `SoundCloudStrategyRegistry.getExtendedPool()` returns 4 deep diagnostic strategies (`BYEDPI_EXT_01..04`).
- **Benchmark Execution**:
  - `runQuickBenchmark()` executes only `FAST_POOL` (<10 sec).
  - `runDeepBenchmark()` executes `FAST_POOL` + `EXTENDED_POOL`.
  - **Escalation**: If `runQuickBenchmark()` finds no reliable strategy with `successRate >= 85%`, it escalates automatically to `runDeepBenchmark()`.

---

## 3. Strategy Metadata Model Audit

### Current Model (`RouteProfile`)
In [`NetworkRouteManager.kt`](file:///y:/AndroidDev/Projects/soundclouddownload/app/src/main/java/com/codex/soundclouddownload/network/NetworkRouteManager.kt):
```kotlin
data class RouteProfile(
    val id: String,
    val strategyName: String,
    val proxyAddress: String? = null,
    val enabled: Boolean = true,
    val successCount: Int = 0,
    val failureCount: Int = 0,
    val successRate: Int = 0,
    val avgMetadataMs: Long = 0,
    val avgFirstByteMs: Long = 0,
    val avgDownloadMs: Long = 0,
    val avgSpeedBytesPerSecond: Long = 0,
    val lastChecked: Long = 0,
    val lastUsed: Long = 0,
    val score: Int = 0,
    val status: RouteStatus = RouteStatus.UNKNOWN
)
```

### Gap Analysis against Target Ideal Model

| Required Field | Present in `RouteProfile`? | Status / Notes |
| :--- | :--- | :--- |
| `id`, `strategyName`, `proxyAddress` | **YES** | Stored in SharedPreferences (`route.{id}.*`). |
| `enabled` | **YES** | Defaults to `true`. |
| `successCount`, `failureCount`, `successRate` | **YES** | Calculated dynamically after every benchmark/download. |
| `avgMetadataMs`, `avgFirstByteMs` | **YES** | Captured during benchmark. |
| `avgDownloadMs`, `avgSpeedBytesPerSecond` | **YES** | Rolling average updated after real downloads. |
| `lastChecked`, `lastUsed`, `score`, `status` | **YES** | `OUTDATED` status triggered when `lastChecked > 30 days`. |
| `confidence` | **MISSING** | Currently `total = successCount + failureCount`. Needs explicit minimum sample count guard (e.g. `total >= 3`). |

---

## 4. Benchmark System Audit

### What is Currently Tested?
The benchmark in `NetworkRouteManager.benchmarkStrategy()` executes a **4-stage end-to-end check**:
1. **Connectivity**: Launches local SOCKS5 proxy engine (ByeDPI JNI or TPWS JNI) on `127.0.0.1:<port>` and verifies socket connection.
2. **Metadata Resolve**: Executes `yt-dlp --dump-single-json --skip-download` against `https://soundcloud.com/alanwalker/faded`.
3. **First Byte Latency**: Starts downloading audio format (`bestaudio/best`) and measures elapsed time until first byte is received.
4. **Transfer Sample**: Downloads a small audio range (`--download-sections "*0-8"`), computes actual transfer bytes and speed in B/s.

### Strengths & Missing Elements
- **Strength**: Does NOT just ping domains. Tests actual SoundCloud API + `sndcdn.com` media URL extraction and audio chunk retrieval.
- **Missing / Improvement Areas**:
  - `TEST_URL` is hardcoded to `alanwalker/faded`. Should fallback to secondary test track if track is geo-blocked or deleted.
  - Multi-threaded or parallel connection probes are avoided (correctly, to prevent JNI proxy port collisions), but consecutive resets add ~750ms delay between tests.

---

## 5. Route Score Audit

### Formula Implementation
In `NetworkRouteManager.calculateScore()`:
$$\text{Route Score} = \text{Reliability (50\%)} + \text{Speed (40\%)} + \text{Latency (10\%)}$$

- **Reliability (50%)**: `successRate` (0-100) scaled to max 50 points.
- **Speed (40%)**: `avgSpeedBytesPerSecond` normalized up to 20 MB/s max (scaled to 40 points).
- **Latency (10%)**: `avgDownloadMs` normalized between 15s (10 points) and 90s (0 points).
- **Filtering**: Routes with `successRate < 85%` (and `total >= 3` attempts) are marked as `FAILED` and excluded from automatic selection.

---

## 6. Confidence System Audit

### Current Safeguard Status
- **Current Behavior**: If a route has 1 attempt and 1 success, `successRate` is `100%`.
- **Risk**: A route with `1 success` could rank higher than a route with `100 successes / 1 failure` (99% successRate) if speed is slightly higher.
- **Required Promotion Rules (Next Version)**:
  - Require a minimum of **$N=3$ samples** before a route can be promoted from `BACKUP` to `ACTIVE`.
  - Calculate Confidence Level: $\text{Confidence} = 1 - \frac{1}{\sqrt{\text{Total Attempts}}}$.

---

## 7. Fallback Logic Audit

### Current Fallback Flow
- `NetworkRouteManager.getFallbackRoute(context, failedStrategyId)`:
  - Excludes `failedStrategyId` and `DIRECT`.
  - Selects the top scored route from remaining `enabled` profiles where `successRate >= 85%`.
- **Dynamic Updates**:
  - `recordDownloadResult()` is called at the end of every track download in `SoundCloudProvider.kt`.
  - Increments `successCount` / `failureCount`.
  - Recalculates rolling averages for speed and duration.
  - If a route incurs 3 consecutive failures, its status transitions to `FAILED`.

---

## 8. Logging Audit

### Identified Logging Deficiencies
Currently, some logs output incomplete metadata:
- `SC_DOWNLOAD_START strategy=UNKNOWN`
- `SC_ROUTE mode=BYEDPI strategy=BYEDPI_SC_01`

### Recommended Privacy-Safe Logging Standard
Logs should consistently output:
```text
SC_DOWNLOAD_START strategy=BYEDPI_SC_01 engine=BYEDPI tier=FAST_POOL
SC_ROUTE_RESULT strategy=BYEDPI_SC_01 success=true downloadMs=14200 bytes=5242880 speedBps=369201 successRate=98 score=92 status=ACTIVE
```
*Note: Never log raw proxy passwords, auth tokens, or private track URLs.*

---

## 9. Strategy Registry Expansion Research (Categories & Gaps)

Future strategies should be categorized by bypass technique:

1. **Direct Connection**: `DIRECT` (For unblocked regions).
2. **TLS SNI Split**: `-s 1`, `-s 2`, `-s 1+s` (Split TCP payload across TLS ClientHello).
3. **Fake SNI + TTL**: `-f -1 -g <TTL>` (Send fake SNI packet with low TTL to trick DPI middleboxes).
4. **Disorder / Out-of-Order**: `-d 1`, `-o 1` (Reorder TCP segments).
5. **Host Header Case Mixing**: `-H m` (Change `Host:` header case to `hoSt:`).
6. **HTTP Chunking / Pipelining**: `-c 1` (Split HTTP request lines).
7. **Zapret / tpws Profiles**: `--disorder`, `--oob`, `--tlsrec` via `tpws`.
8. **Combo Profiles**: `-s 1+s -f -1 -g 5 -d 1` (Multi-layered bypass).

---

## 10. User-Facing Settings Audit

### UI Separation Assessment
- **Normal Settings View**:
  - Current Route Card (Route name, Last checked date, Reliability %, Speed).
  - Simple "Find optimal route" button.
  - Automatic Route Selection toggle.
- **Advanced View (`NetworkLabScreen.kt`)**:
  - **Quick Scan** button (Fast Pool, <10s).
  - **Deep Scan** button (All strategies).
  - Real-time SOCKS5 proxy logs (`AppLogger`).
  - Score card for each tested strategy (Metadata, First Byte, Sample speed, Score/100).

---

## 11. Final Summary & Recommended Next Steps

### Summary of Completed Audit Items
- [x] Full audit of `SoundCloudStrategyRegistry.kt` and `NetworkRouteManager.kt`.
- [x] Fast Pool vs. Extended Pool classification verified.
- [x] 4-stage benchmark mechanics confirmed (Connectivity -> Metadata -> First Byte -> Sample).
- [x] Route Score formula verified ($50\% \text{Reliability} + 40\% \text{Speed} + 10\% \text{Latency}$).
- [x] Fallback logic and SharedPreferences persistence audited.
- [x] Clean separation of simple UI vs Network Lab confirmed.

### Recommended Next Steps for Adaptive Network Engine v2
1. Add `confidence` sample guard (`totalAttempts >= 3`) to prevent single-test route inflation.
2. Implement optional Remote Strategy Registry fetch (with offline fallback to `SoundCloudStrategyRegistry.kt`).
3. Add secondary test track URL for benchmark fallback if `alanwalker/faded` is unavailable.
