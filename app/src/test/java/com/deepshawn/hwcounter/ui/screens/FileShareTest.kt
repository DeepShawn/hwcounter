package com.deepshawn.hwcounter.ui.screens

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class FileShareTest {
    @get:Rule val dir = TemporaryFolder()

    @Test fun longRepeatedNamesProduceSeparateSafeExports() {
        val name = "12/5: 化学\u0000练习".repeat(100)
        val first = createShareFile(dir.root, name, ShareFormat.EXCEL) { it.writeText("first") }
        val next = createShareFile(dir.root, name, ShareFormat.EXCEL) { it.writeText("next") }
        assertEquals(dir.root, first.parentFile)
        assertTrue(first.name.endsWith(".xlsx"))
        assertNotEquals(first, next)
        assertEquals("first", first.readText())
        assertEquals("next", next.readText())
    }

    @Test fun failedExportsNeverLeaveAPartialFile() {
        for (partial in listOf(false, true)) {
            assertThrows(IOException::class.java) {
                createShareFile(dir.root, "统计", ShareFormat.CSV) {
                    if (partial) { it.writeText("partial"); throw IOException("out of space") }
                }
            }
        }
        assertTrue(dir.root.list()!!.isEmpty())
    }
}
