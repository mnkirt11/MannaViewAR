package com.example.mannaviewar

import android.content.Intent
import android.graphics.Bitmap
import android.os.*
import android.view.MotionEvent
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import com.google.ar.core.*
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import kotlin.math.sqrt
import org.tensorflow.lite.task.vision.detector.Detection

class MainActivity : AppCompatActivity() {

    private lateinit var arView: ARSceneView
    private lateinit var boundingBoxOverlay: BoundingBoxOverlay
    private lateinit var objectDetectorHelper: ObjectDetectorHelper

    private lateinit var instructionText: TextView
    private lateinit var objectStatusText: TextView
    private lateinit var lowLightOverlay: View
    private lateinit var resetButton: Button
    private lateinit var unitToggleButton: Button
    private lateinit var distanceOverlay: TextView
    private lateinit var viewArModelsButton: Button

    private lateinit var reticleNode: ModelNode

    private var firstAnchorNode: AnchorNode? = null
    private var secondAnchorNode: AnchorNode? = null
    private var lineNode: ModelNode? = null

    private var useCm = true
    private var lastDetectionTime = 0L
    private val detectionInterval = 400L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        arView = findViewById(R.id.arView)
        boundingBoxOverlay = findViewById(R.id.boundingBoxOverlay)
        objectDetectorHelper = ObjectDetectorHelper(this)

        instructionText = findViewById(R.id.instructionText)
        objectStatusText = findViewById(R.id.objectStatusText)
        lowLightOverlay = findViewById(R.id.lowLightOverlay)
        resetButton = findViewById(R.id.resetButton)
        unitToggleButton = findViewById(R.id.unitToggleButton)
        distanceOverlay = findViewById(R.id.distanceOverlay)
        viewArModelsButton = findViewById(R.id.viewArModelsButton)

        instructionText.text = "Tap two points to measure"
        objectStatusText.text = "Scanning..."

        viewArModelsButton.setOnClickListener {
            startActivity(Intent(this, ModelViewerActivity::class.java))
        }

        resetButton.setOnClickListener { clearMeasurement() }

        unitToggleButton.setOnClickListener {
            useCm = !useCm
            unitToggleButton.text = if (useCm) "CM" else "IN"
        }

        arView.planeRenderer.isVisible = true
        arView.planeRenderer.isShadowReceiver = false

        createReticle()

        arView.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                handleTap(event)
            }
            true
        }
    }

    override fun onResume() {
        super.onResume()

        arView.configureSession { session, config ->
            config.planeFindingMode =
                Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
            config.lightEstimationMode =
                Config.LightEstimationMode.ENVIRONMENTAL_HDR
            config.focusMode = Config.FocusMode.AUTO
        }

        arView.onSessionUpdated = { _, frame ->
            handleLight(frame)
            updateReticle(frame)
            animateReticle()
            runObjectDetection(frame)
        }
    }

    // ---------------- TAP MEASUREMENT ----------------

    private fun handleTap(event: MotionEvent) {

        val frame = arView.frame ?: return

        val hit = frame.hitTest(event).firstOrNull {
            val trackable = it.trackable
            trackable is Plane &&
                    trackable.trackingState == TrackingState.TRACKING &&
                    trackable.isPoseInPolygon(it.hitPose)
        } ?: return

        val anchorNode = createPointNode(hit.createAnchor())

        if (firstAnchorNode == null) {
            firstAnchorNode = anchorNode
            instructionText.text = "Select second point"
        } else {
            secondAnchorNode = anchorNode
            drawPremiumLine(firstAnchorNode!!, secondAnchorNode!!)
            calculateDistance(firstAnchorNode!!, secondAnchorNode!!)
            firstAnchorNode = null
            instructionText.text = "Tap two points to measure"
        }
    }

    private fun createPointNode(anchor: Anchor): AnchorNode {
        val node = AnchorNode(arView.engine, anchor)

        val sphere = ModelNode(
            modelInstance = arView.modelLoader.createModelInstance("reticle.glb"),
            scaleToUnits = 1f
        ).apply {
            scale = Scale(0.01f)
        }

        node.addChildNode(sphere)
        arView.addChildNode(node)
        return node
    }

    private fun drawPremiumLine(node1: AnchorNode, node2: AnchorNode) {

        lineNode?.let { arView.removeChildNode(it) }

        val p1 = node1.worldPosition
        val p2 = node2.worldPosition

        val distance = sqrt(
            (p2.x - p1.x).let { it * it } +
                    (p2.y - p1.y).let { it * it } +
                    (p2.z - p1.z).let { it * it }
        )

        lineNode = ModelNode(
            modelInstance = arView.modelLoader.createModelInstance("reticle.glb"),
            scaleToUnits = 1f
        ).apply {

            worldPosition = Position(
                (p1.x + p2.x) / 2f,
                (p1.y + p2.y) / 2f,
                (p1.z + p2.z) / 2f
            )

            lookAt(p2)

            // Premium thin cylinder style
            scale = Scale(0.005f, 0.005f, distance)

            isShadowCaster = false
            isShadowReceiver = false
        }

        arView.addChildNode(lineNode!!)
    }

    private fun calculateDistance(node1: AnchorNode, node2: AnchorNode) {

        val p1 = node1.worldPosition
        val p2 = node2.worldPosition

        val distanceMeters = sqrt(
            (p2.x - p1.x).let { it * it } +
                    (p2.y - p1.y).let { it * it } +
                    (p2.z - p1.z).let { it * it }
        )

        val value = if (useCm)
            distanceMeters * 100f
        else
            distanceMeters * 39.37f

        val unit = if (useCm) "cm" else "in"

        distanceOverlay.text =
            String.format("%.1f %s", value, unit)

        distanceOverlay.visibility = View.VISIBLE
    }

    private fun clearMeasurement() {
        firstAnchorNode?.let { arView.removeChildNode(it) }
        secondAnchorNode?.let { arView.removeChildNode(it) }
        lineNode?.let { arView.removeChildNode(it) }
        firstAnchorNode = null
        secondAnchorNode = null
        lineNode = null
        distanceOverlay.visibility = View.GONE
    }

    // ---------------- OBJECT DETECTION ----------------

    private fun runObjectDetection(frame: Frame) {

        val currentTime = System.currentTimeMillis()
        if (currentTime - lastDetectionTime < detectionInterval) return
        lastDetectionTime = currentTime

        try {
            val image = frame.acquireCameraImage()
            image.close()

            val bitmap = Bitmap.createBitmap(
                frame.camera.textureIntrinsics.imageDimensions[0],
                frame.camera.textureIntrinsics.imageDimensions[1],
                Bitmap.Config.ARGB_8888
            )

            val results: List<Detection> =
                objectDetectorHelper.detect(bitmap)

            runOnUiThread {
                boundingBoxOverlay.results = results
                boundingBoxOverlay.invalidate()

                objectStatusText.text =
                    if (results.isNotEmpty()) "Object Detected"
                    else "Scanning..."
            }

        } catch (_: Exception) {}
    }

    // ---------------- IMPROVED LOW LIGHT ----------------

    private fun handleLight(frame: Frame) {

        try {
            val image = frame.acquireCameraImage()
            val buffer = image.planes[0].buffer

            var sum = 0L
            val sampleSize = 5000
            val remaining = buffer.remaining()
            val step = (remaining / sampleSize).coerceAtLeast(1)

            var count = 0
            var i = 0

            while (i < remaining) {
                sum += buffer.get(i).toInt() and 0xFF
                count++
                i += step
            }

            val averageLuma = sum / count
            image.close()

            lowLightOverlay.visibility =
                if (averageLuma < 10) View.VISIBLE
                else View.GONE

        } catch (_: Exception) {}
    }

    // ---------------- RETICLE ----------------

    private fun updateReticle(frame: Frame) {

        val hit = frame.hitTest(
            arView.width / 2f,
            arView.height / 2f
        ).firstOrNull {
            val trackable = it.trackable
            trackable is Plane &&
                    trackable.trackingState == TrackingState.TRACKING &&
                    trackable.isPoseInPolygon(it.hitPose)
        }

        if (hit != null) {
            val pose = hit.hitPose
            reticleNode.worldPosition =
                Position(pose.tx(), pose.ty(), pose.tz())
            reticleNode.isVisible = true
        } else {
            reticleNode.isVisible = false
        }
    }

    private fun createReticle() {
        reticleNode = ModelNode(
            modelInstance = arView.modelLoader.createModelInstance("reticle.glb"),
            scaleToUnits = 1f
        ).apply { isVisible = false }

        arView.addChildNode(reticleNode)
    }

    private fun animateReticle() {
        reticleNode.rotation =
            reticleNode.rotation!!.copy(
                y = reticleNode.rotation!!.y + 1f
            )
    }
}