package com.ww.magpei

import android.widget.LinearLayout
import com.google.android.material.progressindicator.LinearProgressIndicator
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject

class OverviewPage : Page() {
    override val pageTitle = "总览"

    override suspend fun load(box: LinearLayout) { coroutineScope {
        val st = async { runCatching { Api.obj("/api/settings") } }
        val us = async { runCatching { Api.obj("/api/usage?period=today") } }
        val qs = async { runCatching { Api.get("/api/usage/quotas") } }
        val state = async { runCatching { Api.obj("/api/state") } }

        // 实例
        val s = st.await().getOrThrow()
        val c = box.card()
        val head = hbox(requireContext())
        val logo = android.widget.ImageView(requireContext()); logo.setImageResource(R.drawable.ic_bird)
        logo.background = rounded(requireContext(), C.BG, 12); logo.setPadding(requireContext().dp(6), requireContext().dp(6), requireContext().dp(6), requireContext().dp(6))
        head.addView(logo, LinearLayout.LayoutParams(requireContext().dp(44), requireContext().dp(44)).apply { marginEnd = requireContext().dp(12) })
        val hc = vbox(requireContext())
        hc.text("magpie ${s.optString("version")}", 18f, bold = true)
        hc.text("运行中", 12f, color = C.OK)
        head.addView(hc, lp(0, weight = 1f))
        c.addView(head, lp().apply { bottomMargin = requireContext().dp(6) })
        c.kv("网关", s.optString("gateway"))
        c.kv("数据目录", s.optString("dir"))
        val name = s.optString("instanceName", s.optString("name", ""))
        if (name.isNotEmpty()) c.kv("实例名", name)
        val r = c.row()
        r.button("重扫智能体") { act("已重扫") { Api.post("/api/agents/rescan") } }
        r.button("同步模型目录") { act("目录已同步") { Api.post("/api/sync") } }
        r.button("网页版") { HostActivity.open(requireContext(), "web") }

        // 今日用量
        us.await().onSuccess { u ->
            box.section("今日用量")
            val k = box.card { HostActivity.open(requireContext(), "usage") }
            k.stats(listOf(
                Triple("请求", num(u.optDouble("calls", 0.0)), null),
                Triple("失败", num(u.optDouble("errors", 0.0)), if (u.optInt("errors") > 0) C.BAD else null),
                Triple("花费", money(u.optDouble("cost", 0.0)), C.ACCENT),
                Triple("输入", num(u.optDouble("input", 0.0)), null),
                Triple("输出", num(u.optDouble("output", 0.0)), null),
                Triple("缓存读", num(u.optDouble("cache_read", 0.0)), null),
            ))
            val top = u.optJSONArray("models").objs().take(4)
            if (top.isNotEmpty()) {
                k.gap(10)
                for (m in top) k.muted("${m.optString("name", m.optString("id"))} · ${m.optInt("calls")} 次 · ${money(m.optDouble("cost", 0.0))}", 12.5f)
            }
        }.onFailure { box.muted("用量读取失败：${it.message}") }

        // 额度
        qs.await().onSuccess { q ->
            val cards = (q as? JSONArray).objs()
            if (cards.isNotEmpty()) {
                box.section("订阅 / 余额（${cards.size}）")
                for (card in cards.take(6)) quotaCard(box, card)
                if (cards.size > 6) box.button("查看全部额度") { HostActivity.open(requireContext(), "quotas") }
            }
        }

        // 配置档
        state.await().onSuccess { stt ->
            val profiles = stt.optJSONArray("profiles").objs()
            if (profiles.isNotEmpty()) {
                box.section("配置档（一键切换所有智能体）")
                val pc = box.card()
                for (p in profiles) {
                    val row = hbox(requireContext())
                    val col = vbox(requireContext())
                    col.text(p.optString("name") + if (p.optBoolean("inUse")) "  ✓ 当前" else "", 14.5f, bold = true)
                    if (p.optString("summary").isNotEmpty()) col.muted(p.optString("summary"))
                    row.addView(col, lp(0, weight = 1f))
                    if (!p.optBoolean("inUse")) row.button("应用") {
                        Dlg.confirm(requireContext(), "应用配置档「${p.optString("name")}」？", "会把各智能体的模型切换为这个配置档保存的设置。") {
                            act("已应用") { Api.post("/api/profile/use", JSONObject().put("name", p.optString("name"))) }
                        }
                    }
                    pc.addView(row, lp().apply { topMargin = requireContext().dp(4) })
                }
            }
            val notice = stt.optString("notice")
            if (notice.isNotEmpty()) { box.section("提示"); box.card().text(notice) }
        }
    } }

    private fun stat(r: LinearLayout, k: String, v: String, color: Int? = null) {
        val col = vbox(requireContext())
        col.setPadding(0, 0, requireContext().dp(18), 0)
        col.text(v, 17f, bold = true, color = color)
        col.muted(k, 11.5f)
        r.addView(col)
    }

    companion object {
        fun quotaCard(box: LinearLayout, card: JSONObject, onRefresh: (() -> Unit)? = null) {
            val ctx = box.context
            val c = box.card()
            val t = c.row()
            t.text(card.optString("name", card.optString("provider")), 15f, bold = true)
            val kind = card.optString("kind")
            if (kind.isNotEmpty()) t.tag(when (kind) { "subscription" -> "订阅"; "plan" -> "套餐"; "balance" -> "余额"; else -> kind }, C.INFO)
            if (card.optString("plan").isNotEmpty()) t.tag(card.optString("plan"), C.MUTED)
            if (card.optString("user").isNotEmpty()) c.muted(card.optString("user"))
            if (card.optString("balance").isNotEmpty()) c.text("余额 " + card.optString("balance"), 14f, bold = true, color = C.OK)
            if (card.optString("sharedBalance").isNotEmpty()) c.muted("共享余额 " + card.optString("sharedBalance"))
            for (w in card.optJSONArray("windows").objs()) {
                val name = w.optString("name")
                val used = w.optDouble("used", 0.0)
                val disp = w.optString("display")
                val unlimited = w.optBoolean("unlimited")
                val line = buildString {
                    append(name)
                    append("  ")
                    when {
                        unlimited -> append("不限")
                        disp.isNotEmpty() -> append(disp)
                        else -> append("已用 ${num(used)}%  剩 ${num(w.optDouble("remaining", 100 - used))}%")
                    }
                    val reset = w.optString("resetsAt")
                    if (reset.isNotEmpty() && reset != "null") append("  · 重置 ").append(Fmt.time(reset))
                }
                c.text(line, 13f)
                if (!unlimited && !w.optBoolean("text")) {
                    val bar = LinearProgressIndicator(ctx)
                    bar.max = 100
                    bar.progress = used.coerceIn(0.0, 100.0).toInt()
                    bar.trackCornerRadius = ctx.dp(3)
                    if (used >= 90) bar.setIndicatorColor(C.BAD) else if (used >= 70) bar.setIndicatorColor(C.WARN)
                    c.addView(bar, lp().apply { topMargin = ctx.dp(2); bottomMargin = ctx.dp(6) })
                }
            }
            val err = card.optString("error").ifEmpty { card.optString("readError") }
            if (err.isNotEmpty()) c.text(err, 12.5f, color = C.BAD)
            if (onRefresh != null) c.row().button("刷新这张卡") { onRefresh() }
        }
    }
}
