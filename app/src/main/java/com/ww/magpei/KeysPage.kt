package com.ww.magpei

import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject

object KeyUtil {
    suspend fun load(): JSONObject = Api.obj("/api/caller-keys")

    suspend fun act(action: String, body: JSONObject): JSONObject =
        (Api.post("/api/caller-keys/$action", body) as? JSONObject) ?: JSONObject()

    fun periodName(p: String, days: Int = 0, hours: Int = 0) = when (p) {
        "day" -> "每天"; "week" -> "每周"; "month" -> "每月"; "total" -> "总计"
        "days" -> "每 $days 天"; "hours" -> "每 $hours 小时"; "account" -> "跟随账号窗口"
        else -> p
    }

    fun limitText(l: JSONObject): String = buildString {
        append(periodName(l.optString("period"), l.optInt("days"), l.optInt("hours")))
        if (l.optLong("tokens") > 0) append(" ${num(l.optLong("tokens").toDouble())} tokens")
        if (l.optDouble("cost", 0.0) > 0) append(" ${money(l.optDouble("cost"))}")
        val ms = l.optJSONArray("models").strs(); if (ms.isNotEmpty()) append("（仅 ${ms.joinToString()}）")
    }

    fun showSecret(page: Page, title: String, secret: String) {
        if (secret.isEmpty()) return
        Dlg.text(page.requireContext(), title, secret + "\n\n这是完整密钥，请妥善保存。")
    }
}

class KeysPage : Page() {
    override val pageTitle = "网关 Key"

    override suspend fun load(box: LinearLayout) {
        val st = KeyUtil.load()
        val keys = st.optJSONArray("keys").objs()
        val ctx = requireContext()
        val top = box.row()
        top.button("新建 Key", false) {
            Dlg.form(ctx, "新建网关 Key", listOf(Triple("名字（如 同事A / 手机）", "", false), Triple("自定义密钥值（可留空自动生成）", "", true))) { v ->
                launch {
                    val body = JSONObject().put("name", v[0].trim())
                    if (v[1].isNotBlank()) body.put("secret", v[1].trim())
                    val r = KeyUtil.act("add-key", body)
                    KeyUtil.showSecret(this, "新 Key 已创建", r.optString("secret"))
                    reload()
                }
            }
        }
        box.muted("给智能体 / 同事 / 脚本发的访问密钥。点一个 Key 管理限额、模型和权限。")
        box.gap(6)
        for (k in keys) {
            val id = k.optString("id")
            val c = box.card { HostActivity.open(ctx, "key", id) }
            val t = c.row()
            t.text(k.optString("name").ifEmpty { id }, 16f, bold = true)
            if (k.optBoolean("off")) t.tag("已关闭", C.MUTED) else t.tag("启用", C.OK)
            if (k.optBoolean("lan")) t.tag("共享 Key", C.INFO)
            if (k.optString("admin").isNotEmpty()) t.tag("管理 " + k.optString("admin"), C.WARN)
            if (k.optBoolean("readOnly")) t.tag("只读", C.MUTED)
            if (k.optBoolean("browser")) t.tag("浏览器扩展", C.MUTED)
            if (k.optString("expires").isNotEmpty()) t.tag("到期 " + Fmt.time(k.optString("expires")), C.WARN)
            c.muted(k.optString("masked"))
            val used = k.optJSONArray("usedAll").objs().ifEmpty { listOfNotNull(k.optJSONObject("used")) }
            for (u in used) usedLine(c, u)
            val ms = k.optJSONArray("models").strs()
            if (ms.isNotEmpty()) c.muted("限定模型：" + ms.take(4).joinToString() + if (ms.size > 4) " 等 ${ms.size} 个" else "")
        }
    }

    companion object {
        fun usedLine(c: LinearLayout, u: JSONObject) {
            val p = KeyUtil.periodName(u.optString("period"), u.optInt("days"), u.optInt("hours"))
            val parts = mutableListOf<String>()
            if (u.optLong("tokenLimit") > 0) parts.add("${num(u.optLong("tokens").toDouble())} / ${num(u.optLong("tokenLimit").toDouble())} tokens")
            if (u.optDouble("costLimit", 0.0) > 0) parts.add("${money(u.optDouble("cost"))} / ${money(u.optDouble("costLimit"))}")
            if (parts.isEmpty()) parts.add("${u.optInt("calls")} 次 · ${num(u.optLong("tokens").toDouble())} tokens · ${money(u.optDouble("cost", 0.0))}")
            c.text("$p：" + parts.joinToString(" · "), 12.5f)
            val frac = when {
                u.optLong("tokenLimit") > 0 -> u.optLong("tokens").toDouble() / u.optLong("tokenLimit")
                u.optDouble("costLimit", 0.0) > 0 -> u.optDouble("cost") / u.optDouble("costLimit")
                else -> -1.0
            }
            if (frac >= 0) {
                val bar = com.google.android.material.progressindicator.LinearProgressIndicator(c.context)
                bar.max = 100; bar.progress = (frac * 100).coerceIn(0.0, 100.0).toInt()
                if (frac >= 0.9) bar.setIndicatorColor(C.BAD) else if (frac >= 0.7) bar.setIndicatorColor(C.WARN)
                c.addView(bar, lp().apply { topMargin = c.context.dp(2); bottomMargin = c.context.dp(4) })
            }
        }
    }
}

class KeyPage : Page() {
    override val pageTitle: String get() = "网关 Key"

    override suspend fun load(box: LinearLayout) {
        val id = arg()
        val st = KeyUtil.load()
        val k = st.optJSONArray("keys").objs().firstOrNull { it.optString("id") == id } ?: throw ApiError("没有找到这个 Key")
        val ctx = requireContext()
        val body = { JSONObject().put("key", id) }
        fun run(action: String, b: JSONObject, msg: String = "已保存") = act(msg) { KeyUtil.act(action, b) }

        val c = box.card()
        c.text(k.optString("name").ifEmpty { id }, 18f, bold = true)
        c.kv("ID", id)
        c.kv("密钥", k.optString("masked"))
        if (k.optString("issuer").isNotEmpty()) c.kv("签发者", k.optString("issuer"))
        if (k.optString("expires").isNotEmpty()) c.kv("到期", Fmt.time(k.optString("expires")))
        c.switchRow("启用", !k.optBoolean("off")) { on -> run(if (on) "on-key" else "off-key", body(), if (on) "已开启" else "已关闭") }
        val r = c.row()
        r.button("复制完整密钥", false) {
            launch { val res = KeyUtil.act("copy-key", body()); val s = res.optString("secret"); if (s.isNotEmpty()) ctx.copy(s) else ctx.toast("服务器没有返回密钥") }
        }
        r.button("重命名") { Dlg.input(ctx, "重命名", "名字", k.optString("name")) { n -> run("rename-key", body().put("name", n.trim())) } }
        r.button("轮换") {
            Dlg.confirm(ctx, "轮换密钥？", "旧密钥立刻失效，用它的客户端需要换成新的。") {
                launch { val res = KeyUtil.act("rotate-key", body()); KeyUtil.showSecret(this, "新密钥", res.optString("secret")); reload() }
            }
        }
        r.button("删除") {
            Dlg.confirm(ctx, "删除这个 Key？", "用它的客户端会立刻无法访问。", "删除") {
                launch { KeyUtil.act("remove-key", body()); ctx.toast("已删除"); activity?.finish() }
            }
        }

        // 限额
        box.section("限额")
        val lc = box.card()
        val used = k.optJSONArray("usedAll").objs().ifEmpty { listOfNotNull(k.optJSONObject("used")) }
        for (u in used) KeysPage.usedLine(lc, u)
        val limits = (listOfNotNull(k.optJSONObject("limit")) + k.optJSONArray("moreLimits").objs())
        limits.forEachIndexed { i, l ->
            val line = lc.text("${i + 1}. " + KeyUtil.limitText(l) + "  ›", 14f, color = C.INFO)
            line.setPadding(0, ctx.dp(6), 0, ctx.dp(6))
            line.setOnClickListener {
                Dlg.choose(ctx, KeyUtil.limitText(l), listOf("修改", "重新计数（从现在算）", "删除")) { a ->
                    when (a) {
                        0 -> editLimit(id, i, l)
                        1 -> run("reset-limit-key", body().put("index", i), "已重置")
                        2 -> act("已删除") { KeyUtil.act("limit-key", body().put("index", i)) }
                    }
                }
            }
        }
        val lr = lc.row()
        lr.button("添加限额", false) { editLimit(id, limits.size, null) }
        if (limits.isNotEmpty()) lr.button("全部重新计数") { run("reset-limit-key", body(), "已重置") }

        // 权限与范围
        box.section("权限与范围")
        val pc = box.card()
        pc.switchRow("只读（只能看统计，不能用模型）", k.optBoolean("readOnly")) { on -> run("access-key", body().put("readOnly", on)) }
        pc.switchRow("可查看额度", k.optBoolean("quotas")) { on -> run("quotas-key", body().put("quotas", on)) }
        pc.switchRow("可签发临时 Key", k.optBoolean("issues")) { on -> run("issuer-key", body().put("issues", on)) }
        pc.kv("管理权限", when (k.optString("admin")) { "" -> "无"; "local" -> "仅本机"; else -> "任何地址" })
        pc.muted("管理权限、Magpie Memory 远程权限只能在电脑端或 CLI 设置（magpie gateway-key admin <id> any）。", 11.5f)
        val ms = k.optJSONArray("models").strs()
        pc.kv("可用模型", if (ms.isEmpty()) "全部" else ms.joinToString("\n"))
        val ar = pc.row()
        ar.button("限定模型") { editModels(id, ms) }
        ar.button("并发上限") {
            Dlg.input(ctx, "同时请求数（0 不限）", "数字", k.optInt("maxConcurrency").toString(), number = true) { v -> run("concurrency-key", body().put("maxConcurrency", v.trim().toIntOrNull() ?: 0)) }
        }
        ar.button("会话上限") {
            Dlg.input(ctx, "同时会话数（0 不限）", "数字", k.optInt("maxSessions").toString(), number = true) { v -> run("sessions-key", body().put("maxSessions", v.trim().toIntOrNull() ?: 0)) }
        }
        val ar2 = pc.row()
        ar2.button("脱敏") {
            val opts = listOf("" to "跟随全局", "on" to "开", "off" to "关")
            Dlg.choose(ctx, "隐私脱敏", opts.map { it.second }) { i -> run("redact-key", body().put("redact", opts[i].first)) }
        }
        ar2.button("服务等级") {
            Dlg.input(ctx, "Service tier（留空跟随请求，如 priority / flex）", "tier", k.optString("serviceTier")) { v -> run("tier-key", body().put("serviceTier", v.trim())) }
        }
        ar2.button("路由覆盖") {
            Dlg.choose(ctx, "这个 Key 走分组时的路由", ProvUtil.groupRoutings.map { it.second }) { i -> run("routing-key", body().put("routing", ProvUtil.groupRoutings[i].first)) }
        }
        val aliases = k.optJSONObject("aliases")
        if (aliases != null && aliases.length() > 0) {
            pc.kv("模型别名", aliases.keys().asSequence().joinToString("\n") { "$it → ${aliases.optString(it)}" })
        }
        pc.row().button("编辑别名") {
            val cur = aliases?.keys()?.asSequence()?.joinToString("\n") { "$it=${aliases.optString(it)}" } ?: ""
            Dlg.input(ctx, "模型别名（每行 名字=provider/model）", "gpt-4o=deepseek/deepseek-chat", cur, multi = true) { v ->
                val o = JSONObject()
                v.lines().map { it.trim() }.filter { it.contains("=") }.forEach { val (a, b) = it.split("=", limit = 2); o.put(a.trim(), b.trim()) }
                run("aliases-key", body().put("aliases", o))
            }
        }

        box.section("原始数据")
        JsonRender.render(box.card(), k)
    }

    private fun editLimit(id: String, index: Int, l: JSONObject?) {
        val ctx = requireContext()
        val periods = listOf("day", "week", "month", "days", "hours", "total")
        Dlg.choose(ctx, "周期", periods.map { KeyUtil.periodName(it, 0, 0).replace("每 0 ", "每 N ") }) { pi ->
            val period = periods[pi]
            val fields = mutableListOf(
                Triple("Token 上限（0 不限）", (l?.optLong("tokens") ?: 0).toString(), false),
                Triple("花费上限 美元（0 不限）", (l?.optDouble("cost", 0.0) ?: 0.0).toString(), false),
            )
            if (period == "days") fields.add(Triple("每几天", (l?.optInt("days") ?: 7).toString(), false))
            if (period == "hours") fields.add(Triple("每几小时", (l?.optInt("hours") ?: 5).toString(), false))
            Dlg.form(ctx, "限额", fields) { v ->
                val lim = JSONObject().put("period", period)
                val tok = v[0].trim().toLongOrNull() ?: 0; if (tok > 0) lim.put("tokens", tok)
                val cost = v[1].trim().toDoubleOrNull() ?: 0.0; if (cost > 0) lim.put("cost", cost)
                if (period == "days") lim.put("days", v[2].trim().toIntOrNull() ?: 7)
                if (period == "hours") lim.put("hours", v[2].trim().toIntOrNull() ?: 5)
                l?.optJSONArray("models")?.let { lim.put("models", it) }
                act("已保存") { KeyUtil.act("limit-key", JSONObject().put("key", id).put("index", index).put("limit", lim)) }
            }
        }
    }

    private fun editModels(id: String, current: List<String>) = launch {
        val ctx = requireContext()
        val r = Api.get("/api/caller-keys/models")
        val items = when (r) {
            is JSONArray -> r.objs()
            is JSONObject -> r.optJSONArray("models").objs().ifEmpty { r.optJSONArray("items").objs() }
            else -> emptyList()
        }
        if (items.isEmpty()) {
            Dlg.input(ctx, "限定模型（每行一个，留空=全部）", "provider/model 或 group/xxx", current.joinToString("\n"), multi = true) { v ->
                act("已保存") { KeyUtil.act("models-key", JSONObject().put("key", id).put("models", jarr(v.lines().map { it.trim() }.filter { it.isNotEmpty() }))) }
            }
            return@launch
        }
        val labels = items.map { (if (it.optBoolean("group")) "[分组] " else if (it.optBoolean("account")) "[账号] " else if (it.optBoolean("key")) "[密钥] " else "") + it.optString("name").ifEmpty { it.optString("id") } + (if (it.optString("providerName").isNotEmpty()) " · " + it.optString("providerName") else "") }
        val checked = BooleanArray(items.size) { current.contains(items[it].optString("id")) }
        Dlg.multi(ctx, "限定模型（都不选 = 全部）", labels, checked) { res ->
            val sel = items.indices.filter { res[it] }.map { items[it].optString("id") }
            act("已保存") { KeyUtil.act("models-key", JSONObject().put("key", id).put("models", jarr(sel))) }
        }
    }
}
