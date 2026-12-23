# IPS v3: GPU, overlapping frames and four models

> **Status (2026-12-23):** approved by the owner on 2026-12-23 ("Do strategy 1 and strategy 2, add yolov26n-pose, do
> strategy 3 but let users decide"). Done and committed, not pushed. The goal is reached in ToF mode: 24 to 30 IPS from
> a cool start, 16 to 19 on a hot phone ([benchmarks](../benchmarks.md)).
> **Branch:** `IPS_improvement_dev` at `1fc829e`.
> **Replaces:** [IPS optimization v2](IPS_optimization_plan_v2.md).
> **Fixes:** TD-5 and TD-17 in [tech debt](../tech_debt.md), and the detector's part of TD-16.

## 1. Goal

At least 15 inferences per second (IPS) on a Pixel 8, with a skeleton that is as good as today's.

Done when:

1. The menu "Model Name" offers `yolov11n-640`, `yolov11n-416`, `yolov26n-640` and `yolov26n-416`.
2. All four run completely on the GPU, and give the same people as on the CPU.
3. A run on the Pixel 8 for each model is in [benchmarks](../benchmarks.md).

## 2. Evidence

Measured on a Pixel 8 with Android 16 on 2026-12-23, with the two model files of `1fc829e`. A test package ran them alone:
no camera, no ARCore. One run each.

| Setup | Median ms | Note |
| --- | --- | --- |
| `NnApiDelegate()`, as in the app | 267 | The log shows 521 of 531 operations on XNNPACK, which is the CPU |
| CPU, 1 to 6 threads | 266 to 268 | Always one busy core |
| NNAPI, only the `google-edgetpu` device | fails | `ANEURALNETWORKS_OP_FAILED` while compiling |
| GPU, FP32 file | 42 to 55 | All 531 operations. No slowdown in 90 s |
| GPU, FP16 file | 58 | |

- **The GPU result is wrong.** On 14 pictures in which the CPU finds a person, the GPU finds none in 5, and sure joints are
  4 to 47 px away on average (picture of 480x640).
- **Where:** with the model cut off after operation 271 the two differ by 1.3%, after operation 284 by 80%. Between them is
  the attention block, which the export turned into `FULLY_CONNECTED` with two computed inputs.
- **The export is also wasteful:** one depthwise convolution became 128 separate ones.
- **Starting the GPU** takes 4 to 13 s, and 0.2 s with a cache of the compiled programs.
- **Preparing the image** takes 28 ms today, and 6.6 ms with reused buffers. Color conversion takes 20 ms on the GL thread.
- **ARCore gives about 30 pictures per second.** When the stages run one after another, each round ends in a wait for the next
  picture. So overlap matters now, which v2 had dropped.
- **Google's current TPU kit** lists only Tensor G5 and G6
  ([Tensor SDK](https://developers.google.com/edge/litert/next/tensor-sdk)). The Pixel 8 has a G3.

### Found while exporting

Also on the Pixel 8. "Error" is the relative difference between the GPU and the CPU over the whole output of one photo.

| Variant | Error | Note |
| --- | --- | --- |
| Attention one head at a time | 66% in the block | People lost, joints up to 56 px off |
| Attention as Ultralytics writes it, both heads at once | 0.5% in the block | Used |
| `yolov11n-416` with 169 candidates on the last level | 0.3% | The first start takes 98 s |
| The same, filled up to 172 | 0.3% | 3.6 s. But the GPU fills with 0, so the score of the fill was 0.5: a made-up person. Now multiplied by 0 |
| Candidates in dimension 1 instead of the last | 0.4% | Slower: 58 to 75 ms instead of 34 to 40 ms |
| **The four files in the app** | **0.3 to 0.6%** | 3.6 to 8 s for the first start |

### Checked with the final files

On 8 photos of people, the GPU of the Pixel 8 against its CPU, 2026-12-23. "Sure" joints have a confidence above 0.5.

| Model | People found by both | Sure joints | Mean px | Worst px | Start with cache |
| --- | --- | --- | --- | --- | --- |
| `yolov11n-640` | 17 of 17 | 173 | 0.98 | 12.5 | 0.9 s |
| `yolov11n-416` | 18 of 18 | 172 | 0.46 | 2.7 | 0.4 s |
| `yolov26n-640` | 16 of 16 | 170 | 0.38 | 3.3 | 0.5 s |
| `yolov26n-416` | 17 of 17 | 173 | 0.57 | 5.3 | 0.4 s |

The GPU found nobody extra. Pixels are those of a 480x640 picture. The mean is within the 2 px of step S2,
single joints are not. The likely reason is that the GPU calculates with 16 bits.

## 3. The change

| Step | Change | Check |
| --- | --- | --- |
| S1 | `scripts/export_models.py` writes the four models from the official Ultralytics weights, with an attention block that the GPU computes correctly, and coordinates that are always 0..1 | On the Mac each file gives the same people as PyTorch |
| S2 | Compare the CPU and the GPU on the phone | Same people. Joints within 2 px |
| S3 | Menu, `MODEL_TYPE` and `MainActivity` use the four names. The two old files leave the app; git keeps them | Gate and start screen tests |
| S4 | `YoloDetector`: GPU with cache, then CPU. Any input size. Reused buffers. `close()` | Component tests |
| S5 | `PoseDecoder`: any number of candidates. No guessing of pixels | Unit tests |
| S6 | ToF mode: the model loads on its own thread. Color conversion and preparation run on a second thread while the GPU works on the picture before | Profiler: IPS is about 1000 / the slowest stage |
| S7 | Docs, benchmarks, device check | Gate, `device_check.py --phone` |

`INFERENCE_METHOD` and `MODEL_TYPE` keep their names. The **values** of `MODEL_TYPE` change, as asked for. `Person`,
`Keypoint` and `get3DJointPosition` do not change.

## 4. Decisions

- **Weights:** the `.pt` files behind the old models are not on the owner's Mac. Their metadata names `coco8-pose` as
  training data, a demo set of 8 pictures, so they are at best a slight change of the official ones. The new models use the
  official weights.
- **YOLO26 without its built-in selection:** the NMS-free output needs a top-k step, which does not suit the GPU. The export
  uses the head that gives one row per candidate, so both families share `PoseDecoder`.
- **The 2D mode keeps its sequence.** It gets the GPU and the faster preparation, but no overlap, because it will be
  [rebuilt](../tech_debt.md#the-2d-mode).

## 5. Blast radius and not covered

- Other phones: a GPU that cannot take the model falls back to the CPU. A GPU that computes a wrong result is only caught by
  the comparison test, which has to run on that phone.
- Accuracy on drills, and at a distance with 416, is not measured. That needs pictures with known joints.
- YOLO weights are AGPL-3.0, as before. A closed app needs a license from Ultralytics.
