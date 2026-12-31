/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.call.impl.telemat

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.DisplayMetrics
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.getSystemService
import androidx.core.graphics.createBitmap
import androidx.lifecycle.lifecycleScope
import io.element.android.features.call.impl.services.CallForegroundService
import io.element.android.libraries.core.extensions.runCatchingExceptions
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds

private const val MAX_SIDE = 1280
private const val FRAME_MS = 80L
private const val JPEG_QUALITY = 70

// A still screen gives no new pictures; the page gets the last one again, for those who join meanwhile.
private const val REPEAT_AFTER_FRAMES = 12

/**
 * Shows the device's screen in the call: WebView can't capture it itself, so it gets pictures of it. To be created with
 * the activity, as Android asks the user through it.
 */
class ScreenShare(
    private val activity: ComponentActivity,
    private val onFrame: (ByteArray) -> Unit,
    private val onEnded: (note: String?) -> Unit,
    /** While Android asks, the call must not shrink into its little window. */
    private val onAskingChange: () -> Unit,
) {
    private val launcher = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        setAsking(false)
        val permission = result.data
        if (result.resultCode == Activity.RESULT_OK && permission != null) {
            activity.lifecycleScope.launch { begin(permission) }
        } else {
            onEnded(null)
        }
    }

    var isAsking = false
        private set
    private var capture: ScreenCapture? = null

    fun start() {
        if (isAsking || capture != null) return
        val manager = activity.getSystemService<MediaProjectionManager>() ?: return onEnded("This device can't share its screen")
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            manager.createScreenCaptureIntent()
        }
        setAsking(true)
        runCatchingExceptions { launcher.launch(intent) }.onFailure {
            Timber.w(it, "Couldn't ask to share the screen")
            setAsking(false)
            onEnded("This device can't share its screen")
        }
    }

    fun stop() {
        val capture = capture ?: return
        this.capture = null
        capture.stop()
        CallForegroundService.setSharingScreen(activity, false)
    }

    private suspend fun begin(permission: Intent) {
        runCatchingExceptions {
            // Android lets only a service that said so in its notification capture the screen.
            CallForegroundService.setSharingScreen(activity, true)
            withTimeoutOrNull(5.seconds) { CallForegroundService.isSharingScreen.first { it } } ?: error("The service didn't start")
            val projection = activity.getSystemService<MediaProjectionManager>()?.getMediaProjection(Activity.RESULT_OK, permission)
                ?: error("No projection")
            capture = ScreenCapture(activity, projection, onFrame) {
                activity.runOnUiThread {
                    // Ended from Android's status bar, or by locking the screen.
                    if (capture != null) {
                        stop()
                        onEnded(null)
                    }
                }
            }.also { it.start() }
        }.onFailure {
            Timber.w(it, "Couldn't share the screen")
            stop()
            CallForegroundService.setSharingScreen(activity, false)
            onEnded("Couldn't share the screen")
        }
    }

    private fun setAsking(isAsking: Boolean) {
        this.isAsking = isAsking
        onAskingChange()
    }
}

/** Takes pictures of the screen, on its own thread. */
private class ScreenCapture(
    context: Context,
    private val projection: MediaProjection,
    private val onFrame: (ByteArray) -> Unit,
    private val onStop: () -> Unit,
) {
    private class Size(val width: Int, val height: Int, val density: Int)

    private val screen = context.getSystemService<DisplayManager>()!!.getDisplay(Display.DEFAULT_DISPLAY)
    private val thread = HandlerThread("ScreenCapture").apply { start() }
    private val handler = Handler(thread.looper)
    private var size = currentSize()
    private var reader = newReader()
    private var display: VirtualDisplay? = null
    private var lastFrame: ByteArray? = null
    private var framesSinceNew = 0
    private var isStopped = false

    fun start() {
        projection.registerCallback(
            object : MediaProjection.Callback() {
                override fun onStop() = this@ScreenCapture.onStop()
            },
            handler,
        )
        display = projection.createVirtualDisplay(
            "Telemat call",
            size.width,
            size.height,
            size.density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            handler,
        )
        handler.post(::tick)
    }

    fun stop() {
        handler.post {
            isStopped = true
            display?.release()
            reader.close()
            runCatchingExceptions { projection.stop() }
            thread.quitSafely()
        }
    }

    private fun tick() {
        if (isStopped) return
        runCatchingExceptions { takeFrame() }.onFailure { Timber.w(it, "Couldn't take a picture of the screen") }
        handler.postDelayed(::tick, FRAME_MS)
    }

    private fun takeFrame() {
        followRotation()
        val image = reader.acquireLatestImage()
        if (image != null) {
            framesSinceNew = 0
            onFrame(image.use { it.toJpeg() }.also { lastFrame = it })
        } else if (++framesSinceNew >= REPEAT_AFTER_FRAMES) {
            framesSinceNew = 0
            lastFrame?.let(onFrame)
        }
    }

    private fun followRotation() {
        val now = currentSize()
        if (now.width == size.width && now.height == size.height) return
        size = now
        val old = reader
        reader = newReader()
        display?.resize(size.width, size.height, size.density)
        display?.surface = reader.surface
        old.close()
    }

    private fun newReader() = ImageReader.newInstance(size.width, size.height, PixelFormat.RGBA_8888, 2)

    @Suppress("DEPRECATION")
    private fun currentSize(): Size {
        val metrics = DisplayMetrics().also { screen.getRealMetrics(it) }
        val scale = (MAX_SIDE.toFloat() / maxOf(metrics.widthPixels, metrics.heightPixels)).coerceAtMost(1f)
        // Video encoders want even sizes.
        fun Int.scaled() = (this * scale / 2).roundToInt() * 2
        return Size(metrics.widthPixels.scaled(), metrics.heightPixels.scaled(), (metrics.densityDpi * scale).roundToInt())
    }

    private fun Image.toJpeg(): ByteArray {
        val plane = planes[0]
        // The rows can be longer than the picture.
        val padded = createBitmap(plane.rowStride / plane.pixelStride, height)
        padded.copyPixelsFromBuffer(plane.buffer)
        val picture = if (padded.width == width) padded else Bitmap.createBitmap(padded, 0, 0, width, height)
        val output = ByteArrayOutputStream()
        picture.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)
        if (picture !== padded) picture.recycle()
        padded.recycle()
        return output.toByteArray()
    }
}
