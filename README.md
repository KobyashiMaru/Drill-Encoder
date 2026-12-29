# Drill-Encoder
This is a side project for pose detection

## Speed

Inferences per second (IPS) in ToF mode on a Pixel 8, 2026-12-23. Each run started with the battery at 36.3 to 36.4 °C.
30 is the most that the ARCore camera delivers.

| Model | IPS |
| --- | --- |
| `yolov11n-640` | 25.6 |
| `yolov11n-416` | 29.8 |
| `yolov26n-640` | 24.5 |
| `yolov26n-416` | 29.2 |

After 10 minutes the phone is hot and `yolov11n-640` still gives about 17. Conditions and all runs:
[docs/benchmarks.md](docs/benchmarks.md).

### Joint angles: speed and battery temperature

**Since v0.3.0 the app shows joint angles** in [Pure-Vision mode](docs/pure_vision.md), with the first three solutions of this table. It takes at most 15 pictures per second, to stay cool. Its speed in the app is not measured on a phone yet. The table is the
comparison before the choice, in a separate test app without that limit on the same phone, 2026-12-28. IPS counts how many pictures per second get their angles.

![Angles per second and battery temperature over 30 minutes for a small and a large HRNet](docs/reports/img/half_hour.png)

All solutions, 10 minutes each, started with the phone's skin at 33 °C:

| Solution | Angles within 10°, two real athletes | IPS, start → after 10 min | Battery, start → after 10 min |
| --- | --- | --- | --- |
| **Large HRNet + transformer** | **63%** | 22.8 → 20.8 | 30.9 → 36.9 °C |
| Small HRNet + transformer | 62% | 23.9 → 24.8 | 31.2 → 35.2 °C |
| YOLO + transformer | 60% | not measured | not measured |
| YOLO + CNN | 58% | 21.9 → 21.2 | 31.2 → 36.6 °C |
| YOLO + angle network | 55% | 20.9 → 22.4 | 29.1 → 35.3 °C |
| Large HRNet + JAR | 52% | 22.8 → 20.9 | 31.2 → 36.9 °C |
| YOLO + floor | 44% | 23.9 → 20.7 | 31.2 → 37.2 °C |
| YOLO + sensors | not measured, 21% on drawings | 22.8 → 21.6 | 31.4 → 36.6 °C |

The transformers are those of the new training from 2026-12-28. Their speed was measured with the transformers from before, which are equally fast ([newer results](docs/model_benchmark.md#results)).
The phone was plugged in and also a Wi-Fi hotspot, which makes it a little warmer than usual. Plots of all solutions, power and memory:
[benchmark report](docs/reports/BENCHMARK_2026-12-27.md).

## Where to go

- Set up and run the app: [android_app/README.md](android_app/README.md)
- How it works: [docs/architecture.md](docs/architecture.md), and the joint angles: [docs/pure_vision.md](docs/pure_vision.md)
- Models of others in the app, and their licences: [THIRD_PARTY.md](THIRD_PARTY.md)
- Status and next steps: [ROADMAP.md](ROADMAP.md)
- Working on it with an AI agent: [CLAUDE.md](CLAUDE.md)
