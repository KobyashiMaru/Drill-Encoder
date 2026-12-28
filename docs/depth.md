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
apart. A single low rating means little, though: many of those pixels are right. A high one can mislead too, when the joint
landed on a close object. So `BodyMeasureEngine.measurePerson` judges the whole body:

1. The rating of a joint is the median of the 3×3 window in the confidence image (`DepthSampler.getConfidence`).
2. The body is at the median distance of the joints rated 64 or more (`TRUSTED_RATING`). With fewer than 3 of them
   (`MIN_TRUSTED_JOINTS`) nobody knows where the body is, and all its joints stay without depth.
3. That distance has to match the size of the person in the picture (`BodyDepth.distanceBySize`). The torso, 44 cm on an
   adult, and each thigh and shin, 42 cm, give a rough distance without any depth. The shortest one counts, because a
   part that points at the camera looks shorter, never longer. When none of them is visible, for example behind a table, the
   shoulders (36 cm) and the upper arms (29 cm) count. Below 0.5 or above 1.5 times that distance the person has no depth, and
   also when no part is visible.
4. A joint more than 1 m (`MAX_REACH`) from the body has no depth. It hit the background or something in front.
5. Nobody has depth when the depth image is more than 1 s old (`MAX_AGE_NS`), see
   [below](#the-phone-has-to-move).

How many people get a distance from depth that is not old, on recordings from a Pixel 8 (2026-12-24,
[plan](plans/EXECUTION_PLAN_BODY_SIZE.md)). "Off" differs by more than 30% from the size of the torso:

| Distance | People | With 128 and no size check | Off | Today | Off |
| --- | --- | --- | --- | --- | --- |
| 2 to 3 m | 322 | 71% | 2 of 214 | 76% | 0 of 230 |
| 4 to 5 m | 291 | 22% | 3 of 64 | 56% | 0 of 162 |
| over 5 m | 537 | 5% | 17 of 28 | 11% | 0 of 57 |

"Off" is judged by nearly the same measure as the check uses, so it does not prove that the distances are right. The numbers above
4 m come from one scene.

A later recording has a reference that does not come from the body: chairs on a floor with 50 cm tiles
([findings](plans/EXECUTION_PLAN_BODY_SIZE.md#8-findings-on-the-phone-s3-first-recording)). Two people sat one behind the other, each
partly hidden by a chair. The one in front, 2 to 3.5 m away, has a distance in 71% of the pictures, and 315 of 317 are right to 0.5 m.
The one behind has one in 69%, and 283 of 325 are right. Many of the others are the distance of the person in front
([TD-28](tech_debt.md)).

A person who stood in full view was checked against the place of the feet on the floor
([findings](plans/EXECUTION_PLAN_BODY_SIZE.md#9-findings-on-the-phone-s3-second-recording)). At 3.4 to 4.4 m half of the pictures have a
distance, and all 92 are right to 0.4 m. At 4.4 to 5.6 m it is 73%, typically 25 cm too short, and 49 of 66 are right to 0.4 m.

## The phone has to move

ARCore works out depth from pictures taken at different places, so there is none until the phone has moved.
Only a phone with a time-of-flight sensor that ARCore can use has depth while it stands still
([ARCore: depth](https://developers.google.com/ar/develop/depth)). Google lists the Pixel 8 with depth support
and without such a sensor ([devices](https://developers.google.com/ar/devices)), so the menu name "ToF" does not
fit it. Its [autofocus laser](#the-autofocus-laser) does not count.

Seen on a Pixel 8 on 2026-12-23: 100% of the lookups failed for the 60 s in which the phone stood still. When
ARCore began to log `motion_stereo` errors, a sign that it was working on depth, that fell to 0 to 1% within
2 s. In a run with the phone moving, the first good second came about 20 s after the start, long after the 4 s
of the [startup](#startup). See [TD-21](tech_debt.md).

A phone that moved and then stands still keeps its last depth image. ARCore repeats it with each frame, shifted to
the camera's position, and its timestamp stays the same. On a stand it was the same image for 30 s, and in a hand held
still there was none new for 20 s. A person who moves then would get the distance of what was there before, so the app
drops depth that is more than 1 s old. **On a Pixel 8 there is no 3D while the phone is still**, so none on a stand.

### The autofocus laser

The Pixel 8 does have a time-of-flight sensor, a VL53L1 for the autofocus. Its driver, `stmvl53l1`, runs on the phone
(checked 2026-12-24). It is a rangefinder, not a depth camera: up to 4 m, in a cone of 27°
([VL53L1X](https://www.st.com/en/imaging-and-photonics-solutions/vl53l1x.html)), without a depth image that has a value for each
joint. Android does not list it as a sensor.

Google does not document it, but an app can read it: with `com.google.pixel.experimental2023.rangingDistanceEnabled` set to 1 in the
camera request, each camera result has a `rangingDistance` in millimeters, and 8191 means no target. Two test apps on a Pixel 8
(2026-12-24, wall distances from a tape) show why it does not help here:

- **It reaches about 1 m.** Every take began and ended with a hand in front of the camera, so the laser worked in all of them.

  | Target | Pictures with a value | Laser |
  | --- | --- | --- |
  | wall at 0.3, 0.5, 0.8, 1.0 m | all of 77 | 0.32, 0.51, 0.78, 0.98 m |
  | dark tiles at 1.5 m | 2 of 15 | 1.48, 1.50 m |
  | dark tiles at 2 m, glass at 3 m | 0 of 22 | none |
  | person in a dark shirt, standing at about 1 to 2 m | 0 of 170 | none |

  In three recordings of a person walking away, the last value was 1.03 to 1.11 m. A plain white wall beyond 1 m is still open.
- **It can stop when the phone is hot.** Seen once: at a skin temperature of 43 °C it repeated its last value for more than 5 minutes, without
  an error. At 41 °C it worked again.
- **It is not available with ARCore.** `Frame.getImageMetadata` does not have it. With a shared camera it is there until ARCore
  starts and sends its own camera request, and then never again. Single requests between those of ARCore gave values
  such as 0.02 m for a scene at 2 to 3 m, and the autofocus stopped.

### Phase detection

The main camera of the Pixel 8 can give an app its raw phase detection data (checked 2026-12-24): physical camera 2, the hidden
format `RAW_DEPTH10` (`0x1003`), 4080x768 at up to 30 pictures per second. Even and odd columns are two views through the two halves
of the lens, and the shift between them depends on the distance. Google does not document it, and it was not tried together with ARCore.

It covers the whole picture, but **it is too coarse for joints**. Measured in one room, with a handheld phone and without a person:

- The shift changes by 1.36 view pixels per 1/m (38 pairs of pictures with a different focus).
- Between two pictures it jitters by 0.06 to 0.12 pixels, for blocks of 192 and 96 pixels of the 12 MP picture. That is 4 to 9 cm
  of depth at 1 m, 16 to 35 cm at 2 m and 36 to 79 cm at 3 m. The worst 10% are off by more than a meter at 2 m.
- 25 to 30% of the picture had enough detail to compare. A plain wall and dark areas had none.

### When ARCore trusts its depth

The Pixel 8 has no depth camera: its camera system lists no `DEPTH_OUTPUT` capability. So ARCore
compares pictures from different places. This works only while those pictures differ enough, but not too much. Share of the depth
pixels rated 128 or more, in one room, from pictures with new depth (269 pictures, 2026-12-24):

| Condition | Good | Bad |
| --- | --- | --- |
| Phone turns | below 20° per second: 38 to 40% | 20 to 35°: 6%. Above 35°: 2% |
| Phone moves | 4 to 14 cm per second: 39 to 41% | below 2 cm: 19%. Above 25 cm: 2% |
| Surface at 1.5 to 2.5 m | with structure: 65% | plain, such as a wall or a dark shirt: 31 to 37% |
| Time since the first depth | after 12 s: 38 to 51% | first 3 s: 17% (6 pictures) |

Fast turns did the same in front of a flat screen on a desk: from 53 to 59% down to 13 to 16%. A person who moves did not lower
the ratings: 52% around the person, as with a person who sat still. The conditions are not fully independent, because a phone that
moves fast mostly turns fast too.

Two things that do not help or hurt (2026-12-24):

- **Two cameras are not possible.** ARCore 1.52 offers 9 camera setups on a Pixel 8, none of them with two cameras
  ([StereoCameraUsage](https://developers.google.com/ar/reference/java/com/google/ar/core/CameraConfig.StereoCameraUsage)) or with a
  depth sensor. Comparing the two
  pictures without ARCore would work while the phone stands still, but the wide and the ultrawide camera are only 17 mm apart and
  roughly synchronized. Calculated, not measured: half a pixel of matching error at full ultrawide resolution is 8 cm of depth at 2 m
  and 17 cm at 3 m.
- **The pose model does not lower the ratings.** In front of a desk ARCore trusted 58% of its depth with the model running, and 53%
  and 62% in the steps before and after without it. The rate of new depth images did not drop either.

A good rating is no guarantee. On a laptop of known size the screen was right to 1 cm, but the pixels of the keyboard rated 128
or more were about 11 cm too far away, at 0.6 m.

## Startup

ARCore needs a moment, and movement, before it gives valid depth. `Warmup.isDone` looks at five
zones of 51×51 px: the center and the four corners. A zone is valid when more than 40% of its pixels
have depth. Warmup passes with a valid center and at least two valid corners.

The wormhole animation covers this time. It lasts 3 s and stays until warmup passes. After 4 s it is
hidden anyway, so that a dark or empty scene, or a phone that stands still, does not block the app.

`acquireCameraImage` and `acquireRawDepthImage16Bits` throw `NotYetAvailableException` in the first
frames. That is normal and must not be logged as an error.

ARCore has no API for a focus point, so ToF mode has no touch-to-focus. It uses `FocusMode.AUTO`.
