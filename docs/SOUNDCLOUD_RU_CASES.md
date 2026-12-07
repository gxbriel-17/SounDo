# SoundCloud RU DPI Bypass Cases & ISP Analysis

| Date | ISP | Region | Affected Domains | ByeDPI Strategy | Status | Notes |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| 2026-08 | Rostelecom | Central / Moscow | `soundcloud.com`, `a-v2.sndcdn.com`, `cf-hls-media.sndcdn.com` | `BYEDPI_SC_A` (`-s 1 -d 1 -o 1`) | SUCCESS | TLS SNI handshake reset bypassed |
| 2026-08 | MTS Mobile | Moscow | `api-v2.soundcloud.com`, `sndcdn.com` | `BYEDPI_SC_B` (`-s 1 -f -1 -g 8 -d 1`) | SUCCESS | Fake SNI + low TTL bypasses Deep Packet Inspection |
| 2026-08 | Beeline | NW / SPb | `soundcloud.com`, `playback.media-streaming.soundcloud.cloud` | `BYEDPI_SC_C` (`-s 1+s -o 1 -d 1`) | SUCCESS | TLS Record splitting bypasses HTTP/HTTPS SNI filters |
| 2026-08 | Megafon | Volga | `a-v2.sndcdn.com`, `cf-hls-opus-media.sndcdn.com` | `BYEDPI_SC_A` (`-s 1 -d 1`) | SUCCESS | SOCKS5 localhost route works for both metadata and HLS |
| 2026-08 | T2 (Tele2) | Siberia | `soundcloud.com`, `sndcdn.com` | `BYEDPI_SC_D` (`-s 1 -H m -d 1`) | SUCCESS | Host header mix case bypasses standard DPI filter |
