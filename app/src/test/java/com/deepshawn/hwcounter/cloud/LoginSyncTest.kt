package com.deepshawn.hwcounter.cloud

import com.deepshawn.hwcounter.data.AppData
import com.deepshawn.hwcounter.data.previewCacheFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class LoginSyncTest {
    @Test fun initialSnapshotSurvivesLeavingTheLoginScreen() = checkInitialSnapshot(signOut = false)

    @Test fun initialSnapshotCannotReplaceDataAfterSignOut() = checkInitialSnapshot(signOut = true)

    private fun checkInitialSnapshot(signOut: Boolean) {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        localServer({ ex ->
            when (ex.requestUrl?.encodedPath) {
                "/auth/v1/token" -> reply(200, """{"access_token":"token","refresh_token":"refresh","user":{"id":"teacher","email":"teacher@example.test"}}""")
                "/rest/v1/rpc/hw_me" -> reply(200, """{"role":"admin"}""")
                "/rest/v1/hw_snapshots" -> {
                    started.countDown()
                    release.await(8, TimeUnit.SECONDS)
                    reply(200, """[{"version":2,"data":{"classes":[{"name":"测试班级"}]}}]""")
                }
                else -> reply(200, "[]")
            }
        }) { url ->
            val directory = Files.createTempDirectory("hw-login").toFile()
            val app = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val screen = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val data = AtomicReference(AppData())
            val manager = SyncManager(File(directory, "sync.json"), "Test", url, app, Json, data::get, data::set) {}
            try {
                val login = screen.async { manager.signIn("teacher@example.test", "test") }
                assertTrue(started.await(5, TimeUnit.SECONDS))
                withTimeout(2_000) { login.await() }
                assertEquals("teacher", manager.state.value.accountId)
                screen.cancel()
                val sync = app.coroutineContext.job.children.single()
                if (signOut) manager.signOut()
                release.countDown()
                withTimeout(5_000) { sync.join() }
                if (signOut) {
                    assertTrue(data.get().classes.isEmpty())
                    assertNull(manager.state.value.accountId)
                    assertFalse(manager.state.value.error)
                } else {
                    assertEquals("测试班级", data.get().classes.single().name)
                }
            } finally {
                release.countDown()
                screen.cancel()
                app.cancel()
                directory.deleteRecursively()
            }
        }
    }

    @Test fun inviteLoginIsReadyBeforeFetchingTheClassAndExpiryClearsTheUi() {
        val identityRequests = java.util.concurrent.atomic.AtomicInteger()
        val expired = CountDownLatch(1)
        localServer({ request ->
            when (request.requestUrl?.encodedPath) {
                "/auth/v1/token" -> if (request.requestUrl?.queryParameter("grant_type") == "password") {
                    reply(200, """{"access_token":"t","refresh_token":"r","expires_in":1,"user":{"id":"member","email":"student@member.hwcounter.invalid"}}""")
                } else reply(400, """{"error_code":"refresh_token_not_found"}""")
                else -> { identityRequests.incrementAndGet(); reply(200, "{}") }
            }
        }) { url ->
            val dir = Files.createTempDirectory("member-login").toFile()
            val app = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            try {
                val manager = SyncManager(File(dir, "sync.json"), "Test", url, app, Json, { AppData() }, {}) {
                    if (!it) expired.countDown()
                }
                manager.signIn("student", "test")
                assertEquals("member", manager.state.value.accountId)
                assertTrue(manager.isMember)
                assertEquals(0, identityRequests.get())
                val error = runCatching { Trade.prices(manager.client) }.exceptionOrNull()
                assertTrue(error is CloudException && error.status == 401)
                assertTrue(expired.await(3, TimeUnit.SECONDS))
                assertNull(manager.state.value.accountId)
                assertNull(manager.state.value.member)
                assertTrue(manager.state.value.error)
            } finally {
                app.cancel()
                dir.deleteRecursively()
            }
        }
    }

    @Test fun privatePreviewsAreBoundToBothAccounts() {
        val dir = File("cache")
        val publicCache = previewCacheFile(dir, null, null)
        val first = previewCacheFile(dir, "student-a", "teacher-a")
        assertNotNull(first)
        assertNotEquals(publicCache, first)
        assertNotEquals(first, previewCacheFile(dir, "student-b", "teacher-a"))
        assertNotEquals(first, previewCacheFile(dir, "student-a", "teacher-b"))
        assertNull(previewCacheFile(dir, "student-a", null))
        assertNull(previewCacheFile(dir, "", "teacher-a"))
        assertNotEquals(publicCache, File(dir, "preview_cache.json"))
    }
}
