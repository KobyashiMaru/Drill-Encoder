#!/usr/bin/env python3
"""Writes the small models that the detector tests use instead of a pose model.

    python3 scripts/make_test_models.py        needs: pip install flatbuffers

They take the same image as the real models, [1, 640, 640, 3] or [1, 416, 416, 3], and copy its first color
values to the output without a change. So a test can write a person into the pixels of an image and knows what
the detector must find. The files are committed. Run this only to change them.
"""

import struct
from pathlib import Path

import flatbuffers

OUT = Path(__file__).resolve().parent.parent / "android_app/app/src/androidTest/assets"
MODELS = {"copy_56x8400.tflite": (640, [1, 56, 8400]),  # as the real models for 640
          "copy_56x3552.tflite": (416, [1, 56, 3552]),  # as the real models for 416
          "copy_10x10.tflite": (640, [1, 10, 10])}      # a model that does not fit
FLOAT32, INT32 = 0, 2  # TensorType
RESHAPE, SLICE = 22, 65  # BuiltinOperator


def table(b, fields):
    """A table from (slot, kind, value). Slots are the field numbers of tensorflow/lite/schema/schema.fbs."""
    b.StartObject(8)
    for slot, kind, value in fields:
        {"offset": lambda: b.PrependUOffsetTRelativeSlot(slot, value, 0),
         "int32": lambda: b.PrependInt32Slot(slot, value, 0),
         "uint32": lambda: b.PrependUint32Slot(slot, value, 0),
         "int8": lambda: b.PrependInt8Slot(slot, value, 0)}[kind]()
    return b.EndObject()


def ints(b, values):
    b.StartVector(4, len(values), 4)
    for value in reversed(values):
        b.PrependInt32(value)
    return b.EndVector()


def offsets(b, values):
    b.StartVector(4, len(values), 4)
    for value in reversed(values):
        b.PrependUOffsetTRelative(value)
    return b.EndVector()


def data(b, values):
    raw = struct.pack(f"<{len(values)}i", *values)
    b.StartVector(1, len(raw), 16)
    for byte in reversed(raw):
        b.PrependUint8(byte)
    return b.EndVector()


def model(side, shape):
    b = flatbuffers.Builder(1024)
    size = shape[1] * shape[2]
    # name, shape, type, constant content
    tensors = [("image", [1, side, side, 3], FLOAT32, None), ("flat_shape", [1], INT32, [side * side * 3]),
               ("flat", [side * side * 3], FLOAT32, None), ("begin", [1], INT32, [0]), ("size", [1], INT32, [size]),
               ("part", [size], FLOAT32, None), ("out_shape", [3], INT32, shape), ("output", shape, FLOAT32, None)]
    operators = [(0, [0, 1], [2]), (1, [2, 3, 4], [5]), (0, [5, 6], [7])]  # opcode, inputs, outputs

    # Buffer 0 is the empty one that every tensor without content points to
    buffers = [table(b, [])]
    built = []
    for name, dims, kind, content in tensors:
        index = 0
        if content is not None:
            index = len(buffers)
            buffers.append(table(b, [(0, "offset", data(b, content))]))
        text, dims = b.CreateString(name), ints(b, dims)
        built.append(table(b, [(0, "offset", dims), (1, "int8", kind), (2, "uint32", index), (3, "offset", text)]))
    ops = []
    for code, inputs, outputs in operators:
        inputs, outputs = ints(b, inputs), ints(b, outputs)
        ops.append(table(b, [(0, "uint32", code), (1, "offset", inputs), (2, "offset", outputs)]))
    parts = [offsets(b, built), ints(b, [0]), ints(b, [7]), offsets(b, ops)]
    graph = offsets(b, [table(b, [(i, "offset", part) for i, part in enumerate(parts)])])
    codes = offsets(b, [table(b, [(0, "int8", code), (2, "int32", 1), (3, "int32", code)]) for code in (RESHAPE, SLICE)])
    text = b.CreateString("Test model of Drill Encoder: copies the start of the image")
    all_buffers = offsets(b, buffers)
    root = table(b, [(0, "uint32", 3), (1, "offset", codes), (2, "offset", graph), (3, "offset", text),
                     (4, "offset", all_buffers)])
    b.Finish(root, file_identifier=b"TFL3")
    return bytes(b.Output())


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    for name, (side, shape) in MODELS.items():
        (OUT / name).write_bytes(model(side, shape))
        print(f"{name}: {(OUT / name).stat().st_size} bytes")
