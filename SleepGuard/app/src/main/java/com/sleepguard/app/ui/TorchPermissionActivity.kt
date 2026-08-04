package com.sleepguard.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.sleepguard.app.service.LockAccessibilityService
import com.sleepguard.app.util.TorchController

/** 锁定页首次使用手电筒时，负责请求相机权限并立即点亮。 */
class TorchPermissionActivity : AppCompatActivity() {

    companion object {
        private const val REQUEST_CAMERA = 100
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (TorchController.hasPermission(this)) {
            turnOnAndFinish()
        } else {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), REQUEST_CAMERA)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CAMERA && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            turnOnAndFinish()
        } else {
            Toast.makeText(this, "未获得相机权限，无法使用手电筒", Toast.LENGTH_LONG).show()
            finishAndRestoreLock()
        }
    }

    private fun turnOnAndFinish() {
        val message = if (TorchController.setEnabled(this, true)) {
            "手电筒已打开"
        } else {
            "无法打开手电筒，请确认设备支持闪光灯"
        }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        finishAndRestoreLock()
    }

    private fun finishAndRestoreLock() {
        finish()
        Handler(Looper.getMainLooper()).postDelayed({
            LockAccessibilityService.instance?.restoreLockOverlay()
        }, 200)
    }
}
