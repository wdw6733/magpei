package com.ww.magpei

import android.widget.LinearLayout
import android.widget.ScrollView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

class ConnPage : Page() {
    override val pageTitle = "连接"

    override suspend fun load(box: LinearLayout) {
        val ctx = requireContext()
        val list = Store.conns()
        val cur = Store.currentIndex.coerceIn(0, maxOf(0, list.size - 1))
        box.card().apply {
            text("怎么连", 15f, bold = true)
            muted("• 地址：magpie web 的网页地址（例如 https://你的域名:端口），和浏览器里打开的一样。")
            muted("• Web 密钥：magpie web 启动链接里 ?k= 后面那串，或者 MAGPIE_WEB_KEY。有了它，App 就能做网页版能做的所有事。")
            muted("• 网关 Key（可选）：只用于「对话」。网关地址留空则与网页地址相同。")
        }
        box.row().button("新增连接", false) { edit(-1, Conn("新连接", "https://")) }
        list.forEachIndexed { i, c ->
            val k = box.card()
            val t = k.row()
            t.text(c.name, 16f, bold = true)
            if (i == cur) t.tag("当前", C.OK)
            t.tag(if (c.webKey.isNotBlank()) "已填 Web 密钥" else "缺 Web 密钥", if (c.webKey.isNotBlank()) C.INFO else C.WARN)
            if (c.gatewayKey.isNotBlank()) t.tag("有网关 Key", C.MUTED)
            k.muted(c.base())
            if (c.gatewayUrl.isNotBlank()) k.muted("网关：" + c.gateway())
            val r = k.row()
            if (i != cur) r.button("使用", false) { Store.currentIndex = i; Api.use(c); ctx.toast("已切换到 ${c.name}"); reload() }
            r.button("测试") { test(c) }
            r.button("编辑") { edit(i, c) }
            r.button("删除") {
                Dlg.confirm(ctx, "删除连接 ${c.name}？") {
                    val l = Store.conns(); l.removeAt(i); Store.saveConns(l)
                    if (Store.currentIndex >= l.size) Store.currentIndex = 0
                    Api.use(Store.current()); reload()
                }
            }
        }
    }

    private fun edit(index: Int, c: Conn) {
        val ctx = requireContext()
        val box = vbox(ctx, 20)
        val (a, eName) = field(ctx, "名字", c.name); box.addView(a)
        val (b, eUrl) = field(ctx, "网页地址（https://host:port）", c.url); box.addView(b)
        val (d, eKey) = field(ctx, "Web 密钥", c.webKey, secret = true); box.addView(d)
        val (e, eGw) = field(ctx, "网关地址（可选，留空同上）", c.gatewayUrl); box.addView(e)
        val (f, eGk) = field(ctx, "网关 Key（可选，对话用）", c.gatewayKey, secret = true); box.addView(f)
        box.muted("也可以直接粘贴完整的登录链接（…/?k=xxxx）到「网页地址」，会自动拆出密钥。", 11.5f)
        MaterialAlertDialogBuilder(ctx).setTitle(if (index < 0) "新增连接" else "编辑连接").setView(ScrollView(ctx).apply { addView(box) })
            .setPositiveButton("保存") { _, _ ->
                var url = eUrl.text.toString().trim()
                var key = eKey.text.toString().trim()
                val m = Regex("[?&]k=([^&#]+)").find(url)
                if (m != null) { key = java.net.URLDecoder.decode(m.groupValues[1], "UTF-8"); url = url.substring(0, url.indexOf('?').takeIf { it > 0 } ?: url.length) }
                url = url.trimEnd('/')
                val n = Conn(eName.text.toString().trim().ifEmpty { "连接" }, url, key, eGw.text.toString().trim(), eGk.text.toString().trim())
                val l = Store.conns()
                if (index < 0) { l.add(n); Store.saveConns(l); Store.currentIndex = l.size - 1 } else { l[index] = n; Store.saveConns(l) }
                if (index < 0 || index == Store.currentIndex) Api.use(Store.current())
                reload()
                test(n)
            }.setNegativeButton("取消", null).show()
    }

    private fun test(c: Conn) = launch {
        val ctx = requireContext()
        val prev = Api.conn
        val out = StringBuilder()
        Api.use(c)
        try {
            try {
                withContext(Dispatchers.IO) { Api.signIn() }
                out.append("✅ Web 密钥登录成功\n")
                val s = Api.obj("/api/settings")
                out.append("✅ magpie ${s.optString("version")} · 网关 ${s.optString("gateway")}\n")
                val st = Api.obj("/api/providers")
                out.append("✅ 供应商 ${st.optJSONArray("providers")?.length() ?: 0} 个\n")
            } catch (e: Exception) {
                out.append("❌ 管理接口：${e.message}\n")
            }
            if (c.gatewayKey.isNotBlank()) {
                try {
                    val m = Api.gatewayGet("/v1/models") as? JSONObject
                    out.append("✅ 网关 Key 可用，模型 ${m?.optJSONArray("data")?.length() ?: 0} 个\n")
                } catch (e: Exception) {
                    out.append("❌ 网关 Key：${e.message}\n")
                }
            } else out.append("ℹ️ 没填网关 Key（不影响管理，只影响对话）\n")
        } finally {
            val curr = Store.current()
            Api.use(if (curr?.base() == c.base() && curr?.webKey == c.webKey) c else (curr ?: prev))
        }
        Dlg.text(ctx, "连接测试 · ${c.name}", out.toString(), false)
    }
}
