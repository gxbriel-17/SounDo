# Waveform audit

**Ownership:** end-to-end waveform (including renderer, decoder, cache, seek, performance and visual QA) belongs to armora-alebarda under #20/#21/#22/#23/#46/#94. This audit does not implement or approve a visual change.

## Existing implementation

`WaveformRepository.kt` has bounded HTTP fetch (host allowlist, HTTPS/443, max redirects, 10s overall timeout, bounded JSON bytes), a 256-entry remote session cache, a 64-entry local cache, local generation semaphore and disk profile cache. Decoder options include native and FFmpeg; `SoundoWaveform.kt` renders cached peak arrays via Compose Canvas/draw modifier. This is materially beyond a naive full-file decode on every recomposition; no renderer latency or memory claim without device data.

## Upstream review

* [Namida waveform C decoder](https://github.com/namidaco/namida_waveform/blob/226bab7f013f51770f991bdd3e895edd8313cffd/src/namida_waveform.c): native compact peak generation; **EXPERIMENT** only if #94's controlled A/B shows faster local decode, accurate duration and no ABI/package-size regression. License requires file-level review.
* [Amplituda 2.3.1](https://github.com/lincollincol/Amplituda/tree/7f92508443f1a3d5a64d6a74f6464315b906fb92): Android waveform extraction API with Apache-2.0 metadata but vendored LGPL notice `COPYING.LGPLv2.1`; **DEFER** adding dependency until transitive/native/license and Android 7 support are audited.
* [BBC audiowaveform `WaveformGenerator`](https://github.com/bbc/audiowaveform/blob/9edb233cd84c5e3c0669a9ecb55dad56dac5f93f/src/WaveformGenerator.cpp): general waveform downsampling/rescaling; useful algorithm reference, **REJECT** direct runtime integration for GPL/desktop-oriented toolchain and mismatch to mobile path.
* [SoundCrowd WaveformExtractor](https://github.com/soundcrowd/soundcrowd-waveform/tree/167dd57c3d387ce2ea106d9fdae55fd6ecec3a25/waveform/src/main/java/com/tiefensuche/soundcrowd/waveform): Android local extraction; old GPL implementation, **DEFER** pending direct comparison with existing SounDo decoders.
* [dr_libs](https://github.com/mackron/dr_libs/tree/dfbebc36e7a17a0f9511798c1bd77d96f0e74413): single-file C decoders; **NOT INVESTIGATED** individual codec fit/license; do not link merely for waveform.

## Criteria for #94

Compare remote cached peaks, native decoder, FFmpeg and PCM on same synthetic/licensed short/long/mono/stereo/variable bitrate fixtures; include corrupt/unsupported input and cancellation. Record first-visible latency, cold/warm cache, peak agreement, heap/native allocations and APK per ABI. Preserve seek correctness and accessibility, design approval from Anya. No numerical winner established here.
