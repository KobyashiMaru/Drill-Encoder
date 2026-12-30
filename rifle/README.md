# Rifle marking: set it up on a computer

The tools of the [rifle plan](../docs/plans/EXECUTION_PLAN_RIFLE.md): the marking tool (CVAT) and the scripts that train a
first model on drawings. So far they ran on one Mac with an Apple chip. Linux, Windows (WSL2) and NVIDIA cards were not tried.

**This repository is public. It holds code only.** Pictures, marks, model weights and the link to the album are in the
drill library, which is private.

## Before you start

- Docker, with Compose 2.24 or newer and 8 GB of memory for Docker.
- Python 3.12, git, and for the album also curl and ffmpeg.
- For drawing pictures: Blender (5.3 was used). If it is not in `/Applications`, set `BLENDER` to its program.
- The folder `Drill-Library`, next to this repository. Or set `DRILL_LIBRARY` to where it is.

## The drill library

It does not come with the repository. Copy it from the other computer, by disk or AirDrop:

| Folder | What it is | Needed for | Size |
| --- | --- | --- | --- |
| `README.md` | The link to the album | The download | |
| `album/` | The photos and videos | Marking | 11 GB |
| `rifle/data`, `rifle/names.csv`, `rifle/guide` | Marking pictures, file names in use, how to mark | Marking | |
| `rifle/drawn/` | The drawn pictures with detailed rifles, and their points | Training on drawings | 1 GB |
| `simulation/*.py` | The people, movements and places of the drawings | Drawing more pictures | under 1 MB |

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

If `rifle/drawn/` was copied from another computer, write its links and labels again, because a copy can lose the links:

```bash
../Drill-Library/env/bin/python rifle/drawn_set.py labels set1
```

A short training on the drawn pictures:

```bash
../Drill-Library/env/bin/python rifle/train.py n_first --weights ../Drill-Library/rifle/weights/yolo26n-pose.pt --data ../Drill-Library/rifle/drawn/set1 --device mps
```

`--device` is `mps` on an Apple chip, `0` for an NVIDIA card, `cpu` for neither. Large models need more memory than a
16 GB Mac has while CVAT runs. The model sees the pictures with 640 pixels on their longest side, half of their size. `--size 1280` keeps the
small parts, such as the bolt, but needs about 4 times the memory.

## Drawing pictures with rifles

[rifle_model.py](rifle_model.py) builds the 1903 part by part. [draw.py](draw.py) puts it into the hands of the drawn people, inside Blender.
[drawn_set.py](drawn_set.py) chooses what to draw and writes the labels. What is in the pictures: [the plan](../docs/plans/EXECUTION_PLAN_RIFLE.md#the-drawn-rifles).

Another set, named `set2` here, in three steps. `--seed` makes the pictures differ from those of `set1`:

```bash
../Drill-Library/env/bin/python rifle/drawn_set.py jobs set2 --seed 2 --each 300
```

```bash
../Drill-Library/env/bin/python rifle/drawn_set.py draw set2
```

```bash
../Drill-Library/env/bin/python rifle/drawn_set.py labels set2
```

Drawing goes on where it stopped when it is started again. On an M4, 8,100 pictures take about 70 minutes.
