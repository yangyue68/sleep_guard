package com.sleepguard.app.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import androidx.core.content.ContextCompat

/** 控制设备后置闪光灯，不打开相机预览。 */
object TorchController {
    @Volatile
    var isEnabled: Boolean = false
        private set

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    fun hasFlash(context: Context): Boolean = findCameraId(context) != null

    fun setEnabled(context: Context, enabled: Boolean): Boolean {
        if (!hasPermission(context)) return false
        val manager = context.getSystemService(CameraManager::class.java)
        val cameraId = findCameraId(context) ?: return false
        return try {
            manager.setTorchMode(cameraId, enabled)
            isEnabled = enabled
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun findCameraId(context: Context): String? {
        return try {
            val manager = context.getSystemService(CameraManager::class.java)
            val candidates = manager.cameraIdList.filter { id ->
                manager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            candidates.firstOrNull { id ->
                manager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: candidates.firstOrNull()
        } catch (_: Exception) {
            null
        }
    }
}
