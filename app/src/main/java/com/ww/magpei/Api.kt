package com.ww.magpei

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class ApiError(msg: String, val status: Int = 0) : Exception(msg)

/** 内存 Cookie 罐：按主机保存 magpie web 的登录 Cookie。 */
class MemJar : CookieJar {
    private val store = HashMap<String, MutableList<Cookie>>()
    @Synchronized override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val l = store.getOrPut(url.host) { mutableListOf() }
        for (c in cookies) { l.removeAll { it.name == c.name }; l.add(c) }
    }
    @Synchronized override fun loadForRequest(url: HttpUrl): List<Cookie> =
        store[url.host]?.filter { it.matches(url) || it.domain == url.host } ?: emptyList()
    @Synchronized fun clear() = store.clear()
    @Synchronized fun has(host: String) = !store[host].isNullOrEmpty()
}

/**
 * 直连 magpie web 的 /api（网页版背后的同一套接口）。
 * 认证：用 Web 密钥访问 /?k=<key> 换取 magpie_web_<port> Cookie；原生请求不带 Origin / Sec-Fetch 头，
 * 服务端 CrossOriginProtection 视为同源，所以网页能做的这里都能做。
 */
object Api {
    private val JSON = "application/json; charset=utf-8".toMediaType()
    val jar = MemJar()

    private val base = OkHttpClient.Builder()
        .cookieJar(jar)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()
    private val noRedirect = base.newBuilder().followRedirects(false).followSslRedirects(false).build()
    val stream: OkHttpClient = base.newBuilder().readTimeout(0, TimeUnit.SECONDS).build()

    @Volatile var conn: Conn? = null
    @Volatile private var signedFor: String = ""

    fun use(c: Conn?) {
        conn = c
        signedFor = ""
        jar.clear()
    }

    private fun need(): Conn = conn ?: throw ApiError("还没有选择连接，请到「更多 → 连接」里设置")

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    /** 用 Web 密钥登录，拿到 Cookie。 */
    fun signIn(): String {
        val c = need()
        if (c.webKey.isBlank()) throw ApiError("没有填 Web 密钥（magpie web 启动时打印的链接里 k= 后面那串，或 MAGPIE_WEB_KEY）")
        val url = c.base() + "/?k=" + enc(c.webKey.trim())
        if (url.toHttpUrlOrNull() == null) throw ApiError("地址格式不对：${c.base()}")
        val req = Request.Builder().url(url).header("Accept", "application/json").get().build()
        noRedirect.newCall(req).execute().use { r ->
            val body = r.body?.string() ?: ""
            if (r.code in 300..399 || r.isSuccessful) {
                val host = url.toHttpUrlOrNull()!!.host
                if (!jar.has(host)) throw ApiError("服务器没有返回登录 Cookie（HTTP ${r.code}）。确认这个地址是 magpie web 的页面端口。")
                signedFor = c.base() + "|" + c.webKey
                return "ok"
            }
            if (r.code == 401) throw ApiError("Web 密钥不对：服务器拒绝了它。", 401)
            throw ApiError("登录失败 HTTP ${r.code}: ${body.take(300)}", r.code)
        }
    }

    fun signInQuiet() = ensureSigned()

    private fun ensureSigned() {
        val c = need()
        if (signedFor != c.base() + "|" + c.webKey) signIn()
    }

    private fun exec(build: () -> Request): String {
        ensureSigned()
        var resp: Response = base.newCall(build()).execute()
        if (resp.code == 401) {
            resp.close()
            signedFor = ""
            signIn()
            resp = base.newCall(build()).execute()
        }
        resp.use { r ->
            val text = r.body?.string() ?: ""
            if (!r.isSuccessful) throw ApiError(errText(r.code, text), r.code)
            return text
        }
    }

    fun errText(code: Int, text: String): String {
        val t = text.trim()
        try {
            if (t.startsWith("{")) {
                val o = JSONObject(t)
                val e = o.opt("error")
                if (e is JSONObject) return e.optString("message", e.toString())
                if (e is String && e.isNotEmpty()) return e
            }
        } catch (_: Exception) {}
        return when (code) {
            403 -> "403 被拒绝：${t.take(300)}"
            404 -> "404：这个 magpie 版本没有这个接口（${t.take(200)}）"
            else -> "HTTP $code：${t.take(400)}"
        }
    }

    private fun url(path: String): String = need().base() + path

    fun getRaw(path: String): String = exec {
        Request.Builder().url(url(path)).header("Accept", "application/json").get().build()
    }

    fun postRaw(path: String, body: String = "{}"): String = exec {
        Request.Builder().url(url(path)).header("Accept", "application/json")
            .post(body.toRequestBody(JSON)).build()
    }

    fun parse(text: String): Any? {
        val t = text.trim()
        if (t.isEmpty()) return null
        return try { JSONTokener(t).nextValue() } catch (e: Exception) { t }
    }

    suspend fun getText(path: String): String = withContext(Dispatchers.IO) { getRaw(path) }
    suspend fun get(path: String): Any? = withContext(Dispatchers.IO) { parse(getRaw(path)) }
    suspend fun post(path: String, body: JSONObject = JSONObject()): Any? =
        withContext(Dispatchers.IO) { parse(postRaw(path, body.toString())) }
    suspend fun postText(path: String, body: String): Any? =
        withContext(Dispatchers.IO) { parse(postRaw(path, body)) }

    suspend fun obj(path: String): JSONObject = (get(path) as? JSONObject) ?: JSONObject()
    suspend fun arr(path: String): JSONArray = (get(path) as? JSONArray) ?: JSONArray()

    /** 网关请求（对话、模型列表）：Bearer 网关 Key；同主机时 Cookie 也会带上，能穿过 magpie web 的门。 */
    fun gatewayRequest(path: String, body: String? = null): Request {
        val c = need()
        val b = Request.Builder().url(c.gateway() + path)
        if (c.gatewayKey.isNotBlank()) b.header("Authorization", "Bearer " + c.gatewayKey.trim())
        return if (body == null) b.get().build() else b.post(body.toRequestBody(JSON)).build()
    }

    suspend fun gatewayGet(path: String): Any? = withContext(Dispatchers.IO) {
        try { ensureSigned() } catch (_: Exception) {}
        base.newCall(gatewayRequest(path)).execute().use { r ->
            val t = r.body?.string() ?: ""
            if (!r.isSuccessful) throw ApiError(errText(r.code, t), r.code)
            parse(t)
        }
    }
}
