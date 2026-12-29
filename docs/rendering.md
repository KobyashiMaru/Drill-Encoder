# Camera image, skeleton and rotation

## Preview

- ToF: a `GLSurfaceView`. `BackgroundRenderer` draws the ARCore camera texture.
- Pure Vision: a CameraX `PreviewView`. Tapping focuses the camera and shows the focus ring. Preview and pictures have the same shape, 4:3.

## YUV to RGB

`YuvToRgbConverter` copies the camera planes into an NV21 array and converts it with a RenderScript
intrinsic. RenderScript is deprecated ([TD-12](tech_debt.md)), and `build.gradle.kts` keeps it working
with `renderscriptTargetApi = 30` and support mode. In ToF mode it runs on `prepareExecutor`, next to inference,
so it slows the app down only if it takes longer than the model together with the preparation of the image.

## Skeleton

`OverlayView` draws lines and circles for the keypoints with a confidence above 0.5, or 0.3 in Pure-Vision mode. It multiplies x and y
(0..1) by the view size. In Pure-Vision mode it also writes each angle beside its joint, away from the body, or "–" when the angle is not sure enough.
The numbers turn with the phone. The 3D values appear only in the on-screen console, which
`MainActivity` fills while it is open.

- ToF: `frame.transformCoordinates2d` maps the keypoints to the view first. It handles rotation and
  aspect ratio. Commit `194ed1f` fixed a mismatch here.
- Pure Vision: `Rotation.toCameraImage` turns the joints back to the sensor image, and `PreviewFit.toView` maps them to the view. It follows what
  `PreviewView` does: fill the view and cut off the rest.

## Device rotation

The activity is locked to portrait. An `OrientationEventListener` tracks how the phone is held:

- The rotation for the model is 90° in portrait, 0° or 180° in the two landscape positions, and 270°
  upside down.
- `Rotation.toCameraImage` turns the keypoints back to the sensor image after inference, because
  depth, `transformCoordinates2d` and `PreviewFit` all work in that space.
- The back button, the IPS label, the console button and the joint angles turn against the phone (`Rotation.ofLabels`), so that they
  stay upright for the user. The console text and the hint do not turn.
