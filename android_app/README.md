# Drill Encoder Android App

This is an Android application that detects human poses, draws the skeleton on the camera feed, and measures: 3D joints in ToF mode, joint angles in Pure-Vision mode.

## Prerequisites

- Android Studio
- Android Device (Developer mode enabled)

## Setup

1.  Open this folder (`android_app`) in Android Studio.
2.  Sync Gradle project.
3.  Connect your Android device.
4.  Run the app.

## Model

First pick the mode, then the model.

**Pure Vision** measures the angles of elbows, shoulders, hips and knees of one person, from the camera alone. Put the phone on a stand, about 1.3 m high, with the whole person in the picture. The view from the
side works best. A dash means that the angle is not sure enough. The models are `Large HRNet + Transformer` (the most exact), `Small HRNet + Transformer` (stays coolest) and
`YOLO Pose + Transformer`. See [pure vision](../docs/pure_vision.md).

**ToF** offers four models: `yolov11n-640`, `yolov11n-416`, `yolov26n-640` and `yolov26n-416`. The number is the
width and height of the input: 416 is faster, 640 sees people who are further away. The files are in
`app/src/main/assets/`. See [inference](../docs/inference.md).

The first start of each model takes a few seconds, while the phone prepares it for its GPU.

## Troubleshooting

- If the app crashes on launch, check the Logcat for errors.
- Ensure Camera permissions are granted.
- If the model fails to load, verify the file name in `MainActivity.kt` or `Solution.kt` matches the asset file.




## System Requirements

To ensure optimal performance and functionality, particularly for the **ToF (Time-of-Flight) Mode**, the device must meet the following specifications:

### Operating System
*   **Minimum**: Android 7.0 (Nougat) - API Level 24.
*   **Recommended**: **Android 10.0 (Q) - API Level 29** or higher.
    *   *Reason*: The app runs the YOLO model on the phone's GPU through OpenCL, and falls back to the much slower CPU where that fails. It is measured only on a Pixel 8 with Android 16.

### Hardware Dependencies
*   **AR Capabilities**: Device **MUST** support **Google Play Services for AR (ARCore)**.
    *   *Check compatibility*: [ARCore Supported Devices](https://developers.google.com/ar/devices)
*   **Depth (ToF Mode)**: Device **MUST** support the **ARCore Depth API**. A hardware **Time-of-Flight (ToF)** sensor is optional.
    *   Without such a sensor, as on the Pixel 8, ARCore works out depth from movement: move the phone slowly, or all depth values stay 0. See [depth](../docs/depth.md#the-phone-has-to-move).
*   **Processor (SoC)**: High-performance chipset with a GPU that supports OpenCL.
    *   *Examples*: Qualcomm Snapdragon 865+, Google Tensor G2 or newer.
    *   *Workload*: Real-time inference of YOLO-Pose (416x416 or 640x640 resolution) + ARCore depth processing requires significant compute power.
*   **RAM**: **6GB** system RAM or higher recommended.

### Supported Devices 
*   **Google**: Pixel 4, Pixel 6 Pro, Pixel 7 Pro, Pixel 8 Pro (and newer).
*   **Samsung**: Galaxy S20+/Ultra, S21+/Ultra, S22 Ultra, S23 Ultra, Note 10+/20 Ultra.
*   **Other**: Devices listed as supporting the **ARCore Depth API**.





## Version 0.1.0

### To-Do
- [ ] AE/AF calibration has initialized but sometimes it doesn't work. Test more.
- [x] Add spec requirement for the app
    * Final Decision: Added
- [x] Startup animation is not exactly correct, need fix. 
- [x] Need version print in menu
    * Final Decision: Added version print in the menu
- [x] Touch-to-focus is not working in ToF mode
    * Standard ARCore `Session` API does not expose a method to set a specific focus point (metering area).
    * `FocusMode.AUTO` in ARCore delegates control to the device's default continuous auto-focus algorithm, which is completely unaware of your touch inputs.
    * The `setOnTouchListener` validation in `MainActivity.kt` (lines 625-630) explicitly notes this limitation: 
        ```kotlin
        // Note: ARCore handles focus automatically, so we only show the visual feedback
        ```
    * Final Decision: Remove focus circle

## Version 0.1.1

### To-Do
- [x] AE/AF calibration has initialized but sometimes it doesn't work. Test more.
    * The immediate cause is the `get3DJointPosition` function in `BodyMeasureEngine.kt` returning `null`.
        * This happens when `getSmoothedDepth` detects no valid depth pixels (value > 0) in the 3x3 window around the keypoint.
        * When `null` is returned, `MainActivity.kt` skips updating the keypoint, leaving `x3d`, `y3d`, and `z3d` to `0f` by default (as defined in `OverlayView.kt`), these zero values persist and are reported.
    * The user observed `CRITICAL: NotYetAvailableException` *before* `[SUCCESS] AE/AF Triggered`.
        * **The "CRITICAL" Log**: Originated from `frame.acquireCameraImage()` (for YOLO). This throws `NotYetAvailableException` in the first few frames *before* the RGB camera stream is fully ready. This is a transient startup state.
        * **The "SUCCESS" Log**: Originated from `checkWarmupCompletion` (for Depth). This fires *after* the depth sensor has warmed up.
        * **Results**: The delay confirms a **Warmup Period**. During this time, coordinates are zero.
    * Final Decision: 
        - **Implement `getSpiralDepth`**: A new private function to search for valid depth.
            - Uses a `static final int[]` lookup table for offsets `(dx, dy)`.
            - Limit radius to ~15 pixels. (It never went past 8. Set to 7 on 2026-12-23, see `docs/depth.md`.)
            - Returns the first valid non-zero depth found.
        - **Robust Warmup Check (`checkRobustWarmup`)**:
            - Scan 5 zones: Center, TL, TR, BL, BR (51x51 pixels each).
            - Threshold: > 40% valid pixels per zone.
            - Criteria: `Center Valid && (Count(Corners) >= 2)`.
        - **Animation Logic**:
            - Keep `animator.duration = 3000`.
            - In `onAnimationEnd`:
                - check `isSensorWarmedUp`.
                - If `true`: Proceed immediately.
                - If `false`: Keep `ivWormhole` visible. Rely on `checkWarmupCompletion` or the 4000ms failsafe (`warmupTimeoutRunnable`) to hide it.
        - **Log Cleanup**:
            - Catch `NotYetAvailableException` specifically in the processing loop and log it as `[WARN] Camera not ready` instead of `CRITICAL`.
- [x] adaptive method on device position
- [x] IPS counter for benchmark
- [ ] Improve IPS across inference methods 
    * Yolo Model
        * Use FP16 model, lower the workload and improve IPS
    * ToF Mode
        * Convert YUV directly to RGB Bitmap instead of YUV → NV21 → Bitmap
        * **Do not rotate the bitmap**. Instead, update the `ImageProcessor` in `YoloDetector` to handle the rotation (Resize/Crop/Rotate) during the Tensor loading stage. The TFLite Support Library is optimized for this.
    * MiDaS Mode
        * Stop using `previewView.bitmap`. Use `ImageProxy` from `ImageAnalysis` directly. Convert the YUV `ImageProxy` to a Bitmap using a shared `YuvToRgbConverter` (ScriptIntrinsic or Native) or pass the YUV buffer directly if the model allows.
    * Conclusion: Need more testing and optimization, IPS is improved but not much as expected
- [x] Add in pure visual solution
    * Done in version 0.3.0: Pure-Vision mode takes the place of MiDaS mode

