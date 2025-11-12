package com.example.financemonitoring2

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.util.Log
import android.view.MotionEvent
import android.view.View
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

class BalanceChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val linePaint = Paint().apply {
        color = Color.BLUE
        strokeWidth = 5f
        style = Paint.Style.STROKE
    }
    private val gridPaint = Paint().apply {
        color = Color.GRAY
        strokeWidth = 2f
        style = Paint.Style.STROKE
    }
    private val labelPaint = Paint().apply {
        textSize = 24f
        style = Paint.Style.FILL
    }
    private var balances: List<Double> = emptyList()
    private var dates: List<LocalDate> = emptyList()
    private var offsetX = 0f
    private var scale = 1f
    private var lastTouchX = 0f
    private var isDragging = true
    private var lastPinchDistance = 0f
    private val axisMargin = 100f

    fun setBalances(newBalances: List<Double>) {
        balances = newBalances
        dates = List(newBalances.size) { LocalDate.now().plusDays(it.toLong()) }
        offsetX = 0f
        scale = 1f
        Log.d("FinanceMonitor", "setBalances: ${newBalances.size} balances, view size: ${width}x${height}")
        requestLayout()
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastTouchX = event.x
                isDragging = true
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (isDragging && event.pointerCount == 1) {
                    val dx = event.x - lastTouchX
                    offsetX += dx
                    lastTouchX = event.x
                    invalidate()
                } else if (event.pointerCount == 2) {
                    isDragging = false
                    val distance = Math.hypot(
                        (event.getX(0) - event.getX(1)).toDouble(),
                        (event.getY(0) - event.getY(1)).toDouble()
                    ).toFloat()
                    if (lastPinchDistance == 0f) {
                        lastPinchDistance = distance
                    } else {
                        val scaleChange = distance / lastPinchDistance
                        scale *= scaleChange
                        lastPinchDistance = distance
                        invalidate()
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                isDragging = event.pointerCount <= 1
                lastPinchDistance = 0f
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) {
            Log.d("FinanceMonitor", "onDraw: View not ready, size: ${width}x${height}")
            return
        }
        if (balances.isEmpty()) {
            Log.d("FinanceMonitor", "onDraw: No balances to draw")
            return
        }
        Log.d("FinanceMonitor", "onDraw: Drawing ${balances.size} balances, size: ${width}x${height}")

        val width = width.toFloat()
        val height = height.toFloat()
        val chartWidth = width - axisMargin
        val chartHeight = height - axisMargin
        val maxBalance = balances.maxOrNull() ?: 0.0
        val minBalance = balances.minOrNull() ?: 0.0
        val balanceRange = if (maxBalance == minBalance) 1.0 else maxBalance - minBalance

        // Draw y-axis grid lines and labels (RM100 intervals)
        val gridInterval = 100.0
        val minGrid = floor(minBalance / gridInterval) * gridInterval
        val maxGrid = ceil(maxBalance / gridInterval) * gridInterval
        val gridCount = ((maxGrid - minGrid) / gridInterval).toInt() + 1

        for (i in 0 until gridCount) {
            val balance = minGrid + i * gridInterval
            val y = chartHeight - ((balance - minBalance) / balanceRange * (chartHeight - 50f)).toFloat()
            if (y in axisMargin..height) {
                canvas.drawLine(axisMargin, y, width, y, gridPaint)
                labelPaint.color = if (balance < 0) Color.RED else Color.WHITE
                canvas.drawText("%.0f".format(balance), 0f, y - 5f, labelPaint)
            }
        }

        // Draw x-axis and date labels
        val scaledWidth = chartWidth * scale
        val pointSpacing = scaledWidth / max(1, balances.size - 1)
        for (i in balances.indices) {
            val x = axisMargin + i * pointSpacing + offsetX
            if (x in axisMargin..width) {
                val dateLabel = dates[i].format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
                labelPaint.color = Color.WHITE
                canvas.drawText(dateLabel, x, height - 5f, labelPaint)
            }
        }

        // Draw data points and lines
        val points = balances.mapIndexed { index, balance ->
            val x = axisMargin + index * pointSpacing + offsetX
            val y = chartHeight - ((balance - minBalance) / balanceRange * (chartHeight - 50f)).toFloat()
            x to y
        }

        // Draw lines
        for (i in 0 until points.size - 1) {
            val (x1, y1) = points[i]
            val (x2, y2) = points[i + 1]
            if (x1 in axisMargin..width && x2 in axisMargin..width) {
                canvas.drawLine(x1, y1, x2, y2, linePaint)
            }
        }

        // Draw data labels
        points.forEachIndexed { index, (x, y) ->
            if (x in axisMargin..width) {
                val balance = balances[index]
                labelPaint.color = if (balance < 0) Color.RED else Color.WHITE
                val label = "%.2f".format(balance)
                canvas.drawText(label, x, y - 10f, labelPaint)
            }
        }
    }
}