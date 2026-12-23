# Benchmarks

One row per run. A speed claim cites a row. How to measure: [profiling](profiling.md).

"First 30 s" is the median of the profiler windows in the first 30 s, before the phone throttles. Only
compare runs that started cold.

| Date | Phone | Mode | Model | Delegate | Start | Length | Inference ms, first 30 s | Inference ms, whole run | IPS, first 30 s | Capture |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 2026-05-17 | Pixel 8 | ToF | not recorded | unknown | cold | 72 s | 265 | 331 | 3.0 | `logcat_for_analysis.md`, 13:21 |
| 2026-05-17 | Pixel 8 | ToF | not recorded | unknown | warm | 61 s | 578 | 581 | 1.9 | `logcat_for_analysis.md`, 13:23 |
| 2026-05-17 | Pixel 8 | 2D | not recorded | unknown | not recorded | 51 s | 228 | 231 | 3.5 | `logcat_for_analysis_2D.md`, 13:38. Only 4 windows |
| 2026-05-17 | Pixel 8 | ToF | not recorded | unknown | not recorded, looks warm | 128 s | 608 | 583 | 1.0 | `logcat_for_analysis_2D_delegate.md`, 13:44 |

What these show: inference takes most of the time in both modes, and heat about doubles it. The delegate is
unknown because each capture started after the app had logged it.

The captures are in the repo root of the owner's machine, outside git. `logcat_for_analysis_3D_delegate.md`
is a copy of the `_2D_delegate` file.
