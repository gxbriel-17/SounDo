# Resume rendering investigation

Trace: `soundo-marked-resume-2.pftrace`, captured on Android 14 GSI after bringing the canonical SounDo activity to the foreground.

The longest RenderThread DrawFrames was 68.75 ms. Its overlapping slices included WebViewFunctor::drawGl (25.18 ms), dequeueBuffer (up to 31.21 ms), Wait 3D Fence (10.72 ms), AdBannerDraw (0.42 ms), and AuroraRecord (0.10 ms). These intervals can overlap and cannot be added as independent costs. The trace does not establish the GPU cost of Aurora or prove that the ad caused the buffer wait. PlayerDraw was recorded once (1.10 ms) during the capture.

Markers measure CPU-side recording. WebView rendering may execute outside the Compose marker. Repeat with the same screen and a controlled ad state to distinguish ad rendering from buffer backpressure. Preserve ad behavior in production.

PerfettoSQL used to locate long frames:

```sql
SELECT s.name, ROUND(s.dur / 1e6, 2) AS ms, s.ts
FROM slice s JOIN thread_track tt ON s.track_id = tt.id
JOIN thread t ON tt.utid = t.utid
WHERE t.name = 'RenderThread' AND s.name GLOB 'DrawFrames*'
ORDER BY s.dur DESC LIMIT 5;
```

For each returned interval, intersect `slice.ts < frame.ts + frame.dur AND slice.ts + slice.dur > frame.ts` and filter names `WebViewFunctor::drawGl`, `dequeueBuffer`, `Wait 3D Fence`, and `SounDo:*`.

## FrameTimeline follow-up

`soundo-frametimeline.pftrace` includes process metadata and SurfaceFlinger FrameTimeline. Three home/resume cycles on Android 14 GSI produced a maximum SounDo RenderThread DrawFrames of 51.45 ms. FrameTimeline reported 642 Buffer Stuffing slices, 7 App Deadline Missed + Buffer Stuffing, 2 App Deadline Missed, and 6 other combined deadline categories. These are timeline slices, not necessarily distinct displayed frames. WebView drawGl reached 9.36 ms; AuroraRecord reached 0.31 ms and AdBannerDraw 1.99 ms.

The preceding gfxinfo run reported 20 janky frames / 293 (6.83%), P95 48 ms and P99 200 ms. This includes home transitions. The device did not advertise a GPU hardware counter data source in the Perfetto producer listing. GPU execution cost remains unmeasured. APA opened both traces; its agent panel was not connected to this session.

Additional APA/Perfetto attribution: all 662 SounDo actual-frame slices were `Late Present`. Buffer Stuffing rows were distributed over four MainActivity SurfaceFlinger layers (`#266`: 278, `#212`: 141, `#248`: 112, `#227`: 111). Fence-state fields were absent from this capture. Aurora, ad, and WebView markers were active across the capture, while PlayerDraw appeared only three times near activity resumes. That is consistent with layer-wide pacing pressure and does not isolate Aurora or the ad as the cause. No production frame-rate change is justified by this evidence.

```sql
SELECT p.name, a.jank_type, COUNT(*) AS n, ROUND(MAX(a.dur)/1e6, 2) AS max_ms
FROM actual_frame_timeline_slice a JOIN process p USING(upid)
WHERE p.name = 'com.gxbriel.soundo'
GROUP BY p.name, a.jank_type ORDER BY n DESC;
```

Next compare matched recordings with FrameTimeline and the same foreground screen. Inspect buffer pacing and actual display deadlines before changing the visual effects. Use a supported device with GPU counters if hardware attribution is needed.

## Physical-device follow-up with APA, 2026-12-31

Trace: `soundo-physical-home-tabs-apa.pftrace` (local artifact under `G:\AndroidDev\Tools\SounDoTraces`). Captured for 12 seconds on the owner's physical Android 14 / API 34 TrebleDroid device, 1080×2408 at 60 Hz, with the installed canonical `com.gxbriel.soundo` 1.2 / versionCode 3. The scenario was Home → Library → Home → Settings → Back. A Yandex banner was visible on Home during the capture.

FrameTimeline recorded 728 `Buffer Stuffing` slices (`Late Present`, average 35.45 ms, max 65.83 ms), 7 `App Deadline Missed, Buffer Stuffing` slices (average 52.63 ms, max 84.31 ms), 3 `App Deadline Missed` slices (average 43.33 ms, max 77.28 ms), one dropped frame, and one on-time frame. These rows include two MainActivity layer IDs and are not a count of distinct user-visible frames.

The longest RenderThread `DrawFrames` was 45.97 ms. Its overlapping children included `Drawing` 40.02 ms, `WebViewFunctor::drawGl` 28.20 ms, `dequeueBuffer` 5.12 ms, a Skia `OpsTask::onExecute` 3.26 ms, and `eglSwapBuffersWithDamageKHR` 2.09 ms. Across the trace, WebViewFunctor drawGl averaged 2.22 ms over 612 slices, with a 28.20 ms maximum. Main-thread `Choreographer#doFrame` reached 66.18 ms, `traversal` 53.90 ms, and `Record View#draw()` 51.97 ms. The app-side markers peaked at 0.46 ms for `AdBannerDraw` and 0.13 ms for `AuroraRecord`.

Because the banner was visible in this scenario and the only app WebView integration is the Yandex banner SDK, the long WebView slice is a plausible ad-rendering hotspot. The trace does not prove that the SDK caused the other long frames or the buffer-stuffing timeline categories. The short app-side banner marker measures Compose drawing around the AndroidView, not WebView GPU work. GPU hardware counters were unavailable. No animation or ad behavior was changed based on this trace.

Queries used on this trace:

```sql
SELECT p.name, a.jank_type, a.present_type, COUNT(*) AS n,
       ROUND(AVG(a.dur)/1e6, 2) AS avg_ms,
       ROUND(MAX(a.dur)/1e6, 2) AS max_ms
FROM actual_frame_timeline_slice a JOIN process p USING (upid)
WHERE p.name = 'com.gxbriel.soundo'
GROUP BY 1, 2, 3 ORDER BY n DESC;

SELECT t.name AS thread, s.name, COUNT(*) AS n,
       ROUND(AVG(s.dur)/1e6, 2) AS avg_ms,
       ROUND(MAX(s.dur)/1e6, 2) AS max_ms
FROM slice s JOIN thread_track tt ON s.track_id = tt.id
JOIN thread t ON tt.utid = t.utid JOIN process p ON p.upid = t.upid
WHERE p.name = 'com.gxbriel.soundo' AND s.dur > 1000000
GROUP BY 1, 2 ORDER BY max_ms DESC LIMIT 30;
```

## Cold Library entry on the physical device, 2026-12-31

Follow-up used the same Android 14 / API 34 TrebleDroid phone, 1080×2408 at 60 Hz, canonical signed `com.gxbriel.soundo` v1.2 / versionCode 3, and the existing library of 409 tracks. The app task was recreated without clearing app data. APA/Perfetto markers on the first Home → Library transition measured `SounDo:LibraryMeasure` at 76.38 ms and its `LazyColumn` at 74.04 ms. The hero header reached 1.94 ms. Model merge reached 0.78 ms, small-list projection 0.21 ms, and the existing background filter/sort trace 1.73 ms. This localizes most of the measured first-entry work to the initial list layout/composition. It does not identify an individual row or prove that a specific child caused the full interval.

A small Library UI correction removes the second copy of the track count during an unfiltered All or Downloads view. The result count remains visible during text search and in the Device source, where it can differ from the total. A physical screenshot confirmed the default view shows one count, and a search for `Nakama` still showed two filtered results.

The matched cold-entry capture after that UI correction measured `SounDo:LibraryMeasure` at 75.95 ms and `SounDo:LibraryListMeasure` at 73.69 ms. This difference is within trace variation and does not demonstrate a performance improvement. The visible duplication is fixed, while the cold Library frame remains a separate performance follow-up. No emulator was used. Raw traces remain local under `G:\AndroidDev\Tools\SounDoTraces`.
