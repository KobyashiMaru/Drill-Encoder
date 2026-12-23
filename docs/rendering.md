# Camera image, skeleton and rotation

## Preview

- ToF: a `GLSurfaceView`. `BackgroundRenderer` draws the ARCore camera texture.
- 2D: a CameraX `PreviewView`. Tapping focuses the camera and shows the focus ring.

## YUV to RGB

`YuvToRgbConverter` copies the camera planes into an NV21 array and converts it with a RenderScript
intrinsic. RenderScript is deprecated ([TD-12](tech_debt.md)), and `build.gradle.kts` keeps it working
with `renderscriptTargetApi = 30` and support mode. In ToF mode it runs on `prepareExecutor`, next to inference,
so it slows the app down only if it takes longer than the model together with the preparation of the image.

## Skeleton

`OverlayView` draws lines and circles for the keypoints with a confidence above 0.5. It multiplies x and y
(0..1) by the view size and draws no text. The 3D values appear only in the on-screen console, which
`MainActivity` fills while it is open.

- ToF: `frame.transformCoordinates2d` maps the keypoints to the view first. It handles rotation and
  aspect ratio. Commit `194ed1f` fixed a mismatch here.
- 2D: the keypoints go to the view as they are, with no correction for the part of the image that the
  preview crops ([TD-8](tech_debt.md)) and none for a phone held sideways ([TD-24](tech_debt.md)).

## Device rotation

The activity is locked to portrait. An `OrientationEventListener` tracks how the phone is held:

- The rotation for the model is 90° in portrait, 0° or 180° in the two landscape positions, and 270°
  upside down.
- In ToF mode, `Rotation.toCameraImage` turns the keypoints back to the sensor image after inference, because
  depth and `transformCoordinates2d` both work in that space.
- The back button, the IPS label and the console button turn with the phone. The console text does not.
