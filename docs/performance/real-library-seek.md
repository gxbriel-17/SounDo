# Real-library seek observation

The isolated benchmark package played three MediaStore tracks. UI taps at
approximately 60, 100 and 20 seconds produced displayed positions of
62/102/22, 59/103/14 and 61/105/19 seconds during playback.
Paused observations were 60/100/20, 55/100/10 and 59/104/15 seconds.
The probe estimates tap coordinates from accessibility bounds. The visible
slider can have internal insets, so these deltas include input mapping error.
No audio waveform alignment or audible seek position was measured. These
observations do not close #23.

The tested benchmark APK was built from `8b843af`. No production app data
or original audio was modified. The probe requires an already open expanded
benchmark player and can advance its queue. Use `--paused` to reduce
position drift. It prints no track names or paths.
