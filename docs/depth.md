# Depth and 3D positions

`BodyMeasureEngine` turns a 2D keypoint and an ARCore depth image into a 3D position. `DepthSampler` finds
the depth. Code: `BodyMeasureEngine.kt` and `DepthSampler.kt` in
`android_app/app/src/main/java/com/example/drillencoder/`.

## Unprojection

```text
X = (u - cx) * Z / fx      Y = (v - cy) * Z / fy      Z = depth in meters
```

`cx, cy, fx, fy` come from `frame.camera.imageIntrinsics`, read again for each frame. `(u, v)` are pixels
of the **intrinsics image** (its own `imageDimensions`, not the screen and not the 640×640 model input).
The depth image is smaller, so the same normalized keypoint is scaled a second time for the depth lookup.
Commits `70b98ee` and `c9db00a` fixed errors in this scaling.

## The depth image

The session uses `RAW_DEPTH_ONLY`: unsmoothed, and 0 where there is no measurement. The app filters it
itself, so it needs to know which pixels are really missing.

`acquireRawDepthImage16Bits` gives millimeters in all 16 bits, up to 65,535
([ARCore reference](https://developers.google.com/ar/reference/java/com/google/ar/core/Frame), checked
2026-12-23). The value is unsigned, and a Kotlin `Short` is not, so read it only through
`DepthSampler.millimeters`. The older `acquireRawDepthImage` had 13 bits. Masking to 13 bits here makes a
background at 10 m read as 1.8 m, which happened until 2026-12-23.

## Lookup

1. `DepthSampler.getSmoothedDepth`: the median of the valid pixels in a 3×3 window.
2. If the window is empty, `DepthSampler.getSpiralDepth` walks outward and returns the first valid pixel. It takes a
   single raw pixel, because speed matters more than stability in the fallback. It goes 7 px
   to each side (`SPIRAL_RADIUS`), about 10 to 12 cm at 2 m. A wider search would recover little and could
   return another body part or the background ([plan](plans/EXECUTION_PLAN_DEPTH_FIXES.md)).
3. If that fails too, `get3DJointPosition` returns `null`. The joint then keeps the default `(0, 0, 0)`,
   not its last valid position ([TD-3](tech_debt.md)).

In the 2026-05-17 captures 0 to 8% of the lookups failed once the sensor was running. In the first seconds
after the start all of them can fail, because there is no depth yet.

## Startup

The sensor needs a moment before it gives valid depth. `MainActivity.checkRobustWarmup` looks at five
zones of 51×51 px: the center and the four corners. A zone is valid when more than 40% of its pixels
have depth. Warmup passes with a valid center and at least two valid corners.

The wormhole animation covers this time. It lasts 3 s and stays until warmup passes. After 4 s it is
hidden anyway, so that a dark or empty scene does not block the app.

`acquireCameraImage` and `acquireRawDepthImage16Bits` throw `NotYetAvailableException` in the first
frames. That is normal and must not be logged as an error.

ARCore has no API for a focus point, so ToF mode has no touch-to-focus. It uses `FocusMode.AUTO`.
