# Benchmarks

One row per run. A speed claim cites a row. How to measure: [profiling](profiling.md).

"First 30 s" is the median of the profiler windows in the first 30 s, before the phone throttles. Only
compare runs that started cold and at the same battery temperature.

## Since IPS plan v3: on the GPU

Pixel 8, Android 16, 2026-12-23, S2-like: a room with one person sitting, phone standing still and charging, screen dim. All
stages in ms, medians of the first 30 s. IPS cannot go above 30, the rate of the ARCore camera.

| Mode | Model | Start: battery, skin | Length | Conversion + preparation | Inference | IPS |
| --- | --- | --- | --- | --- | --- | --- |
| ToF | `yolov11n-640` | 36.4 °C, 36.9 °C | 50 s | 15 + 7 | 37 | **25.6** |
| ToF | `yolov11n-416` | 36.3 °C, 37.0 °C | 51 s | 16 + 3 | 26 | **29.8** |
| ToF | `yolov26n-640` | 36.3 °C, 36.9 °C | 49 s | 15 + 7 | 38 | **24.5** |
| ToF | `yolov26n-416` | 36.3 °C, 37.0 °C | 49 s | 16 + 3 | 28 | **29.2** |

One run of 10 minutes with `yolov11n-640` in ToF mode, from 36.3 °C and 37.0 °C, shows what heat does. IPS is the median of 30 s:

| After | Skin | Thermal status | IPS |
| --- | --- | --- | --- |
| 0 to 90 s | up to 42.3 °C | 1 | 25 |
| 2 min | 43.6 °C | 2 | 19.6 |
| 5 min | 44.3 °C | 2 | 18.9 |
| 9 min | 45.1 °C | 3 | 16.8 |

On a hot phone, thermal status 2, right after 4 minutes of tests. The four start temperatures differ, so do not compare the
models with each other:

| Mode | Model | Length | Conversion + preparation | Inference | IPS |
| --- | --- | --- | --- | --- | --- |
| ToF | `yolov11n-640` | 61 s | 29 + 13 | 45 | 18.6 |
| ToF | `yolov11n-416` | 14 s | 34 + 6 | 38 | 18.7 |
| ToF | `yolov26n-640` | 15 s | 32 + 15 | 51 | 16.0 |
| ToF | `yolov26n-416` | 15 s | 34 + 7 | 38 | 18.2 |
| 2D | `yolov11n-640` | 72 s | 19 + 9 | 44 | 13.3 |
| 2D | `yolov11n-416` | 9 s | 24 + 5 | 37 | 14.4 |
| 2D | `yolov26n-640` | 6 s | 26 + 12 | 52 | 10.8 |
| 2D | `yolov26n-416` | 9 s | 25 + 5 | 42 | 13.3 |

What these show: ToF mode stays above 15 for at least 10 minutes. The model is still the slowest step. Heat slows
the conversion on the CPU more than the GPU, so on a hot phone both take about the same time. The 2D mode does
everything in sequence and stays below 15.

## Before: on the CPU

| Date | Phone | Mode | Model | Delegate | Start | Length | Inference ms, first 30 s | Inference ms, whole run | IPS, first 30 s | Capture |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 2026-05-17 | Pixel 8 | ToF | not recorded | unknown | cold | 72 s | 265 | 331 | 3.0 | `logcat_for_analysis.md`, 13:21 |
| 2026-05-17 | Pixel 8 | ToF | not recorded | unknown | warm | 61 s | 578 | 581 | 1.9 | `logcat_for_analysis.md`, 13:23 |
| 2026-05-17 | Pixel 8 | 2D | not recorded | unknown | not recorded | 51 s | 228 | 231 | 3.5 | `logcat_for_analysis_2D.md`, 13:38. Only 4 windows |
| 2026-05-17 | Pixel 8 | ToF | not recorded | unknown | not recorded, looks warm | 128 s | 608 | 583 | 1.0 | `logcat_for_analysis_2D_delegate.md`, 13:44 |

What these show: inference takes most of the time in both modes, and heat about doubles it. The delegate is
unknown because each capture started after the app had logged it. Later tests on the same phone found that
NNAPI, the app's first choice then, runs this model on the CPU.

## The model alone

A test package ran the model without camera and ARCore. For the speed in the app, see above. Pixel 8, Android 16, charging, 2026-12-23, one run each.

| Model | Hardware | Median ms | p10 to p90 | Conditions |
| --- | --- | --- | --- | --- |
| `best_float32.tflite` (until 2026-12-23) | CPU, 1 to 6 threads | 266 to 268 | | |
| `best_float32.tflite` (until 2026-12-23) | GPU, **wrong result** | 42 to 55 | | No slowdown in 90 s |
| `yolov11n-640`, weights still 32 bits | GPU | 43 | 32 to 48 | 3 s after 1 s of warmup |
| `yolov11n-416`, weights still 32 bits | GPU | 35 | 27 to 44 | The same |
| `yolov11n-640` as in the app | GPU | 120 | 111 to 138 | Phone warm (thermal status 1), another app in front. The CPU was 5× slower than usual too. **Do not compare** |
| `yolov11n-416` as in the app | GPU | 97 | 80 to 102 | The same |
| `yolov26n-640` as in the app | GPU | 65 | 49 to 94 | The same |
| `yolov26n-416` as in the app | GPU | 71 | 64 to 102 | The same |

## Captures

The captures are in the repo root of the owner's machine, outside git. `logcat_for_analysis_3D_delegate.md`
is a copy of the `_2D_delegate` file.
