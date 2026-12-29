package com.desarrollodroide.pagekeeper.ui.readablecontent

import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import kotlin.math.abs

internal class ArticleTap(context: Context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var candidate = false

    fun accept(event: MotionEvent, selecting: Boolean): Boolean {
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                candidate = !selecting
                false
            }
            MotionEvent.ACTION_UP -> {
                val tapped = candidate && !selecting && !moved(event) &&
                    event.eventTime - event.downTime < ViewConfiguration.getLongPressTimeout()
                candidate = false
                tapped
            }
            else -> {
                if (event.actionMasked != MotionEvent.ACTION_MOVE || moved(event) || selecting) {
                    candidate = false
                }
                false
            }
        }
    }

    private fun moved(event: MotionEvent): Boolean =
        abs(event.x - downX) > slop || abs(event.y - downY) > slop
}
