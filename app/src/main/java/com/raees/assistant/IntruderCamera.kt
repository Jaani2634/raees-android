package com.raees.assistant

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileOutputStream

/**
 * Front camera se khamoshi se photo: na preview, na awaz, na flash.
 * Sirf intruder ki photo ke liye, user ki permission se.
 *
 * - Camera permission na ho to photo nahi banti, null milta hai.
 * - Background se camera kholna system kabhi kabhi block kar deta hai,
 *   tab bhi null milta hai aur baaki kaam (record, notification) phir
 *   bhi hota hai. Photo ka na banna koi crash nahi hai.
 * - 8 second ka timeout hai: camera na khule to khamoshi se ruk jata hai.
 */
object IntruderCamera {

    private const val TAG = "RaeesIntruderCamera"
    private const val TIMEOUT_MS = 8000L

    fun captureFrontPhoto(context: Context, outFile: File, onDone: (File?) -> Unit) {
        Thread {
            var finished = false
            val thread = HandlerThread("RaeesIntruderCamera").apply { start() }
            val handler = Handler(thread.looper)
            fun finish(file: File?) {
                if (finished) return
                finished = true
                thread.quitSafely()
                onDone(file)
            }
            try {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) !=
                    PackageManager.PERMISSION_GRANTED
                ) {
                    finish(null)
                    return@Thread
                }
                val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                val cameraId = manager.cameraIdList.firstOrNull { id ->
                    manager.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
                } ?: run {
                    finish(null)
                    return@Thread
                }
                val reader = ImageReader.newInstance(1280, 720, ImageFormat.JPEG, 1)
                reader.setOnImageAvailableListener({ r ->
                    try {
                        val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
                        val buffer = image.planes[0].buffer
                        val bytes = ByteArray(buffer.remaining())
                        buffer.get(bytes)
                        image.close()
                        FileOutputStream(outFile).use { it.write(bytes) }
                        finish(outFile)
                    } catch (e: Exception) {
                        Log.e(TAG, "Photo save failed: ${e.message}")
                        finish(null)
                    }
                }, handler)
                handler.postDelayed({ finish(null) }, TIMEOUT_MS)
                manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        try {
                            val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
                            request.addTarget(reader.surface)
                            request.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                            camera.createCaptureSession(
                                listOf(reader.surface),
                                object : CameraCaptureSession.StateCallback() {
                                    override fun onConfigured(session: CameraCaptureSession) {
                                        try {
                                            session.capture(request.build(), null, handler)
                                        } catch (e: Exception) {
                                            Log.e(TAG, "Capture failed: ${e.message}")
                                            finish(null)
                                            try { camera.close() } catch (ignored: Exception) {}
                                        }
                                    }

                                    override fun onConfigureFailed(session: CameraCaptureSession) {
                                        finish(null)
                                        try { camera.close() } catch (ignored: Exception) {}
                                    }
                                },
                                handler
                            )
                        } catch (e: Exception) {
                            Log.e(TAG, "Camera open failed: ${e.message}")
                            finish(null)
                            try { camera.close() } catch (ignored: Exception) {}
                        }
                    }

                    override fun onDisconnected(camera: CameraDevice) {
                        try { camera.close() } catch (ignored: Exception) {}
                        finish(null)
                    }

                    override fun onError(camera: CameraDevice, error: Int) {
                        try { camera.close() } catch (ignored: Exception) {}
                        finish(null)
                    }
                }, handler)
            } catch (e: Exception) {
                Log.e(TAG, "Camera capture failed: ${e.message}")
                finish(null)
            }
        }.start()
    }
}
