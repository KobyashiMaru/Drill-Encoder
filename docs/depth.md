# Depth and 3D positions

`BodyMeasureEngine` turns a 2D keypoint and an ARCore depth image into a 3D position. `DepthSampler` finds
the depth, and `BodyDepth` decides whether it can be right. Code: the three files of these names in
`android_app/app/src/main/java/com/example/drillencoder/`.

## Unprojection

```text
X = (u - cx) * Z / fx      Y = (v - cy) * Z / fy      Z = depth in meters
```

`cx, cy, fx, fy` come from `frame.camera.imageIntrinsics`, read again for each frame. `(u, v)` are pixels
of the **intrinsics image** (its own `imageDimensions`, not the screen and not the 640×640 model input).

The depth image shows less than the camera image. On a Pixel 8 the camera image is 640×480 and the depth image
160×90, which is the middle 75% of the height. So the lookup asks ARCore for the place, with
`transformCoordinates2d` from `IMAGE_NORMALIZED` to `TEXTURE_NORMALIZED`, as Google's
[depth guide](https://developers.google.com/ar/develop/java/depth/developer-guide) does. A joint outside the depth
image has no depth. With the phone in landscape that can be the head or the feet, so leave some space above
and below the person. Before 2026-12-23 the app scaled the point directly and read up to 19 cm beside the joint at
2 m ([plan](plans/EXECUTION_PLAN_DEPTH_TRUST.md)).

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

In the 2026-05-17 captures 0 to 8% of the lookups failed once there was depth. Before that all of them fail. A lookup
that succeeds can still be meters off, so each depth also has to fit the body.

## Which depth to believe

ARCore rates each depth pixel from 0 to 255 and suggests to drop those below 128
([Frame](https://developers.google.com/ar/reference/java/com/google/ar/core/Frame), checked 2026-12-23). Soon after the
phone starts to move, and when it moves fast, nearly all ratings are 0, and the joints of one person were up to 10 m
apart. A single low rating means little, though: many of those pixels are right. So `BodyMeasureEngine.measurePerson`
judges the whole body:

1. The rating of a joint is the median of the 3×3 window in the confidence image (`DepthSampler.getConfidence`).
2. The body is at the median distance of the joints rated 128 or more. With fewer than 3 of them
   (`MIN_TRUSTED_JOINTS`) nobody knows where the body is, and all its joints stay without depth.
3. A joint more than 1 m (`MAX_REACH`) from the body has no depth. It hit the background or something in front.
4. Nobody has depth when the depth image is more than 1 s old (`MAX_AGE_NS`), see
   [below](#the-phone-has-to-move).

On recordings from a Pixel 8 (393 pictures, 2026-12-23) this cut the joints that are more than 1 m off from 3.5% to 0.8%.
The price is high: only 54% of the joints keep a depth. The rating and the fit cost 28% of them, and the age the rest.

## The phone has to move

ARCore works out depth from pictures taken at different places, so there is none until the phone has moved.
Only a phone with a time-of-flight sensor has depth while it stands still
([ARCore: depth](https://developers.google.com/ar/develop/depth)). Google lists the Pixel 8 with depth support
and without such a sensor ([devices](https://developers.google.com/ar/devices)), so the menu name "ToF" does not
fit it.

Seen on a Pixel 8 on 2026-12-23: 100% of the lookups failed for the 60 s in which the phone stood still. When
ARCore began to log `motion_stereo` errors, a sign that it was working on depth, that fell to 0 to 1% within
2 s. In a run with the phone moving, the first good second came about 20 s after the start, long after the 4 s
of the [startup](#startup). See [TD-21](tech_debt.md).

A phone that moved and then stands still keeps its last depth image. ARCore repeats it with each frame, shifted to
the camera's position, and its timestamp stays the same. On a stand it was the same image for 30 s, and in a hand held
still there was none new for 20 s. A person who moves then would get the distance of what was there before, so the app
drops depth that is more than 1 s old. **On a Pixel 8 there is no 3D while the phone is still**, so none on a stand.

## Startup

ARCore needs a moment, and movement, before it gives valid depth. `Warmup.isDone` looks at five
zones of 51×51 px: the center and the four corners. A zone is valid when more than 40% of its pixels
have depth. Warmup passes with a valid center and at least two valid corners.

The wormhole animation covers this time. It lasts 3 s and stays until warmup passes. After 4 s it is
hidden anyway, so that a dark or empty scene, or a phone that stands still, does not block the app.

`acquireCameraImage` and `acquireRawDepthImage16Bits` throw `NotYetAvailableException` in the first
frames. That is normal and must not be logged as an error.

ARCore has no API for a focus point, so ToF mode has no touch-to-focus. It uses `FocusMode.AUTO`.
