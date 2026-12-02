package com.ww.magpei

import android.content.Intent
import android.net.Uri
import android.widget.LinearLayout
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

object ProvUtil {
    val routings = listOf(
        "" to "智能（默认）", "order" to "按顺序", "rotate" to "轮流", "usage" to "用得最少优先",
        "pace" to "按剩余配速", "weight" to "按权重", "free" to "免费优先", "fast" to "最快优先",
        "drain" to "用完再换", "pace-drain" to "配速+用完再换",
    )
    val groupRoutings = routings + listOf(
        "cheap" to "最便宜优先", "expiring" to "快过期的免费额度优先", "free-cheap" to "免费优先再按价格",
        "fit" to "最小够用上下文优先", "manual" to "手动指定成员",
    )
    fun routingName(v: String, list: List<Pair<String, String>> = groupRoutings) = list.firstOrNull { it.first == v }?.second ?: v

    fun name(p: JSONObject) = p.optString("name").ifEmpty { p.optString("id") }

    fun status(p: JSONObject): Pair<String, Int> = when {
        p.optBoolean("off") -> "已关闭" to C.MUTED
        p.optString("listError").isNotEmpty() -> "列表出错" to C.WARN
        p.optBoolean("ready") -> "可用" to C.OK
        else -> "未就绪" to C.WARN
    }

    suspend fun load(): JSONObject = Api.obj("/api/providers")
}

class ProvidersPage : Page() {
    override val pageTitle = "供应商"

    override suspend fun load(box: LinearLayout) {
        val st = ProvUtil.load()
        val list = st.optJSONArray("providers").objs()
        val top = box.row()
        top.button("添加供应商", false) { HostActivity.open(requireContext(), "addprovider") }
        top.button("订阅账号登录") { SignIn.start(this) }
        top.button("额度") { HostActivity.open(requireContext(), "quotas") }
        box.gap(4)
        val on = list.count { !it.optBoolean("off") }
        box.muted("共 ${list.size} 个，开启 $on 个 · 排在前面的先被尝试")
        box.gap(6)
        for (p in list) {
            val id = p.optString("id")
            val c = box.card { HostActivity.open(requireContext(), "provider", id) }
            val t = c.row()
            t.text(ProvUtil.name(p), 16f, bold = true)
            val (s, col) = ProvUtil.status(p)
            t.tag(s, col)
            if (p.optString("preset").isNotEmpty() && p.optString("preset") != id) t.tag(p.optString("preset"), C.MUTED)
            if (p.has("account") && !p.isNull("account")) t.tag("订阅", C.INFO)
            if (p.optBoolean("sponsored")) t.tag("赞助", C.WARN)
            val models = p.optJSONArray("models")?.length() ?: 0
            val keys = p.optJSONArray("keyList")?.length() ?: 0
            val info = buildString {
                append("暴露 ${p.optInt("exposed")} / $models 个模型")
                if (keys > 0) append(" · $keys 个密钥")
                val r = p.optString("routing")
                if (keys > 1 || r.isNotEmpty()) append(" · ").append(ProvUtil.routingName(r, ProvUtil.routings))
            }
            c.muted(info)
            val host = p.optString("host")
            if (host.isNotEmpty()) c.muted(host)
            val agents = p.optJSONArray("agents").objs().filter { it.optBoolean("current") }
            if (agents.isNotEmpty()) c.text("正在使用：" + agents.joinToString("、") { it.optString("name") }, 12.5f, color = C.INFO)
            if (p.optString("listError").isNotEmpty()) c.text(p.optString("listError"), 12f, color = C.WARN)
            if (p.optString("error").isNotEmpty()) c.text(p.optString("error"), 12f, color = C.BAD)
        }
    }
}

class ProviderPage : Page() {
    override val pageTitle: String get() = "供应商 · " + arg()

    override suspend fun load(box: LinearLayout) {
        val id = arg()
        val st = ProvUtil.load()
        val p = st.optJSONArray("providers").objs().firstOrNull { it.optString("id") == id }
            ?: throw ApiError("没有找到供应商 $id（可能已被删除或改名）")
        val ctx = requireContext()

        // 头部
        val c = box.card()
        val t = c.row()
        t.text(ProvUtil.name(p), 18f, bold = true)
        val (s, col) = ProvUtil.status(p)
        t.tag(s, col)
        c.kv("ID", id)
        if (p.optString("preset").isNotEmpty()) c.kv("预设", p.optString("preset"))
        if (p.optString("host").isNotEmpty()) c.kv("地址", p.optString("host"))
        for (k in listOf("chat" to "Chat", "responses" to "Responses", "anthropic" to "Anthropic", "gemini" to "Gemini")) {
            if (p.optString(k.first).isNotEmpty()) c.kv(k.second, p.optString(k.first))
        }
        if (p.optString("proxy").isNotEmpty()) c.kv("代理", p.optString("proxy"))
        c.kv("路由", ProvUtil.routingName(p.optString("routing"), ProvUtil.routings))
        if (p.optString("fetched").isNotEmpty()) c.kv("列表更新", Fmt.ago(p.optString("fetched")))
        if (p.optString("website").isNotEmpty()) c.kv("官网", p.optString("website"))
        c.gap(6)
        c.switchRow("启用", !p.optBoolean("off"), "关闭后保留密钥，但智能体拿不到它的模型") { on ->
            act(if (on) "已开启" else "已关闭") { Api.post("/api/provider/" + (if (on) "on" else "off"), JSONObject().put("id", id)) }
        }
        val r = c.row()
        r.button("测试连接", false) { test(id, null) }
        r.button("查余额") { balance(id) }
        r.button("刷新模型") { act("模型列表已刷新") { Api.post("/api/provider/models", JSONObject().put("id", id)) } }
        val r2 = c.row()
        r2.button("路由方式") {
            Dlg.choose(ctx, "多个密钥/账号之间怎么分配", ProvUtil.routings.map { it.second }) { i ->
                act("已设置") { Api.post("/api/provider/route", JSONObject().put("id", id).put("routing", ProvUtil.routings[i].first)) }
            }
        }
        r2.button("网页编辑") { HostActivity.open(ctx, "web") }
        r2.button("原始数据") { Dlg.text(ctx, id, JsonRender.pretty(p)) }
        r2.button("删除") {
            Dlg.confirm(ctx, "删除供应商 ${ProvUtil.name(p)}？", "用它模型的智能体会被换到别的模型。此操作不可撤销。", "删除") {
                launch {
                    Api.post("/api/provider/delete", JSONObject().put("id", id))
                    ctx.toast("已删除"); activity?.finish()
                }
            }
        }

        // 密钥
        val keys = p.optJSONArray("keyList").objs()
        box.section("密钥（${keys.size}）· 按尝试顺序")
        val kc = box.card()
        val kr = kc.row()
        kr.button("添加密钥", false) {
            Dlg.form(ctx, "添加密钥", listOf(Triple("名字（可选）", "", false), Triple("API Key", "", true))) { v ->
                if (v[1].isNotBlank()) act("已添加") { Api.post("/api/keys/add", JSONObject().put("id", id).put("name", v[0].trim()).put("key", v[1].trim())) }
            }
        }
        kr.button("批量导入") {
            Dlg.input(ctx, "批量导入密钥", "每行一个，或用逗号分隔", multi = true) { v ->
                if (v.isNotBlank()) act("已导入") { Api.post("/api/keys/import", JSONObject().put("id", id).put("key", v)) }
            }
        }
        if (keys.isEmpty()) kc.muted("没有密钥（订阅账号或本地模型可能不需要）")
        for (k in keys) keyRow(kc, id, k)

        // 订阅账号
        val acct = p.optJSONObject("account")
        if (acct != null) {
            val logins = acct.optJSONArray("logins").objs()
            box.section("订阅账号（${logins.size}）")
            val ac = box.card()
            ac.row().button("再登录一个账号", false) { SignIn.start(this, acct.optString("agent")) }
            for (l in logins) loginRow(ac, l)
        }

        // 模型
        val models = p.optJSONArray("models").objs()
        box.section("模型（暴露 ${p.optInt("exposed")} / ${models.size}）")
        val mc = box.card()
        mc.muted("点模型可测试 / 改名。勾选哪些模型对智能体可见，请在「网页编辑」中修改。")
        val sorted = models.sortedByDescending { it.optBoolean("on") }
        for (m in sorted.take(400)) {
            val mid = m.optString("id")
            val line = hbox(ctx)
            val colm = vbox(ctx)
            colm.text((if (m.optBoolean("on")) "● " else "○ ") + m.optString("name").ifEmpty { mid }, 14f, color = if (m.optBoolean("on")) null else C.MUTED)
            val sub = buildString {
                if (m.optString("name").isNotEmpty() && m.optString("name") != mid) append(mid).append(" · ")
                val ctxN = m.optInt("context"); if (ctxN > 0) append("${num(ctxN.toDouble())} 上下文 · ")
                if (m.optBoolean("images")) append("看图 · ")
                if (m.optBoolean("free") || m.optBoolean("zero")) append("免费 · ")
                val ef = m.optJSONArray("efforts").strs(); if (ef.isNotEmpty()) append("推理 ").append(ef.joinToString("/")).append(" · ")
            }.trimEnd(' ', '·')
            if (sub.isNotEmpty()) colm.muted(sub, 11.5f)
            line.addView(colm, lp(0, weight = 1f))
            line.setPadding(0, ctx.dp(5), 0, ctx.dp(5))
            line.setOnClickListener {
                Dlg.choose(ctx, mid, listOf("测试这个模型", "改显示名", "复制 ID（${id}/${mid}）")) { i ->
                    when (i) {
                        0 -> test(id, mid)
                        1 -> Dlg.input(ctx, "显示名", "留空恢复默认", m.optString("name")) { n ->
                            act("已改名") { Api.post("/api/provider/name", JSONObject().put("id", id).put("model", mid).put("modelName", n.trim())) }
                        }
                        2 -> ctx.copy("$id/$mid")
                    }
                }
            }
            mc.addView(line)
        }
        if (models.size > 400) mc.muted("… 还有 ${models.size - 400} 个")
    }

    private fun keyRow(kc: LinearLayout, pid: String, k: JSONObject) {
        val ctx = requireContext()
        val ref = k.optString("id")
        val line = vbox(ctx)
        line.setPadding(0, ctx.dp(8), 0, ctx.dp(6))
        val t = line.row()
        t.text(k.optString("name").ifEmpty { k.optString("masked") }, 14.5f, bold = true)
        if (k.optBoolean("active")) t.tag("首选", C.OK)
        if (!k.optBoolean("on")) t.tag("已关闭", C.MUTED)
        if (k.has("rest") && !k.isNull("rest")) t.tag("休息中", C.WARN)
        if (k.optString("protocol").isNotEmpty()) t.tag(k.optString("protocol"), C.MUTED)
        if (k.optInt("weight") > 0) t.tag("权重 ${k.optInt("weight")}", C.MUTED)
        if (k.optString("name").isNotEmpty()) line.muted(k.optString("masked"))
        k.optJSONObject("balance")?.let { b -> line.muted("余额估计：" + JsonRender.prim(b.opt("amount") ?: b.opt("left") ?: b.toString())) }
        k.optJSONObject("rest")?.let { rs -> line.text("休息：" + (rs.optString("why").ifEmpty { rs.toString() }), 12f, color = C.WARN) }
        line.setOnClickListener {
            val items = listOf("设为首选", if (k.optBoolean("on")) "关闭" else "开启", "重命名", "替换密钥", "设置权重", "删除")
            Dlg.choose(ctx, k.optString("name").ifEmpty { k.optString("masked") }, items) { i ->
                val body = JSONObject().put("id", pid).put("ref", ref)
                when (i) {
                    0 -> act("已设为首选") { Api.post("/api/keys/use", body) }
                    1 -> act("已切换") { Api.post("/api/keys/" + (if (k.optBoolean("on")) "off" else "on"), body) }
                    2 -> Dlg.input(ctx, "重命名", "名字", k.optString("name")) { n -> act("已改名") { Api.post("/api/keys/rename", body.put("name", n.trim())) } }
                    3 -> Dlg.input(ctx, "替换密钥", "新的 API Key", secret = true) { n -> if (n.isNotBlank()) act("已替换") { Api.post("/api/keys/replace", body.put("key", n.trim())) } }
                    4 -> Dlg.input(ctx, "权重（按权重路由时生效）", "整数", k.optInt("weight").toString(), number = true) { n -> act("已设置") { Api.post("/api/keys/weight", body.put("weight", n.trim().toIntOrNull() ?: 0)) } }
                    5 -> Dlg.confirm(ctx, "删除这个密钥？", k.optString("masked"), "删除") { act("已删除") { Api.post("/api/keys/remove", body) } }
                }
            }
        }
        kc.addView(line)
    }

    private fun loginRow(ac: LinearLayout, l: JSONObject) {
        val ctx = requireContext()
        val line = vbox(ctx)
        line.setPadding(0, ctx.dp(8), 0, ctx.dp(6))
        val t = line.row()
        t.text(l.optString("user"), 14.5f, bold = true)
        if (l.optString("plan").isNotEmpty()) t.tag(l.optString("plan"), C.INFO)
        if (l.optBoolean("active")) t.tag("当前", C.OK)
        if (!l.optBoolean("on")) t.tag("已关闭", C.MUTED)
        if (l.optBoolean("paused")) t.tag("暂停", C.WARN)
        if (l.optString("lapsed").isNotEmpty()) line.text("失效：" + l.optString("lapsed"), 12f, color = C.BAD)
        line.setOnClickListener {
            val body = JSONObject().put("agent", l.optString("agent")).put("user", l.optString("user"))
            Dlg.choose(ctx, l.optString("user"), listOf(if (l.optBoolean("on")) "关闭这个账号" else "开启这个账号", "重新登录", "移除（登出）")) { i ->
                when (i) {
                    0 -> act("已切换") { Api.post("/api/login/" + (if (l.optBoolean("on")) "off" else "on"), body) }
                    1 -> SignIn.start(this, l.optString("agent"), l.optString("user"))
                    2 -> Dlg.confirm(ctx, "移除 ${l.optString("user")}？", "", "移除") { act("已移除") { Api.post("/api/login/forget", body) } }
                }
            }
        }
        ac.addView(line)
    }

    private fun test(id: String, model: String?) = launch {
        val ctx = requireContext()
        ctx.toast("测试中…")
        val body = JSONObject().put("id", id)
        if (model != null) body.put("test", JSONArray().put(model))
        val r = Api.post("/api/provider/test", body) as? JSONObject ?: JSONObject()
        val results = r.optJSONArray("results").objs()
        val text = if (results.isEmpty()) JsonRender.pretty(r) else results.joinToString("\n\n") { x ->
            val ok = x.optBoolean("ok")
            (if (ok) "✅ " else "❌ ") + listOf(x.optString("protocol"), x.optString("model"), x.optString("account")).filter { it.isNotEmpty() }.joinToString(" · ") +
                (if (x.optLong("ms") > 0) "  ${Fmt.ms(x.optLong("ms"))}" else "") +
                (if (x.optInt("status") > 0) "  HTTP ${x.optInt("status")}" else "") +
                (if (x.optString("error").isNotEmpty()) "\n" + x.optString("error") else "")
        }
        Dlg.text(ctx, "测试结果", text)
    }

    private fun balance(id: String) = launch {
        val r = Api.post("/api/provider/balance", JSONObject().put("id", id)) as? JSONObject ?: JSONObject()
        val text = if (r.optBoolean("ok")) "余额：${r.opt("amount")}" + (r.optJSONArray("groups")?.let { "\n\n" + it.toString(2) } ?: "")
        else "没能读到余额。" + (if (r.optString("error").isNotEmpty()) "\n" + r.optString("error") else "") + (if (r.optBoolean("undetected")) "\n这个中转站没有公开余额接口。" else "")
        Dlg.text(requireContext(), "余额", text)
    }
}

/** 订阅账号登录（Claude / Codex / Copilot / Gemini…）：服务器发起 OAuth，手机打开链接完成。 */
object SignIn {
    private val agents = listOf("claude" to "Claude（Pro / Max）", "codex" to "ChatGPT / Codex", "copilot" to "GitHub Copilot", "gemini" to "Gemini", "antigravity" to "Antigravity")

    fun start(page: Page, agent: String? = null, user: String = "") {
        val ctx = page.requireContext()
        if (agent == null) {
            Dlg.choose(ctx, "登录哪种订阅？", agents.map { it.second } + listOf("其他（输入 ID）")) { i ->
                if (i < agents.size) start(page, agents[i].first)
                else Dlg.input(ctx, "订阅 ID", "如 grok、qoder") { v -> if (v.isNotBlank()) start(page, v.trim()) }
            }
            return
        }
        page.launch {
            val st = Api.post("/api/signin", JSONObject().put("agent", agent).put("user", user).put("linkOnly", true)) as? JSONObject ?: JSONObject()
            show(page, st)
        }
    }

    private fun show(page: Page, st: JSONObject) {
        val ctx = page.requireContext()
        val id = st.optString("id")
        val box = vbox(ctx, 20)
        box.text("1. 打开登录页并完成授权", 14f, bold = true)
        val url = st.optString("url")
        if (url.isNotEmpty()) {
            box.text(url, 12f, mono = true, selectable = true)
            val r = box.row()
            r.button("打开", false) { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            r.button("复制链接") { ctx.copy(url) }
        } else box.muted("服务器还在准备（${st.optString("installing").ifEmpty { st.optString("state") }}），稍后点「查看状态」。")
        if (st.optString("code").isNotEmpty()) {
            box.gap(6)
            box.text("设备码：" + st.optString("code"), 18f, bold = true, selectable = true)
        }
        if (st.optString("instructions").isNotEmpty()) box.muted(st.optString("instructions"))
        box.gap(8)
        box.text("2. 如果浏览器最后跳到打不开的 localhost 地址，把那个完整地址粘贴到下面：", 13f)
        val (til, et) = field(ctx, "回调地址 / 授权码")
        box.addView(til)
        val status = box.muted("状态：" + st.optString("state"))
        val d = com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx).setTitle("订阅登录 · " + st.optString("agent"))
            .setView(android.widget.ScrollView(ctx).apply { addView(box) })
            .setPositiveButton("提交回调", null).setNeutralButton("取消登录", null).setNegativeButton("关闭", null).create()
        d.setOnShowListener {
            d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val v = et.text?.toString()?.trim().orEmpty()
                if (v.isEmpty()) return@setOnClickListener
                page.launch { Api.post("/api/signin/$id/callback", JSONObject().put("url", v)); ctx.toast("已提交") }
            }
            d.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                page.launch { Api.post("/api/signin/$id/cancel"); d.dismiss() }
            }
        }
        d.show()
        page.viewLifecycleOwner.lifecycleScope.launch {
            repeat(200) {
                delay(3000)
                if (!d.isShowing) return@launch
                val s = runCatching { Api.obj("/api/signin/$id") }.getOrNull() ?: return@repeat
                val state = s.optString("state")
                status.text = "状态：$state" + (if (s.optString("user").isNotEmpty()) " · " + s.optString("user") else "") + (if (s.optString("error").isNotEmpty()) "\n" + s.optString("error") else "")
                if (state == "done") { ctx.toast("登录成功：" + s.optString("user")); d.dismiss(); page.reload(); return@launch }
                if (state == "failed" || state == "canceled") return@launch
            }
        }
    }
}

class AddProviderPage : Page() {
    override val pageTitle = "添加供应商"

    override suspend fun load(box: LinearLayout) {
        val st = ProvUtil.load()
        val presets = st.optJSONArray("presets").objs()
        val ctx = requireContext()
        val c = box.card()
        c.title("自定义（任意 OpenAI / Anthropic 兼容接口）")
        val (t1, eName) = field(ctx, "名字（如 我的中转）"); c.addView(t1)
        val (t2, eUrl) = field(ctx, "OpenAI Chat 地址（如 https://api.xx.com/v1）"); c.addView(t2)
        val (t3, eAnth) = field(ctx, "Anthropic 地址（可选）"); c.addView(t3)
        val (t4, eKey) = field(ctx, "API Key", secret = true); c.addView(t4)
        c.gap(8)
        c.row().button("探测并添加", false) {
            val name = eName.text.toString().trim()
            val url = eUrl.text.toString().trim()
            val anth = eAnth.text.toString().trim()
            if (name.isEmpty() || (url.isEmpty() && anth.isEmpty())) { ctx.toast("名字和至少一个地址必填"); return@button }
            act("已添加") {
                val body = JSONObject().put("new", true).put("name", name).put("key", eKey.text.toString().trim())
                if (url.isNotEmpty()) body.put("chat", url)
                if (anth.isNotEmpty()) body.put("anthropic", anth)
                Api.post("/api/provider/save", body)
                activity?.finish()
            }
        }

        box.section("预设（${presets.size}）· 点一下填 Key 即可")
        val groups = presets.groupBy { it.optString("kind") }
        val order = listOf("partner" to "合作伙伴", "vendor" to "官方厂商", "relay" to "中转 / 聚合", "local" to "本地", "remote" to "远程 magpie")
        val names = order.map { it.first }
        for ((kind, label) in order + groups.keys.filter { it !in names }.map { it to it }) {
            val ps = groups[kind] ?: continue
            box.muted(label)
            val pc = box.card()
            for (p in ps) {
                val line = vbox(ctx)
                line.setPadding(0, ctx.dp(6), 0, ctx.dp(6))
                val t = line.row()
                t.text(p.optString("short").ifEmpty { p.optString("name") }, 14.5f, bold = true)
                if (p.optBoolean("added")) t.tag("已添加", C.OK)
                if (p.optBoolean("sponsored")) t.tag("赞助", C.WARN)
                if (p.optString("note").isNotEmpty()) line.muted(p.optString("note"))
                line.setOnClickListener { addPreset(p) }
                pc.addView(line)
            }
        }
    }

    private fun addPreset(p: JSONObject) {
        val ctx = requireContext()
        val pid = p.optString("id")
        val keysUrl = p.optString("keysUrl")
        val hint = p.optString("keyHint").ifEmpty { if (p.optBoolean("noKey")) "API Key（可选）" else "API Key" }
        val box = vbox(ctx, 20)
        if (keysUrl.isNotEmpty()) box.button("去官网拿 Key") { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(keysUrl))) }
        val (til, et) = field(ctx, hint, secret = true)
        box.addView(til)
        val (til2, et2) = field(ctx, "名字（可选，同一预设加多个时用）")
        box.addView(til2)
        com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx).setTitle("添加 " + p.optString("name")).setView(box)
            .setPositiveButton("添加") { _, _ ->
                act("已添加") {
                    val body = JSONObject().put("new", true).put("preset", pid).put("key", et.text.toString().trim())
                    val n = et2.text.toString().trim()
                    if (n.isNotEmpty()) body.put("name", n)
                    Api.post("/api/provider/save", body)
                }
            }.setNegativeButton("取消", null).show()
    }
}
