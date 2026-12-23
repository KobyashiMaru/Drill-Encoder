#!/usr/bin/env python3
"""Writes the four pose models of the app from the official Ultralytics weights.

    uv run --python 3.12 --with litert-torch==0.12.0 --with ultralytics==8.4.254 \\
        python scripts/export_models.py <folder with yolo11n-pose.pt and yolo26n-pose.pt>

The weights: https://github.com/ultralytics/assets/releases/tag/v8.4.0. The packages take about 1.5 GB, so
they are not part of the app's setup. The .tflite files are committed. Run this only to change them.

What matters for the GPU of a Pixel 8, all of it measured:

- The attention block must become BATCH_MATMUL with two heads at once, as this converter does. As
  FULLY_CONNECTED with two computed inputs, or one head at a time, the GPU gives a wrong result without
  an error. After a change here, run GpuResultTest on the phone.
- The number of candidates must divide by 4 on every level. With 169 of them, as in a plain 416 export, the
  first start takes 100 s. So the last level is filled up to 172 with candidates that score 0.
- The fill of a PAD is always 0 on the GPU, whatever the model says. So the score is multiplied by 0 there.

All coordinates are 0..1 of the picture, never pixels.

Input: [1, size, size, 3], RGB, 0..1. Output: [1, 56, candidates], see PoseDecoder.kt.
"""

import sys
import types
from pathlib import Path

import numpy as np
import torch
from ultralytics import YOLO

ASSETS = Path(__file__).resolve().parent.parent / "android_app/app/src/main/assets"
MODELS = {"yolov11n": "yolo11n-pose.pt", "yolov26n": "yolo26n-pose.pt"}
SIZES = (640, 416)


def decode(head, maps):
    """What the pose heads of Ultralytics do after their convolutions, filled up and with results from 0 to 1."""
    parts = head.one2many

    def join(levels, values):
        flat = [t.reshape(1, values, -1) for t in levels]
        return torch.cat([torch.nn.functional.pad(t, (0, -t.shape[2] % 4)) if t.shape[2] % 4 else t for t in flat], 2)

    def constant(make):  # make(cells) gives [values, cells, cells] for a level of cells x cells
        levels = [make(x.shape[-1]).float() for x in maps]
        return join(levels, levels[0].shape[0])

    def positions(cells):
        y, x = torch.meshgrid(torch.arange(cells), torch.arange(cells), indexing="ij")
        return torch.stack((x, y))

    cell = constant(positions)
    share = constant(lambda cells: torch.full((1, cells, cells), 1 / cells))
    real = constant(lambda cells: torch.ones(1, cells, cells))

    box = join([part(x) for part, x in zip(parts["box_head"], maps)], 4 * head.reg_max)
    if head.reg_max > 1:  # YOLO11: each side is the mean of a distribution over 16 lengths
        box = head.dfl(box)
    start, end = box.split(2, 1)
    score = join([part(x) for part, x in zip(parts["cls_head"], maps)], 1).sigmoid() * real

    points, scale, offset = [part(x) for part, x in zip(parts["pose_head"], maps)], 2, 0
    if "kpts_head" in parts:  # YOLO26
        points, scale, offset = [part(x) for part, x in zip(parts["kpts_head"], points)], 1, 0.5
    xy, sure = join(points, 51).reshape(1, 17, 3, -1).split((2, 1), 2)
    points = torch.cat(((xy * scale + (cell + offset)[:, None]) * share[:, None], sure.sigmoid()), 2)
    return torch.cat((((end - start) / 2 + cell + 0.5) * share, (start + end) * share, score, points.reshape(1, 51, -1)), 1)


class Export(torch.nn.Module):
    """Takes the picture as Android has it, with the colors last."""

    def __init__(self, weights):
        super().__init__()
        self.model = YOLO(weights).model.eval()
        self.head = self.model.model[-1]
        self.head.end2end = False  # one row per candidate, so that both families need the same decoder
        self.model.fuse()

    def original(self, picture):
        """What Ultralytics gives, for comparison."""
        y = self.model(picture.permute(0, 3, 1, 2))[0].clone()
        pixels = [r for r in range(56) if r < 4 or (r > 4 and (r - 5) % 3 != 2)]
        y[:, pixels] /= picture.shape[1]
        return y

    def forward(self, picture):
        self.head.forward = types.MethodType(decode, self.head)
        try:
            return self.model(picture.permute(0, 3, 1, 2))
        finally:
            del self.head.forward


def halve(path):
    """Stores the weights with 16 bits. The GPU calculates with 16 bits anyway."""
    from litert_quantizer import qtyping, quantizer

    recipe = quantizer.Quantizer(str(path))
    weights = qtyping.TensorQuantizationConfig(num_bits=16, dtype=qtyping.TensorDataType.FLOAT)
    recipe.update_quantization_recipe(
        regex=".*", operation_name=qtyping.TFLOperationName.ALL_SUPPORTED, algorithm_key="float_casting",
        op_config=qtyping.OpQuantizationConfig(weight_tensor_config=weights, explicit_dequantize=True,
                                               compute_precision=qtyping.ComputePrecision.FLOAT))
    model = recipe.quantize().quantized_model
    path.write_bytes(model)


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    import litert_torch
    from ai_edge_litert.interpreter import Interpreter

    for name, weights in MODELS.items():
        for size in SIZES:
            picture = torch.rand(1, size, size, 3)
            with torch.no_grad():
                model = Export(Path(sys.argv[1]) / weights).eval()
                expected = model.original(picture).numpy()
                path = ASSETS / f"{name}-{size}.tflite"
                litert_torch.convert(model, (picture,)).export(str(path))
            halve(path)
            interpreter = Interpreter(str(path))
            interpreter.allocate_tensors()
            interpreter.set_tensor(interpreter.get_input_details()[0]["index"], picture.numpy())
            interpreter.invoke()
            exported = interpreter.get_tensor(interpreter.get_output_details()[0]["index"])
            count = expected.shape[2]
            print(f"{path.name}: {path.stat().st_size / 1e6:.1f} MB, output {list(exported.shape)}, largest difference "
                  f"from Ultralytics: {np.abs(exported[..., :count] - expected).max():.1e}, "
                  f"highest score of the fill: {exported[0, 4, count:].max(initial=0)}", flush=True)


if __name__ == "__main__":
    main()
