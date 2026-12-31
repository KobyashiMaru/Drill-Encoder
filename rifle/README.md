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
| `album/` | The photos and videos | Marking | 13 GB |
| `rifle/data`, `rifle/names.csv`, `rifle/guide` | Marking pictures, file names in use, how to mark | Marking | |
| `rifle/drawn/` | The drawn pictures with detailed rifles, and their points | Training on drawings | 3 GB |
| `simulation/*.py` | The people, movements and places of the drawings | Drawing more pictures | under 1 MB |

Without a copy of `album/`, `python rifle/download_album.py` fetches it. Copy `rifle/names.csv` first: without it,
131 of the first 1,974 files get another name than on the first computer.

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
   (muzzle, bolt, butt), the 2-point saber (tip, guard) and the tag "unclear".
2. **Files:** put pictures or a video into `rifle/data/share/` of the library, then pick them under **Connected file share**.
3. **Advanced:** image quality 95.

**Pictures from the album** are picked by a script. It takes one picture of each scene, spreads them over the days, leaves out scenes without people, and shows and sends nothing.
It writes the pictures into the shared folder of step 2, and their names into `rifle/data/NAME.csv`. A day is written like 2026-01-31:

```bash
../Drill-Library/env/bin/python rifle/pick_frames.py NAME --days FIRST_DAY:LAST_DAY ANOTHER_DAY --count 150
```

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

A short training on the drawn pictures of `set1`. For all sets together, give `drawn/lengths` ([below](#drawing-pictures-with-rifles)):

```bash
../Drill-Library/env/bin/python rifle/train.py n_first --weights ../Drill-Library/rifle/weights/yolo26n-pose.pt --data ../Drill-Library/rifle/drawn/set1 --device mps
```

`--device` is `mps` on an Apple chip, `0` for an NVIDIA card, `cpu` for neither. Large models need more memory than a
16 GB Mac has while CVAT runs. The model sees the pictures with 640 pixels on their longest side, half of their size. `--size 1280` keeps the
small parts, such as the bolt, but needs about 4 times the memory.

## Drawing pictures with rifles

[rifle_model.py](rifle_model.py) builds the 1903 part by part, [m1_model.py](m1_model.py) the M1, [student_model.py](student_model.py) the Taiwanese student rifle, [saber_model.py](saber_model.py) the saber with its tassel,
and [saber_moves.py](saber_moves.py) knows how a saber is held and spun. [draw.py](draw.py) puts it into the hands of the drawn people, inside Blender.
[drawn_set.py](drawn_set.py) chooses what to draw and writes the labels. What is in the pictures: [the plan](../docs/plans/EXECUTION_PLAN_RIFLE.md#the-drawn-rifles).

Sets are added, not drawn again. Another one is made in three steps. This is `set2`, more of the 1903; `--seed` makes its pictures differ from those of `set1`:

```bash
../Drill-Library/env/bin/python rifle/drawn_set.py jobs set2 --seed 2 --each 100
```

```bash
../Drill-Library/env/bin/python rifle/drawn_set.py draw set2
```

```bash
../Drill-Library/env/bin/python rifle/drawn_set.py labels set2
```

Drawing goes on where it stopped when it is started again. On an M4, 8,100 pictures take about 60 to 70 minutes.

**The M1** is drawn with `--rifle M1`, half of them with a bayonet. This is how the set `m1` was made. `--with set1 set2` puts the pictures of those sets into the same training,
so that one model learns all rifles. They need their own labels first. The same command gives other pictures today: since then, only real M1s get a bayonet, replicas do not.

```bash
../Drill-Library/env/bin/python rifle/drawn_set.py jobs m1 --seed 3 --each 150 --rifle M1
```

```bash
../Drill-Library/env/bin/python rifle/drawn_set.py draw m1
```

```bash
../Drill-Library/env/bin/python rifle/drawn_set.py labels m1 --with set1 set2
```

**Student rifles, sabers and other lengths** are three more sets. `--rifle` takes one or more of `1903`, `M1`, `student` and `saber`, and `--long` the shortest and the longest rifle in meters:

```bash
../Drill-Library/env/bin/python rifle/drawn_set.py jobs student --seed 4 --each 150 --rifle student
```

```bash
../Drill-Library/env/bin/python rifle/drawn_set.py jobs saber --seed 5 --each 150 --rifle saber
```

```bash
../Drill-Library/env/bin/python rifle/drawn_set.py jobs lengths --seed 6 --each 100 --rifle 1903 M1 --long 0.9 1.4
```

After `draw` for each of them, `labels` for `student` and `saber`, and last this. Then `drawn/lengths` trains on all six sets:

```bash
../Drill-Library/env/bin/python rifle/drawn_set.py labels lengths --with set1 m1 set2 student saber
```

A rifle is class 0, a saber class 1. Both have three points in the files, because a model needs the same number for all: the third of a saber is empty. [score.py](score.py) counts rifles and sabers apart.

The places of the points are in `points()` of [rifle_model.py](rifle_model.py), and for sabers of [saber_model.py](saber_model.py). After a change there, this works them out again for pictures that are drawn
already, in about 2 minutes for 8,100. After it, write the labels again with the `labels` command:

```bash
../Drill-Library/env/bin/python rifle/drawn_set.py points set1
```
