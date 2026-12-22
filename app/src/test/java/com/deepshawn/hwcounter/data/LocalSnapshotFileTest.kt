package com.deepshawn.hwcounter.data

import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class LocalSnapshotFileTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun failedOrCancelledWritePreservesLastSnapshot() = runBlocking {
        val file = temp.newFile("hwcounter.json")
        val store = LocalSnapshotFile(file)
        assertTrue(store.save { "原始数据" })
        assertFalse(store.save { Json.encodeToString(Double.NaN) })
        assertFalse(store.save { throw IOException("read failed") })
        launch { store.save { cancel(); "过期数据" } }.join()
        assertEquals("原始数据", file.readText())
        assertTrue(store.save { "最新数据" })
        assertEquals("最新数据", file.readText())
        assertEquals(listOf(file.name), temp.root.list()!!.toList())
    }

    @Test fun fileAndDirectoryErrorsDoNotEscape() = runBlocking {
        val parentFile = temp.newFile("not-a-directory")
        assertFalse(LocalSnapshotFile(File(parentFile, "drafts.json")).save { "草稿" })
        val dir = temp.newFolder("existing-directory")
        assertFalse(LocalSnapshotFile(dir).save { "写入失败" })
        assertTrue(dir.isDirectory)
        assertFalse(temp.root.list()!!.any { it.endsWith(".tmp") })
    }
}
