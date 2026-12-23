package com.example.drillencoder

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.MeteringPointFactory
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.nio.ByteBuffer
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {
    private lateinit var overlayView: OverlayView
    private lateinit var focusRing: android.view.View
    private lateinit var previewView: PreviewView
    @Volatile
    private var yoloDetector: YoloDetector? = null // null until the model is loaded
    private val cameraExecutor = Executors.newSingleThreadExecutor()
    private lateinit var yuvConverter: YuvToRgbConverter
    private var bitmapBuffer: Bitmap? = null

    // IPS Counter Variables
    private val ipsCounter = IpsCounter(System.currentTimeMillis())

    // Adaptive Orientation State
    private var orientationEventListener: android.view.OrientationEventListener? = null
    private var currentDeviceRotation = android.view.Surface.ROTATION_0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Hide system bars
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())

        overlayView = findViewById(R.id.overlay)
        focusRing = findViewById(R.id.focusRing)
        previewView = findViewById(R.id.viewFinder)

        setupOrientationListener()

        if (allPermissionsGranted()) {
            chooseCameraMethod()
        } else {
            ActivityCompat.requestPermissions(
                this, REQUIRED_PERMISSIONS, REQUEST_CODE_PERMISSIONS
            )
        }

        yuvConverter = YuvToRgbConverter(this)
        loadModel()

        val btnToggleConsole = findViewById<android.widget.Button>(R.id.btnToggleConsole)
        val consoleScrollView = findViewById<android.widget.ScrollView>(R.id.consoleScrollView)
        
        btnToggleConsole.setOnClickListener {
            if (consoleScrollView.visibility == android.view.View.VISIBLE) {
                consoleScrollView.visibility = android.view.View.GONE
            } else {
                consoleScrollView.visibility = android.view.View.VISIBLE
            }
        }
        
        findViewById<android.view.View>(R.id.btnBack).setOnClickListener {
            finish()
        }
    }

    /** Loads the chosen model on the thread that will run it. The first time on a phone this takes seconds. */
    private fun loadModel() {
        val modelType = intent.getStringExtra("MODEL_TYPE") ?: "yolov11n-640"
        val modelFilename = when (modelType) {
            "yolov11n-416" -> "yolov11n-416.tflite"
            "yolov26n-640" -> "yolov26n-640.tflite"
            "yolov26n-416" -> "yolov26n-416.tflite"
            else -> "yolov11n-640.tflite"
        }
        logToConsole("Loading $modelFilename. The first time takes a few seconds.")
        inferenceExecutor().execute {
            try {
                val detector = YoloDetector(this, modelFilename)
                yoloDetector = detector
                runOnUiThread {
                    Toast.makeText(this, "Model loaded: $modelType (${detector.hardware})", Toast.LENGTH_SHORT).show()
                    logToConsole("Model loaded: $modelFilename on the ${detector.hardware}")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error initializing detector", e)
                runOnUiThread {
                    Toast.makeText(this, "Error initializing detector: ${e.message}", Toast.LENGTH_LONG).show()
                    logToConsole("Error initializing detector: ${e.message}")
                }
            }
        }
    }

    private fun isToF() = intent.getStringExtra("INFERENCE_METHOD") == "ToF"

    /** The one thread that may touch the detector. */
    private fun inferenceExecutor() = if (isToF()) processingExecutor else cameraExecutor

    private fun logToConsole(message: String) {
        val tvConsole = findViewById<android.widget.TextView>(R.id.tvConsole)
        val consoleScrollView = findViewById<android.widget.ScrollView>(R.id.consoleScrollView)
        tvConsole.append("$message\n")
        consoleScrollView.post {
            consoleScrollView.fullScroll(android.view.View.FOCUS_DOWN)
        }
    }


    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)

        cameraProviderFuture.addListener({
            val cameraProvider: ProcessCameraProvider = cameraProviderFuture.get()

            val preview = Preview.Builder()
                .build()
                .also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }

            val imageAnalyzer = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also {
                    it.setAnalyzer(cameraExecutor) { imageProxy ->
                        val detector = yoloDetector
                        if (detector == null) { // the model could not be loaded
                            imageProxy.close()
                            return@setAnalyzer
                        }
                        PipelineProfiler.begin(PipelineProfiler.Stage.FRAME_TOTAL)
                        try {
                        // Efficient YUV -> RGB Conversion
                        if (bitmapBuffer == null || bitmapBuffer?.width != imageProxy.width || bitmapBuffer?.height != imageProxy.height) {
                            bitmapBuffer = Bitmap.createBitmap(imageProxy.width, imageProxy.height, Bitmap.Config.ARGB_8888)
                        }

                        PipelineProfiler.begin(PipelineProfiler.Stage.YUV_TO_RGB)
                        yuvConverter.yuvToRgb(imageProxy, bitmapBuffer!!)
                        PipelineProfiler.end(PipelineProfiler.Stage.YUV_TO_RGB)
                        
                        // Adaptive: Use Current Device Rotation Logic
                        // If locked to Portrait, imageProxy.imageInfo.rotationDegrees is always 90 (Back Cam).
                        // We need to override this based on currentDeviceRotation.
                        val deviceRotation = currentDeviceRotation
                        val sensorRotation = imageProxy.imageInfo.rotationDegrees
                        
                        val rotationDegrees = Rotation.ofImage(deviceRotation, portrait = sensorRotation)
                        
                        val bitmapToProcess = bitmapBuffer!!
                        
                        try {
                            PipelineProfiler.begin(PipelineProfiler.Stage.INFERENCE_TOTAL)
                            val results = detector.detect(bitmapToProcess, rotationDegrees)
                            PipelineProfiler.end(PipelineProfiler.Stage.INFERENCE_TOTAL)
                            PipelineProfiler.begin(PipelineProfiler.Stage.OVERLAY_POST)
                            runOnUiThread {
                                overlayView.setResults(results)

                                // IPS Counter Update
                                ipsCounter.count(System.currentTimeMillis())?.let { ips ->
                                    val tvIps = findViewById<android.widget.TextView>(R.id.tvIps)
                                    tvIps.text = "IPS: $ips"
                                }
                                
                                // Log keypoints if console is visible
                                if (findViewById<android.view.View>(R.id.consoleScrollView).visibility == android.view.View.VISIBLE) {
                                    if (results.isNotEmpty()) {
                                        val sb = StringBuilder()
                                        sb.append("Detected ${results.size} person(s):\n")
                                        results.forEachIndexed { index, person ->
                                            sb.append("Person $index:\n")
                                            person.keypoints.forEachIndexed { kIndex, kpt ->
                                                if (kpt.conf > 0.3f) {
                                                    sb.append("  Kpt $kIndex: (${String.format("%.2f", kpt.x)}, ${String.format("%.2f", kpt.y)}) Conf: ${String.format("%.2f", kpt.conf)}\n")
                                                }
                                            }
                                        }
                                        logToConsole(sb.toString())
                                    }
                                }
                            }
                            PipelineProfiler.end(PipelineProfiler.Stage.OVERLAY_POST)
                        } catch (e: Exception) {
                            Log.e(TAG, "Error detecting", e)
                            runOnUiThread { logToConsole("Error detecting: ${e.message}") }
                        } finally {
                            imageProxy.close()
                        }
                        } finally {
                            PipelineProfiler.end(PipelineProfiler.Stage.FRAME_TOTAL)
                            PipelineProfiler.frameComplete()
                        }
                    }
                }

            val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

            try {
                cameraProvider.unbindAll()
                val camera = cameraProvider.bindToLifecycle(
                    this, cameraSelector, preview, imageAnalyzer
                )
                
                // Set up touch to focus (using ACTION_UP as requested)
                overlayView.setOnTouchListener { _, event ->
                    if (event.action == android.view.MotionEvent.ACTION_UP) {
                        val meteringPointFactory = previewView.meteringPointFactory
                        val point = meteringPointFactory.createPoint(event.x, event.y)
                        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF)
                            .setAutoCancelDuration(3, TimeUnit.SECONDS)
                            .build()
                        
                        try {
                            camera.cameraControl.startFocusAndMetering(action)
                            // Show focus ring
                             showFocusRing(event.x, event.y)
                        } catch (e: Exception) {
                            Log.e(TAG, "Error adding focus metering", e)
                        }
                    }
                    true // Consume the event
                }
            } catch (exc: Exception) {
                Log.e(TAG, "Use case binding failed", exc)
            }

        }, ContextCompat.getMainExecutor(this))
    }
    
    override fun onResume() {
        super.onResume()
        if (session != null) {
            try {
                // Determine if ARCore installation is needed
                val session = session ?: return
                when (com.google.ar.core.ArCoreApk.getInstance().requestInstall(this, !installRequested)) {
                    com.google.ar.core.ArCoreApk.InstallStatus.INSTALL_REQUESTED -> {
                        installRequested = true
                        return
                    }
                    com.google.ar.core.ArCoreApk.InstallStatus.INSTALLED -> {}
                }
                
                // Resume the session
                session.resume()
                displayRotationHelper?.onResume()
                surfaceView?.onResume()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to resume AR session", e)
                logToConsole("Failed to resume AR session: ${e.message}")
            }
        }
    }
    
    private var installRequested = false

    // ARCore Variables
    private var session: com.google.ar.core.Session? = null
    private var displayRotationHelper: DisplayRotationHelper? = null
    private var backgroundRenderer: BackgroundRenderer? = null
    private var surfaceView: android.opengl.GLSurfaceView? = null
    private val bodyMeasureEngine = BodyMeasureEngine()

    // Two pictures are on their way at the same time: while the model works on one, the next is prepared.
    private val prepareExecutor = Executors.newSingleThreadExecutor()
    private val processingExecutor = Executors.newSingleThreadExecutor()
    private val freeFrames = ArrayBlockingQueue<PreparedFrame>(2).apply { repeat(2) { add(PreparedFrame()) } }
    private var imagePreparer: ImagePreparer? = null // prepareExecutor only
    private var lastProcessedTimestamp: Long = 0

    /** One picture on its way to the model. It belongs to the thread that works on it. */
    private class PreparedFrame {
        var input: ByteBuffer? = null
        var width = 0
        var height = 0
        var deviceRotation = 0
        var rotation = 0
    }

    @Volatile
    private var pendingDetection: List<Person>? = null
    // Add flag to track if initialization success has been logged
    private var hasLoggedARCoreSuccess = false
    
    // Sensor Warmup & Animation State
    private var isSensorWarmedUp = false
    private var isAnimationFinished = false

    private var warmupStartTime: Long = 0
    private val warmupHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val warmupTimeoutRunnable = Runnable {
        if (!isSensorWarmedUp || findViewById<android.view.View>(R.id.loadingLayout).visibility == android.view.View.VISIBLE) {
             val loadingLayout = findViewById<android.view.View>(R.id.loadingLayout)
             if (loadingLayout.visibility == android.view.View.VISIBLE) {
                 logToConsole("[ERROR] Sensor Warmup Timed Out (Force Quit).")
                 loadingLayout.visibility = android.view.View.GONE
                 isSensorWarmedUp = true // Ensure we don't block subsequent logic
             }
        }
    }

    private fun startARCoreSession() {
        Log.i(TAG, "ANTIGRAVITY: Starting ARCore Session - Code Version 2.0")
        hasLoggedARCoreSuccess = false // Reset on start
        
        // Reset and Start Sensor Warmup & Animation
        isSensorWarmedUp = false
        isAnimationFinished = false
        warmupStartTime = System.currentTimeMillis()
        
        runOnUiThread {
            val loadingLayout = findViewById<android.view.View>(R.id.loadingLayout)
            val ivWormhole = findViewById<android.widget.ImageView>(R.id.ivWormhole)
            loadingLayout.visibility = android.view.View.VISIBLE
            logToConsole("[INFO] Sensor Warmup Started...")
            
            // Start Wormhole Animation (3 seconds)
            ivWormhole.visibility = android.view.View.VISIBLE
            ivWormhole.alpha = 0f
            
            // Custom Wormhole Animation with "Approach" Physics
            val animator = android.animation.ValueAnimator.ofFloat(0f, 1f)
            animator.duration = 3000
            
            animator.addUpdateListener { animation ->
                val progress = animation.animatedValue as Float
                
                // 1. Scale: Exponential growth to simulate approaching speed
                // 0.0 -> 0.7: Slow growth (Distnat)
                // 0.7 -> 1.0: Rapid expansion (Proximity)
                val baseScale = 0.1f
                val maxScale = 50f // Enough to fill screen usually
                
                // Curve: s = base + (max - base) * p^4
                val scaleCurve = Math.pow(progress.toDouble(), 4.0).toFloat()
                val scale = baseScale + (maxScale - baseScale) * scaleCurve
                
                ivWormhole.scaleX = scale
                ivWormhole.scaleY = scale
                
                // 2. Rotation: Removed for modern look
                // ivWormhole.rotation = progress * 720f
                
                // 3. Alpha: Fade in, hold, then flash-die
                // 0.0 -> 0.1: Fade In
                // 0.1 -> 0.9: Full Opacity
                // 0.9 -> 1.0: Fade Out (Pass through)
                if (progress < 0.1f) {
                    ivWormhole.alpha = progress / 0.1f
                } else if (progress > 0.9f) {
                    ivWormhole.alpha = 1f - ((progress - 0.9f) / 0.1f)
                } else {
                    ivWormhole.alpha = 1f
                }
            }

            animator.addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    isAnimationFinished = true
                    // Strategy 3: Only hide if warmed up. If not, wait for failsafe (4s total) or success callback
                    if (isSensorWarmedUp) {
                        ivWormhole.visibility = android.view.View.GONE
                    }
                    checkWarmupCompletion()
                }
            })
            animator.start()
            
            // Failsafe: Force hide after 4 seconds (Animation 3s + 1s buffer)
            warmupHandler.removeCallbacks(warmupTimeoutRunnable)
            warmupHandler.postDelayed(warmupTimeoutRunnable, 4000)
        }
        
        if (session == null) {
            try {
                // Check for ARCore installation
                when (com.google.ar.core.ArCoreApk.getInstance().requestInstall(this, !installRequested)) {
                    com.google.ar.core.ArCoreApk.InstallStatus.INSTALLED -> {
                        // Creating a new Session
                        session = com.google.ar.core.Session(this)
                        val config = com.google.ar.core.Config(session)
                        config.depthMode = com.google.ar.core.Config.DepthMode.RAW_DEPTH_ONLY
                        config.focusMode = com.google.ar.core.Config.FocusMode.AUTO
                        // Use LATEST_CAMERA_IMAGE to avoid blocking the GL thread.
                        config.updateMode = com.google.ar.core.Config.UpdateMode.LATEST_CAMERA_IMAGE
                        session?.configure(config)
                    }
                    com.google.ar.core.ArCoreApk.InstallStatus.INSTALL_REQUESTED -> {
                        installRequested = true
                        return
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to create AR session", e)
                logToConsole("Failed to create AR session: ${e.message}")
                return
            }
        }

        surfaceView = findViewById(R.id.surfaceView)
        surfaceView?.visibility = android.view.View.VISIBLE
        previewView.visibility = android.view.View.GONE
        overlayView.visibility = android.view.View.VISIBLE // Ensure overlay is visible

        displayRotationHelper = DisplayRotationHelper(this)
        backgroundRenderer = BackgroundRenderer()

        surfaceView?.preserveEGLContextOnPause = true
        surfaceView?.setEGLContextClientVersion(2)
        surfaceView?.setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        surfaceView?.setRenderer(object : android.opengl.GLSurfaceView.Renderer {
            override fun onSurfaceCreated(gl: javax.microedition.khronos.opengles.GL10?, config: javax.microedition.khronos.egl.EGLConfig?) {
                android.opengl.GLES20.glClearColor(0.1f, 0.1f, 0.1f, 1.0f)
                backgroundRenderer?.createOnGlThread()
            }

            override fun onSurfaceChanged(gl: javax.microedition.khronos.opengles.GL10?, width: Int, height: Int) {
                displayRotationHelper?.onSurfaceChanged(width, height)
                android.opengl.GLES20.glViewport(0, 0, width, height)
            }

            override fun onDrawFrame(gl: javax.microedition.khronos.opengles.GL10?) {
                android.opengl.GLES20.glClear(android.opengl.GLES20.GL_COLOR_BUFFER_BIT or android.opengl.GLES20.GL_DEPTH_BUFFER_BIT)
                if (session == null) return

                displayRotationHelper?.updateSessionIfNeeded(session!!)

                PipelineProfiler.begin(PipelineProfiler.Stage.FRAME_TOTAL)
                try {
                    session?.setCameraTextureName(backgroundRenderer?.getTextureId() ?: -1)
                    PipelineProfiler.begin(PipelineProfiler.Stage.SESSION_UPDATE)
                    val frame = session?.update()
                    PipelineProfiler.end(PipelineProfiler.Stage.SESSION_UPDATE)
                    
                    if (!hasLoggedARCoreSuccess && frame != null) {
                        hasLoggedARCoreSuccess = true
                        runOnUiThread {
                            logToConsole("ARCore session activated successfully")
                        }
                    }

                    backgroundRenderer?.draw(frame!!)
                    
                    // Consume pending detection results on the GL thread (synchronized with Frame)
                    val detectionResults = pendingDetection
                    if (detectionResults != null && frame != null) {
                        pendingDetection = null // Clear pending
                        
                        // Reuse buffers for coordinate transformation (UI ONLY)
                        val inputCoords = FloatArray(2)
                        val outputCoords = FloatArray(2)
                        val viewWidth = surfaceView?.width ?: 1
                        val viewHeight = surfaceView?.height ?: 1

                        // Acquire Depth Image ONCE for both Physics and Warmup
                        var depthImage: android.media.Image? = null
                        PipelineProfiler.begin(PipelineProfiler.Stage.ACQUIRE_DEPTH)
                        try {
                            // Helper to safely acquire depth
                            depthImage = frame.acquireRawDepthImage16Bits()
                        } catch (e: Exception) {
                            // Depth not ready
                        } finally {
                            PipelineProfiler.end(PipelineProfiler.Stage.ACQUIRE_DEPTH)
                        }

                        // --- Path A: Physics (Strategy 4) ---
                        // Use SINGLE SOURCE OF TRUTH: Normalized Coordinates (0..1 relative to Camera)
                        // Bypassing screen transformation for physics
                        if (depthImage != null) {
                            depthImage.use { depth ->
                                // 1. Calculate 3D for all detected persons
                                PipelineProfiler.begin(PipelineProfiler.Stage.DEPTH_FUSE)
                                detectionResults.forEach { person ->
                                    person.keypoints.forEach { kpt ->
                                        if (kpt.conf > 0.3f) {
                                            // Pass IMAGE_NORMALIZED coordinates directly
                                            val position3d = bodyMeasureEngine.get3DJointPosition(
                                                frame, depth, kpt.x, kpt.y
                                            ) { msg ->
                                                if (kpt.conf > 0.3f) kpt.depthError = msg
                                            }

                                            if (position3d != null) {
                                                kpt.x3d = position3d[0]
                                                kpt.y3d = position3d[1]
                                                kpt.z3d = position3d[2]
                                            }
                                        }
                                    }
                                }
                                PipelineProfiler.end(PipelineProfiler.Stage.DEPTH_FUSE)

                                // 2. Global Depth Check for Sensor Warmup (Optimized Reuse)
                                if (!isSensorWarmedUp) {
                                    try {
                                        val pixels = depth.planes[0].buffer.order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                        if (Warmup.isDone(pixels, depth.width, depth.height)) {
                                            isSensorWarmedUp = true
                                            runOnUiThread {
                                                 logToConsole("[SUCCESS] AE/AF Triggered & Converged (Global Depth).")
                                                 checkWarmupCompletion()
                                            }
                                        }
                                    } catch (e: Exception) {
                                         // Warmup check failed
                                    }
                                }
                            }
                        }

                        // --- Path B: UI Visualization ---
                        // Transform to View Coordinates for Overlay
                        PipelineProfiler.begin(PipelineProfiler.Stage.COORD_TRANSFORM)
                        val transformedPersons = detectionResults.map { person ->
                            val newKeypoints = person.keypoints.map { kpt ->
                                inputCoords[0] = kpt.x
                                inputCoords[1] = kpt.y
                                
                                // Transform IMAGE_NORMALIZED -> VIEW (Screen Pixels)
                                frame.transformCoordinates2d(
                                    com.google.ar.core.Coordinates2d.IMAGE_NORMALIZED, 
                                    inputCoords, 
                                    com.google.ar.core.Coordinates2d.VIEW, 
                                    outputCoords
                                )
                                
                                val screenX = outputCoords[0]
                                val screenY = outputCoords[1]
                                
                                // Normalize for OverlayView (0..1 relative to View)
                                val normViewX = screenX / viewWidth
                                val normViewY = screenY / viewHeight
                                
                                val newKpt = Keypoint(normViewX, normViewY, kpt.conf)
                                
                                // COPY 3D Data from Physics Path
                                newKpt.x3d = kpt.x3d
                                newKpt.y3d = kpt.y3d
                                newKpt.z3d = kpt.z3d
                                newKpt.depthError = kpt.depthError
                                
                                newKpt
                            }
                            Person(newKeypoints)
                        }
                        PipelineProfiler.end(PipelineProfiler.Stage.COORD_TRANSFORM)

                        PipelineProfiler.begin(PipelineProfiler.Stage.OVERLAY_POST)
                        runOnUiThread {
                            overlayView.setResults(transformedPersons)

                            // IPS Counter Update (ToF Mode)
                            ipsCounter.count(System.currentTimeMillis())?.let { ips ->
                                val tvIps = findViewById<android.widget.TextView>(R.id.tvIps)
                                tvIps.text = "IPS: $ips"
                            }
                            // Log keypoints if console is visible
                            if (findViewById<android.view.View>(R.id.consoleScrollView).visibility == android.view.View.VISIBLE) {
                                if (transformedPersons.isNotEmpty()) {
                                    val sb = StringBuilder()
                                    sb.append("[INFO] ToF Detected ${transformedPersons.size} person(s):\n")
                                    transformedPersons.forEachIndexed { index, person ->
                                        sb.append("Person $index:\n")
                                        person.keypoints.forEachIndexed { kIndex, kpt ->
                                            if (kpt.conf > 0.3f) {
                                                // Strategy 4 Log Format: (x, y, z) Conf
                                                val xStr = String.format("%.2f", kpt.x3d)
                                                val yStr = String.format("%.2f", kpt.y3d)
                                                val zStr = String.format("%.2f", kpt.z3d)
                                                sb.append("  Kpt $kIndex: ($xStr, $yStr, $zStr)m Conf:${String.format("%.2f", kpt.conf)}\n")
                                                
                                                if (kpt.depthError != null) {
                                                    sb.append("  [WARNING] 3D Err: ${kpt.depthError}\n")
                                                }
                                            }
                                        }
                                    }
                                    logToConsole(sb.toString())
                                }
                            }
                        }
                        PipelineProfiler.end(PipelineProfiler.Stage.OVERLAY_POST)
                    }

                    if (frame != null) startNextPicture(frame)
                } catch (t: Throwable) {
                    Log.e(TAG, "Exception on the OpenGL thread", t)
                    if (!hasLoggedARCoreSuccess) {
                        runOnUiThread {
                             logToConsole("Exception on the OpenGL thread: ${t.message}")
                        }
                    }
                } finally {
                    PipelineProfiler.end(PipelineProfiler.Stage.FRAME_TOTAL)
                    PipelineProfiler.frameComplete()
                }
            }
        })
        
        surfaceView?.renderMode = android.opengl.GLSurfaceView.RENDERMODE_CONTINUOUSLY
        
        // We decide that we don't add touch listener for ToF mode to show focus ring
        // Note: ARCore handles focus automatically, so we don't need to do anything.

    }
    
    /** GL thread: takes the camera picture of [frame] if it is new and one of the two places is free. */
    private fun startNextPicture(frame: com.google.ar.core.Frame) {
        val detector = yoloDetector ?: return
        if (frame.timestamp == lastProcessedTimestamp) return
        val next = freeFrames.poll() ?: return
        var cameraImage: android.media.Image? = null
        try {
            PipelineProfiler.begin(PipelineProfiler.Stage.ACQUIRE_CAMERA)
            val image = try {
                frame.acquireCameraImage()
            } finally {
                PipelineProfiler.end(PipelineProfiler.Stage.ACQUIRE_CAMERA)
            }
            cameraImage = image
            lastProcessedTimestamp = frame.timestamp
            prepareExecutor.execute { preparePicture(detector, image, next) }
        } catch (e: Throwable) {
            cameraImage?.close()
            freeFrames.add(next)
            when (e) {
                is com.google.ar.core.exceptions.NotYetAvailableException, // normal in the first frames
                is com.google.ar.core.exceptions.ResourceExhaustedException,
                is RejectedExecutionException -> Unit // the screen is closing
                else -> {
                    Log.e(TAG, "CRITICAL FAILURE in Frame Processing Loop", e)
                    runOnUiThread { logToConsole("CRITICAL: ${e.javaClass.simpleName} - ${e.message}") }
                }
            }
        }
    }

    /** prepareExecutor: camera picture to model input. Then the model takes over on its own thread. */
    private fun preparePicture(detector: YoloDetector, cameraImage: android.media.Image, next: PreparedFrame) {
        try {
            val bitmap: Bitmap
            cameraImage.use { image ->
                bitmap = bitmapBuffer?.takeIf { it.width == image.width && it.height == image.height }
                    ?: Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888).also { bitmapBuffer = it }
                PipelineProfiler.begin(PipelineProfiler.Stage.YUV_TO_RGB)
                try {
                    yuvConverter.yuvToRgb(image, bitmap)
                } finally {
                    PipelineProfiler.end(PipelineProfiler.Stage.YUV_TO_RGB)
                }
            }
            PipelineProfiler.begin(PipelineProfiler.Stage.YOLO_PREPROCESS)
            try {
                val preparer = imagePreparer ?: ImagePreparer(detector.inputSize).also { imagePreparer = it }
                val input = next.input ?: preparer.newInput().also { next.input = it }
                next.width = bitmap.width
                next.height = bitmap.height
                next.deviceRotation = currentDeviceRotation
                next.rotation = Rotation.ofImage(next.deviceRotation)
                preparer.prepare(bitmap, next.rotation, input)
            } finally {
                PipelineProfiler.end(PipelineProfiler.Stage.YOLO_PREPROCESS)
            }
            processingExecutor.execute { findPeople(detector, next) }
        } catch (t: Throwable) {
            freeFrames.add(next)
            reportProcessingError(t)
        }
    }

    /** processingExecutor: model input to people, for the GL thread to pick up. */
    private fun findPeople(detector: YoloDetector, next: PreparedFrame) {
        val startTime = System.currentTimeMillis()
        PipelineProfiler.begin(PipelineProfiler.Stage.INFERENCE_TOTAL)
        try {
            val persons = detector.detect(next.input!!)

            // Un-rotate keypoints to match Sensor Coordinates (Image Normalized)
            PipelineProfiler.begin(PipelineProfiler.Stage.KEYPOINT_UNROTATE)
            val unrotatedPersons = try {
                Rotation.toCameraImage(persons, next.rotation, next.width, next.height)
            } finally {
                PipelineProfiler.end(PipelineProfiler.Stage.KEYPOINT_UNROTATE)
            }

            // UI Counter-Rotation (Selective)
            val uiRotation = when (next.deviceRotation) {
                android.view.Surface.ROTATION_90 -> -90f
                android.view.Surface.ROTATION_180 -> -180f
                android.view.Surface.ROTATION_270 -> 90f
                else -> 0f
            }
            runOnUiThread { findViewById<android.view.View>(R.id.btnBack).rotation = uiRotation }

            // Assign to volatile variable for consumption by GL thread
            pendingDetection = unrotatedPersons
        } catch (t: Throwable) {
            reportProcessingError(t)
        } finally {
            PipelineProfiler.end(PipelineProfiler.Stage.INFERENCE_TOTAL)
            freeFrames.add(next) // ensure the place is ALWAYS free again
            val duration = System.currentTimeMillis() - startTime
            if (duration > 1000) runOnUiThread { logToConsole("WARNING: Slow processing detected (${duration}ms)") }
        }
    }

    private fun reportProcessingError(t: Throwable) {
        if (t is RejectedExecutionException) return // the screen is closing
        Log.e(TAG, "Error in background processing", t)
        runOnUiThread { logToConsole("Error ToF Processing: ${t.javaClass.simpleName} - ${t.message}") }
    }

    override fun onDestroy() {
        super.onDestroy()
        // Close the detector on its own thread, after the pictures that are still on their way
        val closeDetector = Runnable { yoloDetector?.close(); yoloDetector = null }
        if (isToF()) {
            prepareExecutor.execute {
                processingExecutor.execute(closeDetector)
                processingExecutor.shutdown()
            }
        } else {
            cameraExecutor.execute(closeDetector)
            processingExecutor.shutdown()
        }
        prepareExecutor.shutdown()
        cameraExecutor.shutdown()
    }

    override fun onPause() {
        super.onPause()
        displayRotationHelper?.onPause()
        if (session != null) {
            session?.pause()
        }
    }
    
    // Override startCamera to choose based on intent
    private fun chooseCameraMethod() {
        if (isToF()) {
            startARCoreSession()
        } else {
            startCamera()
        }
    }

    private fun allPermissionsGranted() = REQUIRED_PERMISSIONS.all {
        ContextCompat.checkSelfPermission(baseContext, it) == PackageManager.PERMISSION_GRANTED
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CODE_PERMISSIONS) {
            if (allPermissionsGranted()) {
                chooseCameraMethod()
            } else {
                Toast.makeText(this, "Permissions not granted by the user.", Toast.LENGTH_SHORT).show()
                logToConsole("Permissions not granted by the user.")
                finish()
            }
        }
    }

    private fun showFocusRing(x: Float, y: Float) {
        focusRing.apply {
            // Center the ring on the touch point
            translationX = x - (width / 2)
            translationY = y - (height / 2)
            visibility = android.view.View.VISIBLE
            alpha = 1f
            scaleX = 1.5f
            scaleY = 1.5f
            
            // Simple scale animation
            animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(300)
                .withEndAction {
                    // Fade out after a delay
                    animate()
                        .alpha(0f)
                        .setStartDelay(1000)
                        .setDuration(200)
                        .start()
                }
                .start()
        }
    }

    private fun checkWarmupCompletion() {
        if (isAnimationFinished) {
            val loadingLayout = findViewById<android.view.View>(R.id.loadingLayout)
            if (isSensorWarmedUp) {
                 loadingLayout.visibility = android.view.View.GONE
            } else {
                 logToConsole("[INFO] Animation done, waiting for sensors...")
                 // Optional: Keep showing loading or show specific text "Calibrating..."
                 // Check timeout as failsafe (though animation is 3s)
                 val elapsed = System.currentTimeMillis() - warmupStartTime
                 if (elapsed > 4000) { // Give explicit extra 1s grace if needed
                      loadingLayout.visibility = android.view.View.GONE
                      logToConsole("[ERROR] Sensor Timeout after Animation.")
                 }
            }
        }
    }

    private fun setupOrientationListener() {
        orientationEventListener = object : android.view.OrientationEventListener(this) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == android.view.OrientationEventListener.ORIENTATION_UNKNOWN) return

                val newRotation = Rotation.ofDevice(orientation)

                if (newRotation != currentDeviceRotation) {
                    currentDeviceRotation = newRotation
                    rotateUI(newRotation)
                }
            }
        }
        if (orientationEventListener?.canDetectOrientation() == true) {
            orientationEventListener?.enable()
        }
    }

    private fun rotateUI(rotation: Int) {
        val angle = when (rotation) {
            android.view.Surface.ROTATION_90 -> -90f
            android.view.Surface.ROTATION_180 -> 180f
            android.view.Surface.ROTATION_270 -> 90f
            else -> 0f
        }
        
        // Rotate UI elements
        val btnBack = findViewById<android.view.View>(R.id.btnBack)
        val tvIps = findViewById<android.widget.TextView>(R.id.tvIps)
        val btnToggleConsole = findViewById<android.widget.Button>(R.id.btnToggleConsole)
        
        // Animate rotation
        btnBack.animate().rotation(angle).setDuration(300).start()
        tvIps.animate().rotation(angle).setDuration(300).start()
        btnToggleConsole.animate().rotation(angle).setDuration(300).start()
        
        // Console needs container rotation or specific handling? 
        // Rotating the scrollview might cause layout issues (width vs height). 
        // For now, let's keep console static or just rotate the text view? 
        // Rotating TextView inside ScrollView is tricky. 
        // Let's just rotate the Toggle Button and IPS for now to prove concept.
    }

    companion object {
        private const val TAG = "DrillEncoder"
        private const val REQUEST_CODE_PERMISSIONS = 10
        private val REQUIRED_PERMISSIONS = arrayOf(Manifest.permission.CAMERA)
    }
}
