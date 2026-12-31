package com.kindmops.ffaim

import android.graphics.Bitmap

interface Detector {
    data class Detection(val x: Float, val y: Float, val w: Float, val h: Float, val confidence: Float)
    fun detect(frame: Bitmap): List<Detection>
}