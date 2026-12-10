# Security and reliability

## Observed controls

* Waveform network loader explicitly requires HTTPS/port 443, allowlisted SoundCloud hosts, no URL credentials, suffix and path length bounds, max redirects, bounded body bytes and timeout. This is a strong defense-in-depth implementation; inspect tests for redirect-to-untrusted-host and oversized/chunked bodies.
* MediaStore write path uses `IS_PENDING` until content is written, then clears pending; storage checks and duplicate recovery exist. Never run destructive cleanup against production user media.
* Build-time yt-dlp downloader lacks a checksum and mutable latest fallback (see dependency audit); prioritize provenance. Bundled FFmpeg/native dependency sources, SBOM, ABI and 16KB pages remain unverified.
* `executeDiagnostic` logs supplied route/proxy/extractor/final URL fields. Audit callers and logger redaction before enabling diagnostics broadly; this source alone does not establish a secret leak.
* `BuildConfig` receives client IDs, backend URLs, ads slots and SDK keys through Gradle/local properties. Search tracked sources and release config before claiming secrets. No secrets scan was performed.

## Upstream/license context

Seal, YTDLnis, Auxio, Gramophone, RetroMusic, Phonograph Plus, SoundCrowd and wrapper carry GPL-family licenses; use only as architectural references absent formal compatibility review. Amplituda reports Apache-2.0 but includes LGPL notice; review components individually. Symphonia MPL-2.0 and BBC/SoundCrowd waveform GPL-3.0 are not plug-in candidates by default. Android samples, Media3, Coil and OkHttp are Apache-2.0. `NOASSERTION` from GitHub is not equivalent to permissive licensing. Do not copy code/assets in this report.

## Reliability experiments for existing issues

* #98: provider fixtures must differentiate full audio vs preview, short legitimate tracks, unknown duration, interrupted transfers and decode failures. Never treat exit code/metadata claim as enough.
* #67: deterministic task tests for cancellation, process death, duplicate item, stale session, per-item state and bounded prefetch; preserve cancellation as cancellation.
* #58: MediaStore permission revoked, URI missing, row replaced, transaction interrupted; verify playlist metadata and user audio safety.
* #94: malformed waveform JSON, redirect host change, chunked over-limit response, decoder cancellation and stale digest.

No dynamic security test or vulnerability conclusion is made. Privacy/logging, endpoint TLS behavior, dependency CVEs and exported component/permission review remain NOT INVESTIGATED.
