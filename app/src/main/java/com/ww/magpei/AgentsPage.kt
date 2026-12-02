package com.ww.magpei

import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject

class AgentsPage : Page() {
    override val pageTitle = "智能体"

    private var state: JSONObject = JSONObject()

    override suspend fun load(box: LinearLayout) {
        state = Api.obj("/api/state")
        val agents = state.optJSONArray("agents").objs()
        val top = box.row()
        top.button("重扫") { act("已重扫") { Api.post("/api/agents/rescan") } }
        top.button("保存为配置档") {
            Dlg.input(requireContext(), "保存当前设置为配置档", "名字（如 省钱 / 专注）") { n ->
                if (n.isNotBlank()) act("已保存") { Api.post("/api/profile/save", JSONObject().put("name", n.trim())) }
            }
        }
        top.button("配置档") { HostActivity.open(requireContext(), "profiles") }
        val notice = state.optString("notice")
        if (notice.isNotEmpty()) box.card().text(notice, 13.5f, color = C.WARN)
        if (agents.isEmpty()) {
            box.card().apply {
                text("没有发现智能体", 15f, bold = true)
                muted("magpie 只列出它所在电脑上装了的智能体（Claude Code、Codex 等）。")
            }
            return
        }
        box.muted("共 ${agents.size} 个智能体 · 点模型那一行即可切换")
        box.gap(6)
        for (a in agents) agentCard(box, a)
    }

    private fun agentCard(box: LinearLayout, a: JSONObject) {
        val id = a.optString("id")
        val c = box.card()
        val t = c.row()
        t.text(a.optString("name", id), 16f, bold = true)
        t.tag(if (a.optBoolean("wired")) "已接入" else "未接入", if (a.optBoolean("wired")) C.OK else C.MUTED)
        if (a.has("drift") && !a.isNull("drift")) t.tag("配置被改动", C.WARN)
        if (a.optInt("stale") > 0) t.tag("${a.optInt("stale")} 个旧进程", C.WARN)
        if (a.optString("source").isNotEmpty()) c.muted("当前直连：" + a.optString("source"))

        for (f in a.optJSONArray("fields").objs()) fieldRow(c, id, f)
        val own = a.optJSONArray("own").objs()
        if (own.isNotEmpty()) {
            c.muted("高级")
            for (f in own) fieldRow(c, id, f)
        }
        val launch = a.optString("launch")
        if (launch.isNotEmpty()) {
            c.muted("启动命令（点击复制）").setOnClickListener { requireContext().copy(launch) }
        }

        val r = c.row()
        if (a.optBoolean("wired")) {
            r.button("断开") {
                Dlg.confirm(requireContext(), "断开 ${a.optString("name")}？", "magpie 会把它的配置改回不经过 magpie 的样子。") {
                    act("已断开") { Api.post("/api/agents/disconnect/$id") }
                }
            }
        } else {
            r.button("接入 magpie", false) { act("已接入") { Api.post("/api/agents/connect/$id") } }
        }
        if (a.has("drift") && !a.isNull("drift")) {
            r.button("重新应用") { act("已重新应用") { Api.post("/api/agents/reapply/$id") } }
            r.button("保持现状") { act("已保持") { Api.post("/api/agents/keep/$id") } }
        }
        if (a.has("appRestart") && !a.isNull("appRestart")) r.button("重启应用") { act("已重启") { Api.post("/api/agents/restart/$id") } }
        r.button("模型清单") { showModelList(id) }
        r.button("详情") { Dlg.text(requireContext(), a.optString("name"), JsonRender.pretty(a)) }
    }

    private fun fieldRow(c: LinearLayout, agentId: String, f: JSONObject) {
        val label = f.optString("label", f.optString("key"))
        val value = f.optString("value")
        val opts = optionsOf(f)
        val shown = opts.firstOrNull { it.optString("value") == value }?.let { optLabel(it) } ?: value.ifEmpty { "（未设置）" }
        val row = vbox(requireContext())
        row.setPadding(0, requireContext().dp(8), 0, requireContext().dp(4))
        row.muted(label)
        row.text("$shown  ›", 14.5f, color = C.INFO)
        row.setOnClickListener { pick(agentId, f, opts) }
        c.addView(row)
    }

    private fun optionsOf(f: JSONObject): List<JSONObject> {
        val list = f.optInt("list", 0)
        if (list > 0) {
            val idx = state.optJSONArray("optionLists")?.optJSONArray(list - 1) ?: JSONArray()
            val all = state.optJSONArray("options") ?: JSONArray()
            return (0 until idx.length()).mapNotNull { all.optJSONObject(idx.optInt(it)) }
        }
        return f.optJSONArray("options").objs()
    }

    private fun optLabel(o: JSONObject): String {
        val l = o.optString("label").ifEmpty { o.optString("value") }
        return l.ifEmpty { "（默认 / 不设置）" }
    }

    private fun pick(agentId: String, f: JSONObject, opts: List<JSONObject>) {
        val key = f.optString("key")
        val label = f.optString("label", key)
        if (opts.isEmpty()) {
            Dlg.input(requireContext(), label, "值（留空为默认）", f.optString("value")) { v -> set(agentId, key, v) }
            return
        }
        val labels = opts.map { o ->
            val g = o.optString("group")
            val note = o.optString("note")
            val extra = buildString {
                if (o.optBoolean("free") || o.optBoolean("zero")) append(" · 免费")
                if (o.optDouble("rate", 0.0) > 0) append(" · ${o.optDouble("rate")}×")
                if (note.isNotEmpty()) append(" · ").append(note)
            }
            (if (g.isNotEmpty()) "[$g] " else "") + optLabel(o) + (if (o.optString("label").isNotEmpty() && o.optString("value") != o.optString("label")) "  (${o.optString("value")})" else "") + extra
        } + listOf("✎ 手动输入…")
        Dlg.search(requireContext(), label, labels) { i ->
            if (i == opts.size) Dlg.input(requireContext(), label, "provider/model 或 group/xxx", f.optString("value")) { v -> set(agentId, key, v) }
            else set(agentId, key, opts[i].optString("value"))
        }
    }

    private fun set(agentId: String, field: String, value: String) {
        act("已切换") {
            val r = Api.post("/api/set", JSONObject().put("agent", agentId).put("field", field).put("value", value))
            val n = (r as? JSONObject)?.optString("notice").orEmpty()
            if (n.isNotEmpty() && isAdded) Dlg.text(requireContext(), "提示", n, false)
        }
    }

    private fun showModelList(agentId: String) = launch {
        val r = Api.get("/api/agent-models/$agentId")
        Dlg.text(requireContext(), "模型清单", JsonRender.pretty(r))
    }
}
