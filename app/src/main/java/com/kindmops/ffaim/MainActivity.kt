package com.kindmops.ffaim

import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.slider.Slider
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: android.content.SharedPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("cfg", MODE_PRIVATE)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 40, 40, 40)
        }

        fun slider(label: String, key: String, min: Float, max: Float, def: Float) {
            root.addView(TextView(this).apply { text = label })
            root.addView(Slider(this).apply {
                valueFrom = min; valueTo = max; stepSize = 0.01f
                value = prefs.getFloat(key, def)
                addOnChangeListener { _, v, _ -> prefs.edit().putFloat(key, v).apply() }
            })
        }

        slider("Nudge strength", "nudge", 0.05f, 0.5f, 0.15f)
        slider("Smoothing", "smooth", 0.1f, 0.9f, 0.35f)
        slider("Head offset Y (px)", "headY", -60f, 60f, 0f)
        slider("Range (px)", "range", 100f, 600f, 240f)

        root.addView(MaterialButton(this).apply {
            text = "Bật Accessibility Service"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        })
        root.addView(MaterialButton(this).apply {
            text = "Cấp quyền overlay"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
        })
        root.addView(MaterialButton(this).apply {
            text = "Bắt đầu aim assist"
            setOnClickListener { requestProjection() }
        })
        root.addView(MaterialButton(this).apply {
            text = "Kiểm tra cập nhật"
            setOnClickListener {
                MainScope().launch {
                    val checker = UpdateChecker(applicationContext, "dovankhanh140511-png/hack-aim-ff")
                    val rel = checker.checkLatest()
                    if (rel == null) {
                        Toast.makeText(this@MainActivity, "Không kiểm tra được", Toast.LENGTH_SHORT).show()
                        return@launch
                    }
                    val current = packageManager.getPackageInfo(packageName, 0).versionName ?: "0.0.0"
                    if (checker.isNewer(rel.version, current)) {
                        AlertDialog.Builder(this@MainActivity)
                            .setTitle("Có bản mới: ${rel.version}")
                            .setMessage("Bản hiện tại: $current\n\n${rel.notes.take(400)}")
                            .setPositiveButton("Tải về") { _, _ -> checker.openDownload(rel.downloadUrl) }
                            .setNegativeButton("Để sau", null)
                            .show()
                    } else {
                        Toast.makeText(this@MainActivity, "Đã là bản mới nhất ($current)", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        })

        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun requestProjection() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Chưa cấp quyền overlay", Toast.LENGTH_SHORT).show()
            return
        }
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        @Suppress("DEPRECATION")
        startActivityForResult(mpm.createScreenCaptureIntent(), 100)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 100 && resultCode == RESULT_OK && data != null) {
            OverlayService.projectionResultCode = resultCode
            OverlayService.projectionData = data
            startForegroundService(Intent(this, OverlayService::class.java))
        }
    }
}