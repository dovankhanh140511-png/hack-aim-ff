package com.kindmops.ffaim

import android.content.Context
import android.graphics.Bitmap
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.support.common.FileUtil
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer

class ScreenDetector(
    context: Context,
    modelAsset: String = "ff_head.tflite",
    private val inputSize: Int = 320,
    private val confThreshold: Float = 0.45f,
) : Detector {

    private val interpreter: Interpreter? = runCatching {
        val model: MappedByteBuffer = FileUtil.loadMappedFile(context, modelAsset)
        Interpreter(model, Interpreter.Options().apply { setNumThreads(4) })
    }.getOrNull()

    private val inputBuf: ByteBuffer = ByteBuffer
        .allocateDirect(1 * inputSize * inputSize * 3 * 4)
        .order(ByteOrder.nativeOrder())

    private val output = Array(1) { Array(25200) { FloatArray(5) } }

    override fun detect(frame: Bitmap): List<Detector.Detection> {
        val interp = interpreter ?: return emptyList()
        val scaled = Bitmap.createScaledBitmap(frame, inputSize, inputSize, true)
        inputBuf.rewind()
        val px = IntArray(inputSize * inputSize)
        scaled.getPixels(px, 0, inputSize, 0, 0, inputSize, inputSize)
        for (p in px) {
            inputBuf.putFloat(((p shr 16) and 0xFF) / 255f)
            inputBuf.putFloat(((p shr 8) and 0xFF) / 255f)
            inputBuf.putFloat((p and 0xFF) / 255f)
        }
        inputBuf.rewind()
        runCatching { interp.run(inputBuf, output) }.onFailure { scaled.recycle(); return emptyList() }
        val out: List<Detector.Detection> = buildList {
            for (row in output[0]) {
                val conf = row[4]
                if (conf < confThreshold) continue
                val cx = row[0] * frame.width
                val cy = row[1] * frame.height
                val w = row[2] * frame.width
                val h = row[3] * frame.height
                add(Detector.Detection(cx - w / 2, cy - h / 2, w, h, conf))
            }
        }
        scaled.recycle()
        return out
    }

    fun close() { interpreter?.close() }
}