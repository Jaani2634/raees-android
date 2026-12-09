package com.raees.assistant

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.os.Environment
import android.util.Log
import java.io.File
import java.io.FileOutputStream

/**
 * Vision v0.2.0 Step 1: photo aur file se Vision (plan Section 8).
 *
 * Sources (Step 1 mein pipeline ki buniyad; full OCR/scene Step 2):
 * - Gallery photo, screenshot, downloaded image, forwarded/shared
 *   image: file ya bitmap do, wahi on-device pipeline chalegi jo
 *   live camera par chalti hai (VisionDetector).
 * - Video file: frames aik aik kar ke (zyada se zyada 3 frames,
 *   0s, 1s, 2s), poori video aik sath nahi.
 *
 * Handling (plan Section 8): photo ya file sirf tab parhi jati
 * hai jab user khud de ya chune, background mein gallery scan
 * nahi hoti. Photo save sirf tab hoti hai jab user kahe
 * (savePhotoOnRequest). Face ka data sirf phone par, server par
 * kuch nahi jata (Step 1 mein upload hai hi nahi).
 *
 * Emulator note: emulator par asal gallery photo nahi hoti, is
 * liye test hook synthetic bitmap banata hai (Canvas se text +
 * shapes) aur file-decode ka rasta saveTestPhoto se likh kar
 * dobara parh kar verify hota hai. Synthetic hone ka zikr log
 * mein saaf hota hai, fake real photo nahi.
 *
 * Sab kaam background thread par chalana (file decode aur ML Kit
 * block karte hain). lastBitmap sirf test hook ke save action ke
 * liye hai.
 */
object VisionPhoto {

    private const val TAG = "RaeesVision"
    private const val MAX_FRAMES = 3
    private const val TEST_PHOTO_NAME = "vision-test.png"
    private const val MAX_DECODE_SIDE_PX = 1280

    @Volatile
    var lastBitmap: Bitmap? = null
        private set

    /**
     * Test ke liye synthetic bitmap: dark background par safed
     * text "RAEES 123" aur aik rectangle + circle. OCR ke liye
     * asal text hai (Canvas font se), object detection ke liye
     * shapes hain. Emulator par asal photo na hone ka honest
     * substitute hai, real photo ka dawa nahi.
     */
    fun syntheticTestBitmap(): Bitmap {
        val width = 640
        val height = 360
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.parseColor("#02080F"))
        val textPaint = Paint().apply {
            color = Color.WHITE
            textSize = 64f
            typeface = Typeface.DEFAULT_BOLD
            isAntiAlias = true
        }
        canvas.drawText("RAEES 123", 60f, 150f, textPaint)
        val shapePaint = Paint().apply {
            color = Color.parseColor("#00E5FF")
            style = Paint.Style.STROKE
            strokeWidth = 8f
            isAntiAlias = true
        }
        canvas.drawRect(60f, 200f, 300f, 300f, shapePaint)
        canvas.drawCircle(480f, 250f, 50f, shapePaint)
        return bitmap
    }

    /** Bitmap par detection chalao, source ka naam log mein. */
    fun analyseBitmap(
        bitmap: Bitmap,
        source: String,
        mode: VisionMode = VisionMode.DEKHO
    ): VisionDetector.VisionResult {
        lastBitmap = bitmap
        val result = VisionDetector.analyse(bitmap, mode)
        Log.d(
            TAG,
            "vision photo ok source=$source objects=${result.objects.size} " +
                "faces=${result.faces} textLen=${result.text.length} text=${result.text.take(40)} ran=${result.ran} reason=${result.reason}"
        )
        return result
    }

    /**
     * Image file (gallery / screenshot / downloaded / shared) parho
     * aur analyse karo. File na ho ya decode na ho to honest
     * result (ran=false, reason mein wajah).
     */
    fun analyseImageFile(
        path: String,
        source: String,
        mode: VisionMode = VisionMode.DEKHO
    ): VisionDetector.VisionResult {
        val file = File(path)
        if (!file.exists()) {
            Log.d(TAG, "vision photo not found source=$source path=$path")
            return VisionDetector.VisionResult(
                objects = emptyList(), faces = 0, text = "",
                ran = false, reason = "file not found: $path"
            )
        }
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, options)
        var sample = 1
        val longest = maxOf(options.outWidth, options.outHeight)
        while (longest / sample > MAX_DECODE_SIDE_PX) sample *= 2
        val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = BitmapFactory.decodeFile(path, decodeOptions)
            ?: return VisionDetector.VisionResult(
                objects = emptyList(), faces = 0, text = "",
                ran = false, reason = "decode failed: $path"
            )
        return analyseBitmap(bitmap, source, mode)
    }

    /**
     * Video file ke frames aik aik kar ke analyse karo (zyada se
     * zyada 3 frames: 0s, 1s, 2s). File na ho to khali list aur
     * reason log mein.
     */
    fun analyseVideoFile(
        path: String,
        mode: VisionMode = VisionMode.DEKHO
    ): List<VisionDetector.VisionResult> {
        val file = File(path)
        if (!file.exists()) {
            Log.d(TAG, "vision video not found path=$path")
            return emptyList()
        }
        val retriever = MediaMetadataRetriever()
        val results = mutableListOf<VisionDetector.VisionResult>()
        try {
            retriever.setDataSource(path)
            for (frameIndex in 0 until MAX_FRAMES) {
                val frame = retriever.getFrameAtTime(
                    frameIndex * 1_000_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                ) ?: continue
                lastBitmap = frame
                results.add(VisionDetector.analyse(frame, mode))
            }
        } catch (e: Exception) {
            Log.d(TAG, "vision video failed path=$path reason=${e.message}")
        } finally {
            try { retriever.release() } catch (ignored: Exception) {}
        }
        val totalObjects = results.sumOf { it.objects.size }
        Log.d(
            TAG,
            "vision video ok path=$path frames=${results.size} objectsTotal=$totalObjects"
        )
        return results
    }

    /**
     * Test photo file (saveTestPhoto ne jahan likhi). Photo hook
     * kind=downloaded par is file ko dobara parhta hai, taake
     * real file-decode ka rasta verify ho.
     */
    fun testPhotoFile(context: Context): File {
        val dir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
            "Raees"
        )
        return File(dir, TEST_PHOTO_NAME)
    }

    /**
     * Test hook ke liye: synthetic bitmap ko app ki Pictures
     * folder mein likho aur rasta wapas do. Sirf test ke liye hai;
     * user ki photo yahan se save nahi hoti.
     */
    fun saveTestPhoto(context: Context, bitmap: Bitmap): File? {
        return try {
            val dir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                "Raees"
            ).apply { mkdirs() }
            val outFile = File(dir, TEST_PHOTO_NAME)
            FileOutputStream(outFile).use { stream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
            Log.d(TAG, "vision test photo saved path=${outFile.absolutePath}")
            outFile
        } catch (e: Exception) {
            Log.d(TAG, "vision test photo save failed reason=${e.message}")
            null
        }
    }

    /**
     * Photo save sirf jab user kahe (hard rule). VisionActivity ka
     * Save button aur test hook ka save action yahi chalate hain.
     * Video kabhi save nahi hoti, is function se bhi nahi.
     */
    fun savePhotoOnRequest(context: Context, bitmap: Bitmap): File? {
        return try {
            val dir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                "Raees"
            ).apply { mkdirs() }
            val name = "raees-vision-${System.currentTimeMillis()}.png"
            val outFile = File(dir, name)
            FileOutputStream(outFile).use { stream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
            Log.d(TAG, "vision save ok path=${outFile.absolutePath}")
            outFile
        } catch (e: Exception) {
            Log.d(TAG, "vision save failed reason=${e.message}")
            null
        }
    }
}
