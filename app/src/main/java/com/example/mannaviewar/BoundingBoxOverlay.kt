package com.example.mannaviewar

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import org.tensorflow.lite.task.vision.detector.Detection

class BoundingBoxOverlay @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var results: List<Detection> = emptyList()

    private val boxPaint = Paint().apply {
        color = Color.GREEN
        style = Paint.Style.STROKE
        strokeWidth = 6f
        isAntiAlias = true
    }

    private val textPaint = Paint().apply {
        color = Color.GREEN
        textSize = 40f
        isAntiAlias = true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        for (detection in results) {

            val box: RectF = detection.boundingBox

            canvas.drawRect(box, boxPaint)

            val label = detection.categories.firstOrNull()?.label ?: "Object"
            val score = detection.categories.firstOrNull()?.score ?: 0f

            canvas.drawText(
                "$label ${(score * 100).toInt()}%",
                box.left,
                box.top - 10,
                textPaint
            )
        }
    }
}