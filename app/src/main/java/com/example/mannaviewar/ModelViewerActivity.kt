package com.example.mannaviewar

import android.app.AlertDialog
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import androidx.appcompat.app.AppCompatActivity
import com.google.ar.core.Config
import com.google.ar.core.Plane
import com.google.ar.core.TrackingState
import io.github.sceneview.SceneView
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale

class ModelViewerActivity : AppCompatActivity() {

    private lateinit var arView: ARSceneView
    private lateinit var previewSceneView: SceneView
    private lateinit var previewContainer: FrameLayout

    private lateinit var backButton: ImageButton
    private lateinit var modelsButton: ImageButton
    private lateinit var startArButton: Button
    private lateinit var resetModelButton: Button

    private var selectedModelFile: String? = null

    private var previewNode: ModelNode? = null
    private var anchorNode: AnchorNode? = null
    private var placedModelNode: ModelNode? = null

    private var placementMode = false

    private val availableModels = arrayOf(
        "ambulance.glb",
        "firetruck.glb",
        "delivery.glb",
        "garbage-truck.glb",
        "hatchback-sports.glb",
        "kart-oobi.glb"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_model_viewer)

        arView = findViewById(R.id.arView)
        previewSceneView = findViewById(R.id.previewSceneView)
        previewContainer = findViewById(R.id.previewContainer)

        backButton = findViewById(R.id.backButton)
        modelsButton = findViewById(R.id.modelsButton)
        startArButton = findViewById(R.id.startArButton)
        resetModelButton = findViewById(R.id.resetModelButton)

        setupAR()

        backButton.setOnClickListener { finish() }

        modelsButton.setOnClickListener { showModelPicker() }

        startArButton.setOnClickListener {
            if (selectedModelFile != null) {
                previewContainer.visibility = View.GONE
                placementMode = true
            }
        }

        resetModelButton.setOnClickListener { removePlacedModel() }
    }


    private fun setupAR() {

        arView.planeRenderer.isVisible = true

        arView.configureSession { _, config ->
            config.planeFindingMode =
                Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
        }

        arView.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP && placementMode) {
                placeModel(event)
            }
            true
        }
    }

    // ---------------- MODEL PICKER ----------------

    private fun showModelPicker() {
        AlertDialog.Builder(this)
            .setTitle("Select Model")
            .setItems(availableModels) { _, which ->
                selectedModelFile = availableModels[which]
                placementMode = false
                showPreviewModel()
            }
            .show()
    }

    // ---------------- PREVIEW (SCREEN FIXED) ----------------

    private fun showPreviewModel() {

        if (selectedModelFile == null) return

        previewContainer.visibility = View.VISIBLE

        previewNode?.let { previewSceneView.removeChildNode(it) }

        try {
            previewNode = ModelNode(
                modelInstance = previewSceneView.modelLoader
                    .createModelInstance(selectedModelFile!!),
                scaleToUnits = 1f
            ).apply {
                scale = Scale(0.5f)
                position = Position(0f, -0.3f, -2f)
            }

            previewSceneView.addChildNode(previewNode!!)

        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    // ---------------- PLACE MODEL ----------------

    private fun placeModel(event: MotionEvent) {

        val frame = arView.frame ?: return

        val hit = frame.hitTest(event).firstOrNull {
            val trackable = it.trackable
            trackable is Plane &&
                    trackable.trackingState == TrackingState.TRACKING &&
                    trackable.isPoseInPolygon(it.hitPose)
        } ?: return

        removePlacedModel()

        anchorNode = AnchorNode(arView.engine, hit.createAnchor())
        arView.addChildNode(anchorNode!!)

        try {
            placedModelNode = ModelNode(
                modelInstance = arView.modelLoader
                    .createModelInstance(selectedModelFile!!),
                scaleToUnits = 1f
            ).apply {
                scale = Scale(0.3f)
                isEditable = true
            }

            anchorNode!!.addChildNode(placedModelNode!!)

        } catch (e: Exception) {
            e.printStackTrace()
        }

        placementMode = false
    }

    // ---------------- REMOVE ----------------

    private fun removePlacedModel() {
        anchorNode?.let { arView.removeChildNode(it) }
        anchorNode = null
        placedModelNode = null
    }
}
