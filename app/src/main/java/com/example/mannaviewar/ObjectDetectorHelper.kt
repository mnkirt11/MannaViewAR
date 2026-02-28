package com.example.mannaviewar

import android.content.Context
import android.graphics.Bitmap
import org.tensorflow.lite.support.image.TensorImage
import org.tensorflow.lite.task.vision.detector.ObjectDetector
import org.tensorflow.lite.task.vision.detector.Detection

class ObjectDetectorHelper(context: Context) {

    private val detector: ObjectDetector

    init {
        val options = ObjectDetector.ObjectDetectorOptions.builder()
            .setMaxResults(5)            // Detect up to 5 objects
            .setScoreThreshold(0.5f)     // Minimum confidence
            .build()

        detector = ObjectDetector.createFromFileAndOptions(
            context,
            "detect.tflite",             // File in assets folder
            options
        )
    }

    fun detect(bitmap: Bitmap): List<Detection> {
        val tensorImage = TensorImage.fromBitmap(bitmap)
        return detector.detect(tensorImage)
    }
}