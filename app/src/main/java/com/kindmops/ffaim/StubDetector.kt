package com.kindmops.ffaim

import android.graphics.Bitmap

class StubDetector(private val width: Int, private val height: Int) : Detector {
    override fun detect(frame: Bitmap): List<Detector.Detection> {
        val cx = width * 0.5f
        val cy = height * 0.35f
        return listOf(Detector.Detection(cx - 30f, cy - 40f, 60f, 80f, 0.95f))
    }
}