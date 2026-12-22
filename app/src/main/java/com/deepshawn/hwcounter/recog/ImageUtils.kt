package com.deepshawn.hwcounter.recog

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import kotlin.math.max

object ImageUtils {
    /** 按最长边缩放并根据 EXIF 旋转 */
    fun load(ctx: Context, uri: Uri, maxSide: Int = 2048): Bitmap? {
        // 云相册文件可能被移走，或者已失去临时授权。保持与解码失败相同的返回约定。
        return try {
            decode(ctx, uri, maxSide)
        } catch (_: java.io.IOException) {
            null
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun decode(ctx: Context, uri: Uri, maxSide: Int): Bitmap? {
        val cr = ctx.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        // 避免在缩小或旋转之前短暂分配接近目标像素数四倍的位图。
        while (max(bounds.outWidth, bounds.outHeight) / sample > maxSide * 1.5) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        var bmp = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        val rotation = try {
            cr.openInputStream(uri)?.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        } catch (e: Exception) {
            0
        }
        val longest = max(bmp.width, bmp.height)
        val scale = if (longest > maxSide) maxSide.toFloat() / longest else 1f
        if (rotation != 0 || scale < 1f) {
            val m = Matrix().apply {
                postScale(scale, scale)
                postRotate(rotation.toFloat())
            }
            val r = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            if (r != bmp) bmp.recycle()
            bmp = r
        }
        return bmp
    }

    /** 识别完成后只保留预览。即使选满 20 张，预览像素合计也不超过约 32 MiB（ARGB_8888）。 */
    internal fun preview(bmp: Bitmap, count: Int): Bitmap {
        val side = kotlin.math.sqrt(8_000_000.0 / count.coerceAtLeast(1)).toInt().coerceIn(1, 1024)
        val longest = max(bmp.width, bmp.height)
        if (longest <= side) return bmp
        val scale = side.toDouble() / longest
        return Bitmap.createScaledBitmap(bmp, max(1, (bmp.width * scale).toInt()), max(1, (bmp.height * scale).toInt()), true)
    }

    fun toJpeg(bmp: Bitmap, maxSide: Int = 1600, quality: Int = 85): ByteArray {
        val longest = max(bmp.width, bmp.height)
        val b = if (longest > maxSide) {
            val s = maxSide.toFloat() / longest
            Bitmap.createScaledBitmap(bmp, max(1, (bmp.width * s).toInt()), max(1, (bmp.height * s).toInt()), true)
        } else bmp
        val out = ByteArrayOutputStream()
        b.compress(Bitmap.CompressFormat.JPEG, quality, out)
        return out.toByteArray()
    }

    /** 拍照统计表用的黑白笔迹图（最长边 maxSide）；返回笔迹图和相对原图的缩放比例 */
    fun inkOf(bmp: Bitmap, maxSide: Int = 1600): Pair<StatPhoto.Ink, Float> {
        val longest = max(bmp.width, bmp.height)
        val s = if (longest > maxSide) maxSide.toFloat() / longest else 1f
        val w = max(1, (bmp.width * s).toInt()); val h = max(1, (bmp.height * s).toInt())
        val b = if (w != bmp.width || h != bmp.height) Bitmap.createScaledBitmap(bmp, w, h, true) else bmp
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        if (b !== bmp) b.recycle()
        val gray = IntArray(px.size) { val c = px[it]; (((c shr 16) and 255) * 299 + ((c shr 8) and 255) * 587 + (c and 255) * 114) / 1000 }
        return StatPhoto.Ink.fromGray(gray, w, h) to w.toFloat() / bmp.width
    }
}
