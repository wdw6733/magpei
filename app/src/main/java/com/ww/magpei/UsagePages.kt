package com.ww.magpei

import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject

class UsagePage : Page() {
    override val pageTitle = "用量"
    private var period = "today"
    private val periods = listOf("today" to "今天", "7d" to "7 天", "30d" to "30 天", "all" to "全部")

    override suspend fun load(box: LinearLayout) {
        val u = Api.obj("/api/usage?period=$period")
        val ctx = requireContext()
        val pr = box.row()
        for ((k, v) in periods) pr.button(v, k != period) { period = k; reload() }

        val c = box.card()
        c.text("${periods.first { it.first == period }.second} · ${num(u.optDouble("calls", 0.0))} 次请求", 17f, bold = true)
        c.kv("花费", money(u.optDouble("cost", 0.0)) + if (u.optInt("unpriced") > 0) "（${u.optInt("unpriced")} 次未知价格）" else "")
        c.kv("失败", "${u.optInt("errors")} 次" + if (u.optInt("retried") > 0) " · 重试 ${u.optInt("retried")}" else "")
        c.kv("输入", num(u.optDouble("input", 0.0)))
        c.kv("输出", num(u.optDouble("output", 0.0)))
        c.kv("缓存读/写", num(u.optDouble("cache_read", 0.0)) + " / " + num(u.optDouble("cache_write", 0.0)))
        if (u.optInt("reasoning") > 0) c.kv("推理", num(u.optDouble("reasoning", 0.0)))
        if (u.optDouble("credits", 0.0) > 0) c.kv("积分", num(u.optDouble("credits")))
        val r = c.row()
        r.button("请求明细", false) { HostActivity.open(ctx, "requests", period) }
        r.button("只看失败") { HostActivity.open(ctx, "requests", "$period|failed") }
        r.button("额度") { HostActivity.open(ctx, "quotas") }

        val series = u.optJSONArray("series").objs()
        if (series.isNotEmpty()) {
            box.section("趋势（按${when (u.optString("bucket")) { "hour" -> "小时"; "day" -> "天"; "week" -> "周"; else -> u.optString("bucket") }}）")
            val sc = box.card()
            val max = series.maxOf { it.optDouble("calls", 0.0) }.coerceAtLeast(1.0)
            for (p in series.takeLast(24)) {
                val n = p.optDouble("calls", 0.0)
                val bar = "█".repeat(((n / max) * 20).toInt().coerceAtLeast(if (n > 0) 1 else 0))
                sc.text(String.format("%-6s %s %s", p.optString("label").take(6), bar, num(n)), 11.5f, mono = true)
            }
        }

        for ((key, label) in listOf("models" to "按模型", "providers" to "按供应商", "agents" to "按智能体", "accounts" to "按账号", "callerKeys" to "按网关 Key")) {
            val list = u.optJSONArray(key).objs()
            if (list.isEmpty()) continue
            box.section("$label（${list.size}）")
            val gc = box.card()
            for (g in list.sortedByDescending { it.optDouble("cost", 0.0) * 1e6 + it.optDouble("calls", 0.0) }.take(30)) {
                val name = g.optString("name").ifEmpty { g.optString("model").ifEmpty { g.optString("id") } }
                val sub = g.optString("provider_name").ifEmpty { g.optString("providerName") }
                val line = vbox(ctx)
                line.setPadding(0, ctx.dp(5), 0, ctx.dp(5))
                line.text(name + (if (sub.isNotEmpty()) " · $sub" else ""), 14f, bold = true)
                line.muted("${g.optInt("calls")} 次 · 入 ${num(g.optDouble("input", 0.0))} · 出 ${num(g.optDouble("output", 0.0))} · ${money(g.optDouble("cost", 0.0))}" + if (g.optInt("errors") > 0) " · 失败 ${g.optInt("errors")}" else "")
                gc.addView(line)
            }
        }
    }
}

class RequestsPage : Page() {
    override val pageTitle = "请求明细"
    private var offset = 0
    private var query = ""

    override suspend fun load(box: LinearLayout) {
        val parts = arg().split("|")
        val period = parts.getOrNull(0)?.ifEmpty { "today" } ?: "today"
        val failed = parts.getOrNull(1) == "failed"
        val ctx = requireContext()
        var path = "/api/usage/requests?period=$period&offset=$offset&limit=50"
        if (failed) path += "&failed=1"
        if (query.isNotEmpty()) path += "&q=" + Api.enc(query)
        val l = Api.obj(path)
        val rows = l.optJSONArray("rows").objs()
        val total = l.optInt("total")
        val top = box.row()
        top.button(if (query.isEmpty()) "搜索" else "搜索：$query", false) {
            Dlg.input(ctx, "搜索请求", "模型 / 智能体 / 关键字", query) { q -> query = q.trim(); offset = 0; reload() }
        }
        if (offset > 0) top.button("上一页") { offset = maxOf(0, offset - 50); reload() }
        if (offset + rows.size < total) top.button("下一页") { offset += 50; reload() }
        box.muted("共 $total 条 · 第 ${offset + 1}–${offset + rows.size} 条" + if (failed) " · 仅失败" else "")
        box.gap(6)
        for (r in rows) {
            val status = r.optInt("status")
            val bad = status >= 400 || r.optBoolean("canceled")
            val c = box.card { Dlg.text(ctx, "请求详情", JsonRender.pretty(r)) }
            val t = c.row()
            t.text(r.optString("model").ifEmpty { r.optString("req") }, 14.5f, bold = true)
            t.tag(if (status > 0) "$status" else "ok", if (bad) C.BAD else C.OK)
            if (r.optBoolean("swapped")) t.tag("换了模型", C.WARN)
            c.muted("${Fmt.time(r.optString("t"), true)} · ${r.optString("agentName").ifEmpty { r.optString("agent") }} → ${r.optString("providerName").ifEmpty { r.optString("provider") }}")
            c.muted("入 ${num(r.optDouble("in", 0.0))} · 出 ${num(r.optDouble("out", 0.0))} · 缓存 ${num(r.optDouble("cache_read", 0.0))} · ${Fmt.ms(r.optLong("ms"))}" +
                (if (r.optLong("ttft_ms") > 0) " · 首字 ${Fmt.ms(r.optLong("ttft_ms"))}" else "") + " · " + money(r.optDouble("cost", 0.0)))
            if (r.optString("callerKeyLabel").isNotEmpty()) c.muted("Key：" + r.optString("callerKeyLabel"))
            if (r.optString("error").isNotEmpty()) c.text(r.optString("error"), 12f, color = C.BAD)
        }
    }
}

class QuotasPage : Page() {
    override val pageTitle = "额度 / 余额"

    override suspend fun load(box: LinearLayout) {
        val q = Api.get("/api/usage/quotas")
        val cards = (q as? JSONArray).objs()
        box.row().button("全部重新读取", false) { act("已刷新") { Api.get("/api/usage/quotas?asked=1&all=1") } }
        if (cards.isEmpty()) { box.card().muted("没有订阅或余额信息"); return }
        for (card in cards) {
            OverviewPage.quotaCard(box, card) {
                act("已刷新") {
                    var p = "/api/usage/quotas/refresh?provider=" + Api.enc(card.optString("provider"))
                    if (card.optString("user").isNotEmpty()) p += "&user=" + Api.enc(card.optString("user"))
                    Api.postText(p, "{}")
                }
            }
        }
    }
}

class SessionsPage : Page() {
    override val pageTitle = "会话"

    override suspend fun load(box: LinearLayout) {
        val ctx = requireContext()
        val s = Api.obj("/api/sessions?limit=100")
        val list = s.optJSONArray("sessions").objs()
        box.muted("最近 ${list.size} 个会话（来自各智能体的会话文件）")
        box.gap(6)
        for (x in list) {
            val c = box.card { openSession(x) }
            val title = x.optString("title").ifEmpty { x.optString("summary").ifEmpty { x.optString("first").ifEmpty { x.optString("id") } } }
            c.text(title.take(120), 14.5f, bold = true)
            val meta = listOf(x.optString("name").ifEmpty { x.optString("agent") }, x.optString("dir").ifEmpty { x.optString("cwd") }, x.optString("model"))
                .filter { it.isNotEmpty() }.joinToString(" · ")
            if (meta.isNotEmpty()) c.muted(meta)
            val time = x.optString("last").ifEmpty { x.optString("start") }
            val extra = buildString {
                if (time.isNotEmpty()) append(Fmt.ago(time))
                if (x.optInt("turns") > 0) append(" · ${x.optInt("turns")} 轮")
                if (x.optDouble("cost", 0.0) > 0) append(" · " + money(x.optDouble("cost")))
                if (x.optLong("tokens") > 0) append(" · ${num(x.optLong("tokens").toDouble())} tokens")
            }
            if (extra.isNotEmpty()) c.muted(extra)
        }
        if (list.isEmpty()) JsonRender.render(box.card(), s)
    }

    private fun openSession(x: JSONObject) = launch {
        val ctx = requireContext()
        val q = "agent=" + Api.enc(x.optString("agent")) + "&id=" + Api.enc(x.optString("id"))
        val text = try {
            Api.getText("/api/sessions/markdown?$q")
        } catch (e: Exception) {
            JsonRender.pretty(x) + "\n\n（读取会话内容失败：${e.message}）"
        }
        Dlg.text(ctx, "会话", text.take(60000))
    }
}

class ProfilesPage : Page() {
    override val pageTitle = "配置档"

    override suspend fun load(box: LinearLayout) {
        val ctx = requireContext()
        val st = Api.obj("/api/state")
        val ps = st.optJSONArray("profiles").objs()
        box.row().button("把当前设置存为配置档", false) {
            Dlg.input(ctx, "新配置档", "名字") { n -> if (n.isNotBlank()) act("已保存") { Api.post("/api/profile/save", JSONObject().put("name", n.trim())) } }
        }
        box.muted("配置档保存所有智能体的模型设置，一键切换。")
        for (p in ps) {
            val name = p.optString("name")
            val c = box.card()
            val t = c.row()
            t.text(name, 16f, bold = true)
            if (p.optBoolean("inUse")) t.tag("当前", C.OK)
            if (p.optString("summary").isNotEmpty()) c.muted(p.optString("summary"))
            for (g in p.optJSONArray("agents").objs().take(12)) {
                val vals = g.optJSONArray("fields").objs().joinToString("；") { it.optString("label", it.optString("key")) + "=" + it.optString("value") }
                c.text("· " + g.optString("name", g.optString("id")) + if (vals.isNotEmpty()) "：$vals" else "", 12.5f)
            }
            val r = c.row()
            r.button("应用", false) { act("已应用") { Api.post("/api/profile/use", JSONObject().put("name", name)) } }
            r.button("用当前覆盖") { Dlg.confirm(ctx, "用当前设置覆盖「$name」？") { act("已覆盖") { Api.post("/api/profile/save", JSONObject().put("name", name)) } } }
            r.button("改名") { Dlg.input(ctx, "改名", "新名字", name) { n -> act("已改名") { Api.post("/api/profile/rename", JSONObject().put("name", name).put("to", n.trim())) } } }
            r.button("删除") { Dlg.confirm(ctx, "删除配置档「$name」？", "", "删除") { act("已删除") { Api.post("/api/profile/delete", JSONObject().put("name", name)) } } }
        }
        if (ps.isEmpty()) box.card().muted("还没有配置档")
    }
}
