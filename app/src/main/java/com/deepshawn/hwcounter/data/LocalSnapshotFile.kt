package com.deepshawn.hwcounter.data

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.IOException

/** 在 IO 线程使用。每个目标文件串行写入，写完才替换，失败或取消都保留上一份完整数据。 */
internal class LocalSnapshotFile(private val file: File) {
    private val lock = Mutex()

    suspend fun save(encode: () -> String): Boolean = lock.withLock {
        try {
            currentCoroutineContext().ensureActive()
            val text = encode()
            currentCoroutineContext().ensureActive()
            val tmp = File.createTempFile(file.name + ".", ".tmp", file.parentFile)
            try {
                tmp.writeText(text)
                currentCoroutineContext().ensureActive()
                // 同目录 rename 在 Android 上原子替换。失败时不能改为直接截断原文件。
                tmp.renameTo(file)
            } finally {
                tmp.delete()
            }
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            // SerializationException（例如非有限数值）也属于此类。
            false
        }
    }
}
