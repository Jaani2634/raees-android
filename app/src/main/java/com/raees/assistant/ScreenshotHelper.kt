package com.raees.assistant

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.util.Log
import androidx.activity.result.ActivityResultLauncher
import java.io.File
import java.io.FileOutputStream

/**
 * Screen ka screenshot: sirf tab jab user ne ek dafa MediaProjection
 * permission di ho. Permission system ki dialog se milti hai, app khud
 * nahi le sakti.
 *
 * - Permission na ho to screenshot nahi banta, photo phir bhi banti hai.
 * - MediaProjection token sirf tab tak valid rehta hai jab tak app ka
 *   process zinda ho. Phone restart ya app band ho to permission dobara
 *   deni hoti hai, settings me button hai.
 * - Screenshot sirf intruder record ke liye banta hai, aur sirf phone
 *   par save hota hai, kahin upload nahi hota.
 */
object ScreenshotHelper {

    private const val TAG = "RaeesScreenshot"
    private var projection: MediaProjection? = null

    fun isGranted(): Boolean = projection != null

    fun requestPermission(activity: Activity, launcher: ActivityResultLauncher<Intent>) {
        val manager = activity.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        launcher.launch(manager.createScreenCaptureIntent())
    }

    fun onPermissionGranted(context: Context, resultCode: Int, data: Intent) {
        try {
            val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = manager.getMediaProjection(resultCode, data)
        } catch (e: Exception) {
            Log.e(TAG, "MediaProjection failed: ${e.message}")
            projection = null
        }
    }

    fun captureScreenshot(context: Context, outFile: File, onDone: (File?) -> Unit) {
        val proj = projection ?: run {
            onDone(null)
            return
        }
        Thread {
            var display: VirtualDisplay? = null
            var reader: ImageReader? = null
            try {
                val metrics = context.resources.displayMetrics
                val width = metrics.widthPixels
                val height = metrics.heightPixels
                reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
                display = proj.createVirtualDisplay(
                    "RaeesIntruder",
                    width, height, metrics.densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    reader.surface, null, null
                )
                Thread.sleep(600)
                val image = reader.acquireLatestImage()
                if (image == null) {
                    onDone(null)
                    return@Thread
                }
                val plane = image.planes[0]
                val rowStride = plane.rowStride
                val pixelStride = plane.pixelStride
                val rowPadding = rowStride - pixelStride * width
                val bmp = Bitmap.createBitmap(
                    width + rowPadding / pixelStride, height, Bitmap.Config.ARGB_8888
                )
                bmp.copyPixelsFromBuffer(plane.buffer)
                image.close()
                val cropped = Bitmap.createBitmap(bmp, 0, 0, width, height)
                FileOutputStream(outFile).use { out ->
                    cropped.compress(Bitmap.CompressFormat.JPEG, 85, out)
                }
                bmp.recycle()
                cropped.recycle()
                onDone(outFile)
            } catch (e: Exception) {
                Log.e(TAG, "Screenshot failed: ${e.message}")
                onDone(null)
            } finally {
                try { display?.release() } catch (ignored: Exception) {}
                try { reader?.close() } catch (ignored: Exception) {}
            }
        }.start()
    }
}
