# Rifle marking: set it up on a computer

The tools of the [rifle plan](../docs/plans/EXECUTION_PLAN_RIFLE.md): the marking tool (CVAT) and the scripts that train a
first model on drawings. So far they ran on one Mac with an Apple chip. Linux, Windows (WSL2) and NVIDIA cards were not tried.

**This repository is public. It holds code only.** Pictures, marks, model weights and the link to the album are in the
drill library, which is private.

## Before you start

- Docker, with Compose 2.24 or newer and 8 GB of memory for Docker.
- Python 3.12, git, and for the album also curl and ffmpeg.
- The folder `Drill-Library`, next to this repository. Or set `DRILL_LIBRARY` to where it is.

## The drill library

It does not come with the repository. Copy it from the other computer, by disk or AirDrop:

| Folder | What it is | Needed for | Size |
| --- | --- | --- | --- |
| `README.md` | The link to the album | The download | |
| `album/` | The photos and videos | Marking | 11 GB |
| `rifle/data`, `rifle/names.csv`, `rifle/guide` | Marking pictures, file names in use, how to mark | Marking | |
| `simulation/job_W*.pkl`, `simulation/out_W*` | The drawn pictures and their rifle | Training on drawings | 3 GB |

Without a copy of `album/`, `python rifle/download_album.py` fetches it. Copy `rifle/names.csv` first: without it,
131 of the 1,974 files get another name than on the first computer.

## Marking tool

```bash
sh rifle/setup_cvat.sh
```

It downloads CVAT 2.87.0 into the library and about 7 GB of Docker images, and starts it. Then make your account, and
open <http://localhost:8080>:

```bash
docker exec -it cvat_server bash -ic 'python3 ~/manage.py createsuperuser'
```

A new task:

1. **Labels:** choose the tab **Raw**, paste [cvat_labels.json](cvat_labels.json), press **Save**. This is the 3-point rifle
   (muzzle, bolt, butt) and the tag "unclear".
2. **Files:** put pictures or a video into `rifle/data/share/` of the library, then pick them under **Connected file share**.
3. **Advanced:** image quality 95.

How to mark is in [§5 of the plan](../docs/plans/EXECUTION_PLAN_RIFLE.md#5-how-to-mark).

**Tasks and marks do not travel with the folder.** CVAT keeps them inside Docker. Its menu of a task has **Backup Task**
to move one; this was not tried.

## Training

```bash
python3.12 -m venv ../Drill-Library/env
```

```bash
../Drill-Library/env/bin/pip install -r rifle/requirements.txt
```

The starting weights of Ultralytics (AGPL-3.0): `yolo26n-pose.pt` (8 MB), `m` (49 MB), `l` (57 MB), `x` (126 MB).

```bash
mkdir -p ../Drill-Library/rifle/weights
```

```bash
curl -L -o ../Drill-Library/rifle/weights/yolo26n-pose.pt https://github.com/ultralytics/assets/releases/download/v8.4.0/yolo26n-pose.pt
```

The drawn pictures with their 3 points, then a short training:

```bash
../Drill-Library/env/bin/python rifle/drawn_points.py W00 ../Drill-Library/rifle/data/drawn_trial
```

```bash
../Drill-Library/env/bin/python rifle/train.py n_first --weights ../Drill-Library/rifle/weights/yolo26n-pose.pt --data ../Drill-Library/rifle/data/drawn_trial --device mps
```

`--device` is `mps` on an Apple chip, `0` for an NVIDIA card, `cpu` for neither. Large models need more memory than a
16 GB Mac has while CVAT runs.
