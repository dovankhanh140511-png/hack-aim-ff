package com.kindmops.ffaim

import kotlin.math.hypot
import kotlin.random.Random

class AimEngine {
    var nudgeStrength = 0.15f
    var smoothing = 0.35f
    var headOffsetY = 0f
    var maxRange = 240f
    var deadzone = 2.5f
    var maxStep = 8f
    var jitterPx = 1.5f

    private var accX = 0f
    private var accY = 0f

    data class Target(val x: Float, val y: Float, val score: Float)

    fun tick(crossX: Float, crossY: Float, target: Target?): Pair<Float, Float>? {
        if (target == null) { accX *= 0.8f; accY *= 0.8f; return null }
        val tx = target.x
        val ty = target.y + headOffsetY
        val dx = tx - crossX
        val dy = ty - crossY
        val dist = hypot(dx, dy)
        if (dist > maxRange || dist < deadzone) { accX *= 0.8f; accY *= 0.8f; return null }
        val wantX = dx * nudgeStrength
        val wantY = dy * nudgeStrength
        accX += (wantX - accX) * smoothing
        accY += (wantY - accY) * smoothing
        accX = accX.coerceIn(-maxStep, maxStep)
        accY = accY.coerceIn(-maxStep, maxStep)
        val jx = (Random.nextFloat() * 2f - 1f) * jitterPx
        val jy = (Random.nextFloat() * 2f - 1f) * jitterPx
        return (accX + jx) to (accY + jy)
    }
}