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

## Where to go

- Set up and run the app: [android_app/README.md](android_app/README.md)
- How it works: [docs/architecture.md](docs/architecture.md)
- Status and next steps: [ROADMAP.md](ROADMAP.md)
- Working on it with an AI agent: [CLAUDE.md](CLAUDE.md)
