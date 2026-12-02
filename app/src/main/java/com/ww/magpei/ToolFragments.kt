package com.ww.magpei

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.LinearProgressIndicator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** 对话：通过网关 /v1/chat/completions 流式聊天。 */
class ChatFragment : Fragment(), Titled {
    override val pageTitle = "对话"
    private lateinit var list: LinearLayout
    private lateinit var scroll: NestedScrollView
    private lateinit var modelBtn: MaterialButton
    private val history = JSONArray()
    private var job: Job? = null
    private val session = UUID.randomUUID().toString()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, s: Bundle?): View {
        val ctx = requireContext()
        val root = vbox(ctx)
        val bar = hbox(ctx)
        bar.setPadding(ctx.dp(12), ctx.dp(6), ctx.dp(12), ctx.dp(6))
        modelBtn = bar.button(Store.chatModel.ifEmpty { "选择模型" }, true) { pickModel() }
        bar.button("清空") { history.length().let { n -> for (i in n - 1 downTo 0) history.remove(i) }; list.removeAllViews() }
        root.addView(bar, lp())
        scroll = NestedScrollView(ctx)
        list = vbox(ctx, 12)
        scroll.addView(list)
        root.addView(scroll, lp(h = 0, weight = 1f))
        val inputRow = hbox(ctx)
        inputRow.setPadding(ctx.dp(10), ctx.dp(6), ctx.dp(10), ctx.dp(10))
        val (til, et) = field(ctx, "说点什么…", multi = true)
        et.minLines = 1; et.maxLines = 6
        inputRow.addView(til, lp(0, weight = 1f))
        val send = MaterialButton(ctx)
        send.text = "发送"
        send.setOnClickListener {
            if (job?.isActive == true) { job?.cancel(); send.text = "发送"; return@setOnClickListener }
            val t = et.text?.toString()?.trim().orEmpty()
            if (t.isEmpty()) return@setOnClickListener
            et.setText("")
            ask(t, send)
        }
        inputRow.addView(send, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = ctx.dp(8) })
        root.addView(inputRow, lp())
        if (Store.current()?.gatewayKey.isNullOrBlank()) bubble("提示：在「连接」里填入网关 Key 后才能对话。", false)
        return root
    }

    private fun bubble(text: String, me: Boolean): TextView {
        val ctx = requireContext()
        val t = TextView(ctx)
        t.text = text
        t.textSize = 15f
        t.setTextIsSelectable(true)
        t.setPadding(ctx.dp(12), ctx.dp(9), ctx.dp(12), ctx.dp(9))
        t.background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = ctx.dp(16).toFloat()
            setColor(if (me) C.ACCENT_SOFT else C.CARD)
            if (!me) setStroke(ctx.dp(1), C.LINE)
        }
        t.setTextColor(C.FG)
        val p = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        p.gravity = if (me) Gravity.END else Gravity.START
        p.bottomMargin = ctx.dp(8)
        if (me) p.marginStart = ctx.dp(40) else p.marginEnd = ctx.dp(24)
        list.addView(t, p)
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        return t
    }

    private fun pickModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val m = Api.gatewayGet("/v1/models?kind=chat") as? JSONObject
                val ids = m?.optJSONArray("data").objs().map { it.optString("id") }.sorted()
                if (ids.isEmpty()) { requireContext().toast("没有可用模型"); return@launch }
                Dlg.search(requireContext(), "选择模型（${ids.size}）", ids) { i ->
                    Store.chatModel = ids[i]; modelBtn.text = ids[i]
                }
            } catch (e: Exception) {
                Dlg.text(requireContext(), "读取模型失败", (e.message ?: e.toString()) + "\n\n请检查「连接」里的网关 Key。")
            }
        }
    }

    private fun ask(text: String, send: MaterialButton) {
        val model = Store.chatModel
        if (model.isEmpty()) { pickModel(); return }
        bubble(text, true)
        history.put(JSONObject().put("role", "user").put("content", text))
        val out = bubble("…", false)
        send.text = "停止"
        job = viewLifecycleOwner.lifecycleScope.launch {
            val sb = StringBuilder()
            val reasoning = StringBuilder()
            try {
                val body = JSONObject().put("model", model).put("stream", true).put("messages", history)
                val req = Api.gatewayRequest("/v1/chat/completions", body.toString()).newBuilder()
                    .header("X-Magpie-Session", session).header("Accept", "text/event-stream").build()
                withContext(Dispatchers.IO) {
                    try { Api.signInQuiet() } catch (_: Exception) {}
                    Api.stream.newCall(req).execute().use { r ->
                        if (!r.isSuccessful) throw ApiError(Api.errText(r.code, r.body?.string() ?: ""), r.code)
                        val src = r.body!!.source()
                        while (isActive) {
                            val line = src.readUtf8Line() ?: break
                            if (!line.startsWith("data:")) continue
                            val data = line.removePrefix("data:").trim()
                            if (data == "[DONE]") break
                            val o = try { JSONObject(data) } catch (e: Exception) { continue }
                            val d = o.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta") ?: continue
                            val c = d.optString("content", "")
                            val rc = d.optString("reasoning_content", d.optString("reasoning", ""))
                            if (c.isNotEmpty() && c != "null") sb.append(c)
                            if (rc.isNotEmpty() && rc != "null") reasoning.append(rc)
                            withContext(Dispatchers.Main) {
                                out.text = if (sb.isEmpty() && reasoning.isNotEmpty()) "（思考中）" + reasoning.takeLast(300) else sb.toString()
                                scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
                            }
                        }
                    }
                }
                if (sb.isEmpty()) out.text = if (reasoning.isNotEmpty()) "（只有思考内容）\n$reasoning" else "（空回复）"
                history.put(JSONObject().put("role", "assistant").put("content", sb.toString()))
                val route = runCatching { Api.gatewayGet("/v1/magpie/route?session=" + Api.enc(session)) }.getOrNull()
                if (route is JSONObject) {
                    val who = listOf("provider", "model", "account").map { route.optString(it) }.filter { it.isNotEmpty() }.joinToString(" · ")
                    if (who.isNotEmpty()) list.muted("↳ $who", 11f)
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) out.text = sb.toString() + "\n（已停止）"
                else out.text = "出错：" + (e.message ?: e.toString())
            } finally {
                send.text = "发送"
            }
        }
    }
}

/** API 控制台：直接调用 magpie 的任意 /api 接口。 */
class ConsoleFragment : Fragment(), Titled {
    override val pageTitle = "API 控制台"

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, s: Bundle?): View {
        val ctx = requireContext()
        val sc = ScrollView(ctx)
        val box = vbox(ctx, 16)
        sc.addView(box)
        box.muted("与网页版同一套接口。GET 读数据，POST 做操作（body 为 JSON）。常用：/api/state、/api/providers、/api/groups、/api/caller-keys、/api/usage?period=today")
        var method = "GET"
        val mr = box.row()
        lateinit var g: MaterialButton
        lateinit var p: MaterialButton
        g = mr.button("GET", false) { method = "GET"; g.isChecked = true; p.isChecked = false }
        p = mr.button("POST") { method = "POST"; p.isChecked = true; g.isChecked = false }
        g.isCheckable = true; p.isCheckable = true; g.isChecked = true
        val (t1, path) = field(ctx, "路径", "/api/state"); box.addView(t1)
        val (t2, body) = field(ctx, "Body（POST 用，JSON）", "{}", multi = true); box.addView(t2)
        val quick = box.row()
        for (q in listOf("/api/state", "/api/providers", "/api/groups", "/api/caller-keys", "/api/settings", "/api/usage/quotas", "/api/update")) {
            quick.button(q.removePrefix("/api/")) { path.setText(q); method = "GET"; g.isChecked = true; p.isChecked = false }
        }
        val progress = LinearProgressIndicator(ctx); progress.isIndeterminate = true; progress.visibility = View.GONE
        box.addView(progress, lp())
        val result = TextView(ctx)
        result.textSize = 11.5f; result.typeface = android.graphics.Typeface.MONOSPACE; result.setTextIsSelectable(true)
        var last = ""
        val run = box.row()
        run.button("发送", false) {
            progress.visibility = View.VISIBLE
            viewLifecycleOwner.lifecycleScope.launch {
                val t0 = System.currentTimeMillis()
                val text = try {
                    val raw = withContext(Dispatchers.IO) {
                        if (method == "GET") Api.getRaw(path.text.toString().trim()) else Api.postRaw(path.text.toString().trim(), body.text.toString().ifBlank { "{}" })
                    }
                    val v = Api.parse(raw)
                    "✓ ${System.currentTimeMillis() - t0}ms\n\n" + (if (v is JSONObject || v is JSONArray) JsonRender.pretty(v) else raw)
                } catch (e: Exception) { "✗ " + (e.message ?: e.toString()) }
                last = text
                result.text = if (text.length > 120000) text.take(120000) + "\n…（已截断，可复制全部）" else text
                progress.visibility = View.GONE
            }
        }
        run.button("复制结果") { if (last.isNotEmpty()) ctx.copy(last) }
        box.addView(result, lp().apply { topMargin = ctx.dp(10) })
        return sc
    }
}

/** 完整网页版：自动用 Web 密钥登录的官方页面。 */
class WebFragment : Fragment(), Titled {
    override val pageTitle = "网页版"
    private var web: WebView? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, s: Bundle?): View {
        val ctx = requireContext()
        val root = FrameLayout(ctx)
        val c = Store.current()
        if (c == null || c.webKey.isBlank()) {
            val box = vbox(ctx, 24)
            box.text("还没有设置连接或 Web 密钥", 16f, bold = true)
            box.button("去设置") { HostActivity.open(ctx, "conn") }
            root.addView(box)
            return root
        }
        val bar = LinearProgressIndicator(ctx)
        val w = WebView(ctx)
        web = w
        w.settings.javaScriptEnabled = true
        w.settings.domStorageEnabled = true
        w.settings.databaseEnabled = true
        w.settings.useWideViewPort = true
        w.settings.loadWithOverviewMode = true
        w.settings.builtInZoomControls = true
        w.settings.displayZoomControls = false
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, true)
        w.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, p: Int) { bar.progress = p; bar.visibility = if (p >= 100) View.GONE else View.VISIBLE }
        }
        w.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val u = request?.url ?: return false
                val host = android.net.Uri.parse(c.base()).host
                if (u.host != null && u.host != host && (u.scheme == "http" || u.scheme == "https")) {
                    startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, u)); return true
                }
                return false
            }
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) { bar.visibility = View.VISIBLE }
        }
        root.addView(w, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(bar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        if (s != null) w.restoreState(s) else w.loadUrl(c.base() + "/?k=" + Api.enc(c.webKey.trim()))
        return root
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web?.saveState(outState)
    }

    fun goBack(): Boolean {
        val w = web ?: return false
        if (w.canGoBack()) { w.goBack(); return true }
        return false
    }

    override fun onDestroyView() {
        web?.destroy(); web = null
        super.onDestroyView()
    }
}
