package com.deepshawn.hwcounter.ui.screens

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.deepshawn.hwcounter.export.Exporter
import com.deepshawn.hwcounter.ui.LocalKit
import com.deepshawn.hwcounter.ui.UiKit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

internal enum class ShareFormat(val extension: String, val mime: String) {
    EXCEL("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
    PDF("pdf", "application/pdf"),
    CSV("csv", "text/csv"),
    PNG("png", "image/png"),
}

@Composable
internal fun rememberFileShare(): FileShare {
    val ctx = LocalContext.current
    val kit = LocalKit.current
    val scope = rememberCoroutineScope()
    return remember(ctx, kit, scope) { FileShare(ctx, kit, scope) }
}

/** 跟随页面生命周期，在后台生成文件，成功后才在主线程调起分享。 */
internal class FileShare(private val ctx: Context, private val kit: UiKit, private val scope: CoroutineScope) {
    private var job: Job? = null

    fun document(name: String, format: ShareFormat, title: String, write: (java.io.OutputStream) -> Unit) =
        send(name, format, title) { f -> f.outputStream().use(write) }

    fun send(name: String, format: ShareFormat, title: String = "分享", write: (File) -> Unit) {
        if (job?.isActive == true) {
            kit.toast("正在生成文件，请稍候")
            return
        }
        job = scope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    createShareFile(Exporter.exportDir(ctx), name, format, write)
                }
                kit.openSystemUi("分享面板") { Exporter.shareFile(ctx, file, format.mime, title) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                kit.toast("导出失败，请检查存储空间后重试")
            } catch (_: Exception) {
                kit.toast("无法生成分享文件，请检查数据后重试")
            }
        }
    }
}

internal fun createShareFile(dir: File, name: String, format: ShareFormat, write: (File) -> Unit): File {
    // 限制 UTF-8 文件名长度，并隔离同名的并发分享，防止截断上一次的文件。
    val stem = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").take(56).ifBlank { "作业通" }
    val file = File.createTempFile("${stem}_${Exporter.fileStamp()}_", ".${format.extension}", dir)
    var complete = false
    try {
        write(file)
        if (file.length() == 0L) throw IOException("未生成文件内容")
        complete = true
        return file
    } finally {
        if (!complete) file.delete()
    }
}
