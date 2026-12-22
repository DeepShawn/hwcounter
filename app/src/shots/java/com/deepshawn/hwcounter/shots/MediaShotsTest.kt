package com.deepshawn.hwcounter.shots

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.camera.core.ImageProxy
import androidx.test.core.app.ApplicationProvider
import com.deepshawn.hwcounter.recog.ImageUtils
import com.deepshawn.hwcounter.ui.screens.Analyzer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.lang.reflect.Proxy

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class MediaShotsTest {
    @Test fun missingGalleryImageReturnsWithoutCrashing() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val uri = Uri.fromFile(File(app.cacheDir, "expired-photo.jpg"))
        assertNull(ImageUtils.load(app, uri, 1600))
    }

    @Test fun previewsFitTheBatchBudgetAndPreserveAspectRatio() {
        val source = Bitmap.createBitmap(2048, 1024, Bitmap.Config.ARGB_8888)
        val preview = ImageUtils.preview(source, 20)
        assertTrue(preview.byteCount * 20L <= 32L * 1024 * 1024)
        assertEquals(2.0, preview.width.toDouble() / preview.height, 0.01)
        assertSame(preview, ImageUtils.preview(preview, 1))
        assertFalse(source.isRecycled)
    }

    @Test fun cameraClosedDuringAnalysisReleasesTheFrameExactlyOnce() {
        val analyzer = Analyzer { _, _, _, _ -> fail("不应回传已关闭的图像") }
        for (closed in listOf(true, false)) {
            var releases = 0
            val frame = Proxy.newProxyInstance(ImageProxy::class.java.classLoader, arrayOf(ImageProxy::class.java)) { _, method, _ ->
                when (method.name) {
                    "getImage" -> if (closed) throw IllegalStateException("Image already closed") else null
                    "close" -> { releases++; null }
                    else -> error(method.name)
                }
            } as ImageProxy
            analyzer.analyze(frame)
            assertEquals(1, releases)
        }
    }
}
