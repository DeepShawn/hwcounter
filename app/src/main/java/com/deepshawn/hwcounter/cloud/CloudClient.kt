package com.deepshawn.hwcounter.cloud

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Supabase 项目（与网页版、iPad 版共用）。publishable key 可以公开，数据由行级安全保护 */
object CloudConfig {
    const val URL = "https://beasxxexggnjcocdbtdl.supabase.co"
    const val KEY = "sb_publishable_85hufMmFQvmLQt2Rz1Hcrw_S4t7BjAO"
    /** 凭邀请码注册的普通用户：用户名映射成这个域名下的内部邮箱（与 Edge Function hw-register、网页版一致） */
    const val MEMBER_DOMAIN = "member.hwcounter.invalid"
    /** 登录框可以填邮箱或用户名：没有 @ 的当作普通用户的用户名 */
    fun loginEmail(input: String): String = input.trim().let { if ("@" in it) it else "${it.lowercase()}@$MEMBER_DOMAIN" }
    fun isMemberEmail(email: String?): Boolean = email?.endsWith("@$MEMBER_DOMAIN") == true
    fun displayEmail(email: String?): String? = email?.let { if (isMemberEmail(it)) it.substringBefore("@") else it }
}

@Serializable
data class Session(
    val accessToken: String,
    val refreshToken: String,
    /** 毫秒时间戳 */
    val expiresAt: Long,
    val userId: String,
    val email: String,
)

data class Remote(val data: JsonElement, val version: Long, val updatedAt: String, val device: String?, val publicRead: Boolean? = null)

data class HistoryItem(val id: Long, val version: Long, val device: String?, val savedAt: String)

open class CloudException(message: String, val status: Int = 0, cause: Throwable? = null) : Exception(message, cause)

class OrderOutcomeUnknownException(cause: Throwable? = null) : Exception("未能确认下单结果，请先查看委托记录", cause)

private class NetworkFailure(val writingStarted: Boolean, cause: java.io.IOException) :
    CloudException("网络连接失败：${cause.message ?: "请检查网络"}", cause = cause)

/** 云端版本已被别的设备更新 */
class ConflictException(val remoteVersion: Long) : Exception("云端已有更新的版本 v$remoteVersion")

/** 直接调用 Supabase Auth（GoTrue）与 PostgREST 的 REST 接口 */
class CloudClient internal constructor(
    private val loadSession: () -> Session?,
    private val saveSession: (Session?) -> Unit,
    private val baseUrl: String,
    private val onSessionExpired: () -> Unit = {},
) {
    constructor(loadSession: () -> Session?, saveSession: (Session?) -> Unit) : this(loadSession, saveSession, CloudConfig.URL)

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private var rotation: Pair<Session, CompletableDeferred<String>>? = null

    @Synchronized
    private fun storeSession(session: Session?) = saveSession(session)

    @Synchronized
    private fun updateIfCurrent(expected: Session, next: Session?) {
        if (loadSession() != expected) throw CloudException("登录状态已变化，请重新打开页面", 401)
        saveSession(next)
    }

    private data class Resp(val code: Int, val body: String)

    /** 复用的连接可能已被服务器关掉：读取类请求（GET）失败时换新连接再试一次；写入类请求不重试，免得重复下单 */
    private fun http(method: String, path: String, body: String? = null, bearer: String? = null, extra: Map<String, String> = emptyMap()): Resp =
        try { http1(method, path, body, bearer, extra) } catch (e: CloudException) {
            val failure = e.cause
            if (method == "GET" && (failure is java.io.EOFException ||
                    (failure is java.net.SocketException && failure !is java.net.ConnectException && failure !is java.net.NoRouteToHostException))) {
                http1(method, path, body, bearer, extra)
            } else throw e
        }

    private fun http1(method: String, path: String, body: String? = null, bearer: String? = null, extra: Map<String, String> = emptyMap()): Resp {
        val conn = URL(baseUrl + path).openConnection() as HttpURLConnection
        var writingStarted = false
        try {
            conn.requestMethod = method
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("apikey", CloudConfig.KEY)
            conn.setRequestProperty("Accept", "application/json")
            if (bearer != null) conn.setRequestProperty("Authorization", "Bearer $bearer")
            extra.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                val bytes = body.toByteArray(Charsets.UTF_8)
                conn.setFixedLengthStreamingMode(bytes.size)
                conn.outputStream.use {
                    writingStarted = true
                    it.write(bytes)
                }
            }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return Resp(code, text)
        } catch (e: java.io.IOException) {
            // 出错的连接不再复用
            conn.disconnect()
            throw NetworkFailure(writingStarted, e)
        }
        // 正常读完响应后不调用 disconnect()：连接留在连接池里复用，下一次请求省掉 TLS 握手（炒股连续请求快很多）
    }

    /** 把 Supabase 的英文错误翻成老师看得懂的话 */
    private fun friendly(r: Resp): String {
        val o = runCatching { json.parseToJsonElement(r.body).jsonObject }.getOrNull()
        val raw = listOf("error_description", "msg", "message", "error").firstNotNullOfOrNull { k -> (o?.get(k) as? JsonPrimitive)?.contentOrNull } ?: r.body.take(200)
        val l = raw.lowercase()
        return when {
            "invalid login credentials" in l -> "账号或密码不对"
            "password should contain" in l -> "密码太简单：需要同时包含小写字母、大写字母、数字和符号（如 Abc123!）"
            "email not confirmed" in l -> "邮箱还没验证：请到邮箱里点确认链接后再登录"
            "already registered" in l || "already been registered" in l -> "这个邮箱已经注册过了，直接登录即可"
            "password should be at least" in l || "weak_password" in l -> "密码太短或太简单（至少 6 位）"
            "rate limit" in l || r.code == 429 -> "操作太频繁，请稍后再试"
            "invalid email" in l || "unable to validate email" in l -> "邮箱格式不正确"
            "jwt expired" in l -> "登录已过期，请重新登录"
            "same_password" in l || "should be different" in l -> "新密码不能和旧密码一样"
            "reauthentication" in l -> "需要重新验证身份：请退出后重新登录再改密码"
            else -> "出错了（${r.code}）：$raw"
        }
    }

    private fun parseSession(body: String, fallbackEmail: String): Session? {
        val o = json.parseToJsonElement(body).jsonObject
        val at = (o["access_token"] as? JsonPrimitive)?.contentOrNull ?: return null
        val rt = (o["refresh_token"] as? JsonPrimitive)?.contentOrNull ?: return null
        val exp = (o["expires_in"] as? JsonPrimitive)?.longOrNull ?: 3600
        val user = o["user"] as? JsonObject
        val uid = (user?.get("id") as? JsonPrimitive)?.contentOrNull ?: ""
        val email = (user?.get("email") as? JsonPrimitive)?.contentOrNull ?: fallbackEmail
        return Session(at, rt, System.currentTimeMillis() + exp * 1000, uid, email)
    }

    suspend fun signIn(email0: String, password: String): Session = withContext(Dispatchers.IO) {
        val email = CloudConfig.loginEmail(email0)
        val body = buildJsonObject { put("email", email); put("password", password) }.toString()
        val r = http("POST", "/auth/v1/token?grant_type=password", body)
        if (r.code !in 200..299) throw CloudException(friendly(r), r.code)
        val s = parseSession(r.body, email) ?: throw CloudException("登录响应异常")
        storeSession(s)
        s
    }

    /** 注册：项目开启邮箱验证时返回 null（需要先去邮箱确认） */
    suspend fun signUp(email: String, password: String): Session? = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("email", email.trim()); put("password", password)
            put("data", buildJsonObject { put("username", "teacher"); put("app", "hwcounter") })
        }.toString()
        val r = http("POST", "/auth/v1/signup", body)
        if (r.code !in 200..299) throw CloudException(friendly(r), r.code)
        val s = parseSession(r.body, email)
        if (s != null) storeSession(s)
        s
    }

    suspend fun recover(email: String) = withContext(Dispatchers.IO) {
        val r = http("POST", "/auth/v1/recover", buildJsonObject { put("email", email.trim()) }.toString())
        if (r.code !in 200..299) throw CloudException(friendly(r), r.code)
    }

    /** 修改密码：先用旧密码验证身份，再提交新密码（新密码只发给 Supabase，不在本机保存） */
    suspend fun changePassword(oldPassword: String, newPassword: String) = withContext(Dispatchers.IO) {
        val s = loadSession() ?: throw CloudException("请先登录云端账号", 401)
        val check = http("POST", "/auth/v1/token?grant_type=password", buildJsonObject { put("email", s.email); put("password", oldPassword) }.toString())
        if (check.code !in 200..299) throw CloudException(if (check.code == 400) "旧密码不对" else friendly(check), check.code)
        val fresh = parseSession(check.body, s.email)?.let { if (it.userId.isEmpty()) it.copy(userId = s.userId) else it } ?: s
        updateIfCurrent(s, fresh)
        val r = http("PUT", "/auth/v1/user", buildJsonObject { put("password", newPassword) }.toString(), fresh.accessToken)
        if (r.code !in 200..299) throw CloudException(friendly(r), r.code)
    }

    suspend fun signOut() = withContext(Dispatchers.IO) {
        val s = synchronized(this@CloudClient) {
            loadSession().also { if (it != null) saveSession(null) }
        }
        if (s != null) runCatching { http("POST", "/auth/v1/logout", "{}", s.accessToken) }
        Unit
    }

    /** 多个交易请求共用一次令牌轮换；晚到的响应不能覆盖另一份会话。 */
    private suspend fun token(expectedUserId: String? = null): String {
        var owner = false
        val (session, result) = synchronized(this) {
            val current = loadSession() ?: throw CloudException("请先登录云端账号", 401)
            if (expectedUserId != null && expectedUserId != current.userId) throw CloudException("账号已切换，请重新打开交易页", 401)
            if (current.expiresAt - System.currentTimeMillis() > 60_000) return current.accessToken
            rotation?.takeIf { it.first == current } ?: (current to CompletableDeferred<String>()).also {
                rotation = it
                owner = true
            }
        }
        if (!owner) return result.await()
        try {
            val access = refresh(session)
            result.complete(access)
            return access
        } catch (e: Throwable) {
            result.completeExceptionally(e)
            throw e
        } finally {
            synchronized(this) { if (rotation?.second === result) rotation = null }
        }
    }

    private fun refresh(s: Session): String {
        val r = http("POST", "/auth/v1/token?grant_type=refresh_token", buildJsonObject { put("refresh_token", s.refreshToken) }.toString())
        if (r.code !in 200..299) {
            if (r.code in setOf(400, 401, 403) && invalidRefresh(r)) {
                updateIfCurrent(s, null)
                onSessionExpired()
                throw CloudException("登录已过期，请重新登录", 401)
            }
            throw CloudException(friendly(r), r.code)
        }
        val fresh = parseSession(r.body, s.email)?.let { if (it.userId.isEmpty()) it.copy(userId = s.userId) else it }
            ?: throw CloudException("刷新登录失败")
        updateIfCurrent(s, fresh)
        return fresh.accessToken
    }

    private fun invalidRefresh(r: Resp): Boolean {
        val error = runCatching { json.parseToJsonElement(r.body).jsonObject }.getOrNull()
        val code = (error?.get("error_code") as? JsonPrimitive)?.contentOrNull
            ?: (error?.get("code") as? JsonPrimitive)?.contentOrNull
        return code in setOf("refresh_token_not_found", "refresh_token_already_used", "session_expired", "session_not_found") ||
            "invalid refresh token" in r.body.lowercase()
    }

    suspend fun pull(): Remote? = withContext(Dispatchers.IO) {
        val tk = token()
        // 有公开预览策略后，登录用户也能读到别人公开的快照，所以必须按自己的 user_id 过滤
        val uid = loadSession()?.userId.orEmpty()
        val filter = if (uid.isNotEmpty()) "&user_id=eq.${URLEncoder.encode(uid, "UTF-8")}" else ""
        var r = http("GET", "/rest/v1/hw_snapshots?select=data,version,updated_at,device,public_read$filter&limit=1", bearer = tk)
        // 还没运行 002 迁移（没有 public_read 列）时退回旧查询
        if (r.code == 400 && "public_read" in r.body) r = http("GET", "/rest/v1/hw_snapshots?select=data,version,updated_at,device$filter&limit=1", bearer = tk)
        if (r.code !in 200..299) throw CloudException(friendly(r), r.code)
        val arr = json.parseToJsonElement(r.body) as? JsonArray ?: return@withContext null
        val o = arr.firstOrNull()?.jsonObject ?: return@withContext null
        Remote(
            data = o["data"] ?: throw CloudException("云端数据为空"),
            version = o["version"]?.jsonPrimitive?.longOrNull ?: 0,
            updatedAt = (o["updated_at"] as? JsonPrimitive)?.contentOrNull ?: "",
            device = (o["device"] as? JsonPrimitive)?.contentOrNull,
            publicRead = (o["public_read"] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull(),
        )
    }

    /** 普通用户：读取所属老师的数据（行级安全只允许读自己老师的那份） */
    suspend fun pullOf(userId: String): Remote? = withContext(Dispatchers.IO) {
        val r = http("GET", "/rest/v1/hw_snapshots?select=data,version,updated_at&user_id=eq.${URLEncoder.encode(userId, "UTF-8")}&limit=1", bearer = token())
        if (r.code !in 200..299) throw CloudException(friendly(r), r.code)
        val o = (json.parseToJsonElement(r.body) as? JsonArray)?.firstOrNull()?.jsonObject ?: return@withContext null
        Remote(o["data"] ?: return@withContext null, o["version"]?.jsonPrimitive?.longOrNull ?: 0, (o["updated_at"] as? JsonPrimitive)?.contentOrNull ?: "", null, null)
    }

    /** 未登录预览：读取老师公开的那份数据（只读，不需要登录） */
    suspend fun pullPublic(): Remote? = withContext(Dispatchers.IO) {
        val r = http("GET", "/rest/v1/hw_snapshots?select=data,version,updated_at&public_read=eq.true&order=updated_at.desc&limit=1")
        if (r.code !in 200..299) throw CloudException(friendly(r), r.code)
        val o = (json.parseToJsonElement(r.body) as? JsonArray)?.firstOrNull()?.jsonObject ?: return@withContext null
        Remote(o["data"] ?: return@withContext null, o["version"]?.jsonPrimitive?.longOrNull ?: 0, (o["updated_at"] as? JsonPrimitive)?.contentOrNull ?: "", null, true)
    }

    /** 开关“允许未登录预览” */
    suspend fun setPublic(flag: Boolean) = withContext(Dispatchers.IO) {
        val uid = loadSession()?.userId ?: throw CloudException("请先登录", 401)
        val r = http("PATCH", "/rest/v1/hw_snapshots?user_id=eq.${URLEncoder.encode(uid, "UTF-8")}",
            buildJsonObject { put("public_read", flag) }.toString(), token(), mapOf("Prefer" to "return=minimal"))
        if (r.code !in 200..299) throw CloudException(if ("public_read" in r.body) "需要先在 Supabase 运行 002_public_preview.sql" else friendly(r), r.code)
    }

    /** 上传；baseVersion 与云端不一致时抛 ConflictException。-1 表示强制覆盖 */
    suspend fun push(data: JsonElement, baseVersion: Long, device: String): Long = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("p_data", data); put("p_base_version", baseVersion); put("p_device", device)
        }.toString()
        val r = http("POST", "/rest/v1/rpc/hw_push", body, token())
        if (r.code !in 200..299) {
            val msg = runCatching { (json.parseToJsonElement(r.body).jsonObject["message"] as? JsonPrimitive)?.contentOrNull }.getOrNull() ?: ""
            if (msg.startsWith("CONFLICT:")) throw ConflictException(msg.removePrefix("CONFLICT:").trim().toLongOrNull() ?: -1)
            throw CloudException(friendly(r), r.code)
        }
        val arr = json.parseToJsonElement(r.body)
        val row = (arr as? JsonArray)?.firstOrNull()?.jsonObject ?: (arr as? JsonObject)
        row?.get("version")?.jsonPrimitive?.longOrNull ?: throw CloudException("上传响应异常")
    }

    suspend fun history(): List<HistoryItem> = withContext(Dispatchers.IO) {
        val r = http("GET", "/rest/v1/hw_snapshot_history?select=id,version,device,saved_at&order=saved_at.desc&limit=150", bearer = token())
        if (r.code !in 200..299) throw CloudException(friendly(r), r.code)
        (json.parseToJsonElement(r.body) as? JsonArray ?: JsonArray(emptyList())).mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            HistoryItem(
                id = o["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null,
                version = o["version"]?.jsonPrimitive?.longOrNull ?: 0,
                device = (o["device"] as? JsonPrimitive)?.contentOrNull,
                savedAt = (o["saved_at"] as? JsonPrimitive)?.contentOrNull ?: "",
            )
        }
    }

    suspend fun historyData(id: Long): JsonElement = withContext(Dispatchers.IO) {
        val r = http("GET", "/rest/v1/hw_snapshot_history?select=data&id=eq.${URLEncoder.encode(id.toString(), "UTF-8")}", bearer = token())
        if (r.code !in 200..299) throw CloudException(friendly(r), r.code)
        (json.parseToJsonElement(r.body) as? JsonArray)?.firstOrNull()?.jsonObject?.get("data") ?: throw CloudException("找不到该历史版本")
    }

    // ---------------- 通用：调用数据库函数 / 读表（邀请码账号、模拟炒股） ----------------

    /** 调用 /rest/v1/rpc/[name]，返回响应正文；出错时抛出带中文说明的异常 */
    suspend fun rpc(name: String, body: JsonObject = buildJsonObject { }, expectedUserId: String? = null): String = withContext(Dispatchers.IO) {
        val access = token(expectedUserId)
        val placingOrder = name == "hw_place_order"
        val r = try {
            http("POST", "/rest/v1/rpc/$name", body.toString(), access)
        } catch (e: NetworkFailure) {
            if (placingOrder && e.writingStarted) throw OrderOutcomeUnknownException(e)
            throw e
        }
        if (placingOrder && (r.code == 408 || r.code in 500..599)) throw OrderOutcomeUnknownException()
        if (r.code !in 200..299) throw CloudException(rpcError(r), r.code)
        r.body
    }

    /** GET /rest/v1/[pathAndQuery]，返回 JSON 数组正文 */
    suspend fun select(pathAndQuery: String): String = withContext(Dispatchers.IO) {
        val r = http("GET", "/rest/v1/$pathAndQuery", bearer = token())
        if (r.code !in 200..299) throw CloudException(friendly(r), r.code)
        r.body
    }

    /** 凭邀请码注册普通用户（Edge Function hw-register），成功后直接登录 */
    suspend fun registerWithInvite(code: String, username: String, password: String, name: String): Session = withContext(Dispatchers.IO) {
        val body = buildJsonObject { put("code", code.trim()); put("username", username.trim()); put("password", password); put("name", name.trim()) }.toString()
        val r = http("POST", "/functions/v1/hw-register", body)
        if (r.code !in 200..299) {
            val msg = runCatching { (json.parseToJsonElement(r.body).jsonObject["error"] as? JsonPrimitive)?.contentOrNull }.getOrNull()
            throw CloudException(msg ?: friendly(r), r.code)
        }
        signIn(username, password)
    }

    /** 数据库函数里 raise 的中文消息直接给用户看 */
    private fun rpcError(r: Resp): String {
        val o = runCatching { json.parseToJsonElement(r.body).jsonObject }.getOrNull()
        val msg = (o?.get("message") as? JsonPrimitive)?.contentOrNull ?: return friendly(r)
        return if (msg.any { it.code > 0x2E80 }) msg else friendly(r)
    }
}
