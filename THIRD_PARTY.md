# Third-party models

The app contains model files made by others, or made from their weights. The full licence texts are in
[licenses.txt](android_app/app/src/main/assets/licenses.txt), which is part of the app.

| File in the app | Made from | Project and licence |
| --- | --- | --- |
| `yolov11n-640.tflite`, `yolov11n-416.tflite`, `yolov26n-640.tflite`, `yolov26n-416.tflite` | YOLO11n-pose and YOLO26n-pose | [Ultralytics](https://github.com/ultralytics/ultralytics), AGPL-3.0 |
| `hrnetw32.tflite` | HRNet-W32, 256×192, trained on COCO | [Deep High-Resolution Representation Learning for Human Pose Estimation](https://github.com/leoxiaobin/deep-high-resolution-net.pytorch), MIT, Copyright (c) 2019 Leo Xiao. Taken from [LibreYOLO](https://huggingface.co/LibreYOLO/LibreHRNetw32-pose) |
| `lite30c.tflite` | Lite-HRNet-30, 256×192, trained on COCO | [MMPose](https://github.com/open-mmlab/mmpose) and [Lite-HRNet](https://github.com/HRNet/Lite-HRNet), Apache-2.0, Copyright 2018-2020 Open-MMLab |
| `trans2.tflite`, `trans2-small.tflite`, `trans2-yolo.tflite` | Trained for this project, on drawn figures | This project |

- **Changed:** all files were converted to TensorFlow Lite, and the number format of the weights was changed. Nothing was trained further, except for the transformers.
- **Not settled:** HRNet and Lite-HRNet give a licence for their project. Neither says anything about the weights themselves, which were trained on pictures of the COCO data set.
