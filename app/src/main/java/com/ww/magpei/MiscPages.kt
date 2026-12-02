package com.ww.magpei

import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject

class SettingsPage : Page() {
    override val pageTitle = "设置"
    private var filter = ""

    private val meta = setOf("version", "dir", "portable", "gateway", "addrEnv", "nameEnv", "log", "builtins", "fx")
    private val common = listOf(
        "name" to "实例名", "lang" to "界面语言（zh / en / ja）", "theme" to "主题（light / dark / auto）", "currency" to "货币（usd / cny）",
        "proxy" to "全局代理", "port" to "网关端口", "lan" to "允许局域网访问", "hideRequestText" to "不保存请求内容",
        "requestArchive" to "归档请求", "gatewayKeepDays" to "网关记录保留天数", "redact" to "隐私脱敏",
        "noAccountDiscovery" to "不自动发现订阅账号", "quotaLeft" to "额度显示剩余而非已用", "usageAlert" to "用量提醒 %",
        "balanceAlert" to "余额提醒", "resetReminder" to "重置提醒", "searchAll" to "所有模型可联网搜索", "vision" to "看图模型",
        "imageGen" to "生图模型", "busyLoad" to "繁忙判定负载", "plainNames" to "模型显示简名", "bareModelIDs" to "裸模型 ID",
        "fullContext" to "完整上下文", "noAutoUpdate" to "关闭自动更新", "autoRestart" to "更新后自动重启", "updateChannel" to "更新通道",
        "barkServer" to "Bark 服务器", "barkKey" to "Bark Key", "telegramToken" to "Telegram Bot Token", "telegramChat" to "Telegram Chat ID",
        "discordWebhook" to "Discord Webhook",
    )

    override suspend fun load(box: LinearLayout) {
        val s = Api.obj("/api/settings")
        val ctx = requireContext()
        val c = box.card()
        c.text("magpie ${s.optString("version")}", 17f, bold = true)
        c.kv("网关", s.optString("gateway"))
        c.kv("数据目录", s.optString("dir"))
        if (s.optString("log").isNotEmpty()) c.kv("日志", s.optString("log"))
        val r = c.row()
        r.button("检查更新", false) {
            launch {
                Api.post("/api/update/check")
                val u = Api.obj("/api/update")
                Dlg.text(ctx, "更新", JsonRender.pretty(u))
            }
        }
        r.button("安装更新") { Dlg.confirm(ctx, "安装最新版本？", "magpie 会下载并重启。") { act("已开始安装") { Api.post("/api/update/install") } } }
        r.button("搜索") { Dlg.input(ctx, "筛选设置", "键名或中文", filter) { filter = it.trim(); reload() } }

        box.section("常用")
        val cc = box.card()
        for ((k, label) in common) {
            if (!s.has(k)) continue
            if (filter.isNotEmpty() && !k.contains(filter, true) && !label.contains(filter)) continue
            settingRow(cc, s, k, label)
        }

        box.section("全部设置（${s.length()} 项）")
        val ac = box.card()
        ac.muted("点击修改，保存方式与网页版相同（未列出的字段保持不变）。复杂项点开后可编辑 JSON。", 11.5f)
        for (k in s.keys().asSequence().toList().sorted()) {
            if (k in meta) continue
            if (filter.isNotEmpty() && !k.contains(filter, true)) continue
            settingRow(ac, s, k, k)
        }
    }

    private fun settingRow(c: LinearLayout, s: JSONObject, k: String, label: String) {
        val ctx = requireContext()
        val v = s.opt(k)
        when (v) {
            is Boolean -> c.switchRow(label, v, if (label != k) k else null) { on -> save(k, on) }
            is JSONObject, is JSONArray -> {
                val line = vbox(ctx)
                line.setPadding(0, ctx.dp(6), 0, ctx.dp(6))
                line.text(label, 14f)
                val n = if (v is JSONArray) v.length() else (v as JSONObject).length()
                line.muted("${if (label != k) "$k · " else ""}${if (v is JSONArray) "列表" else "对象"} · $n 项  ›")
                line.setOnClickListener {
                    Dlg.input(ctx, k, "JSON", JsonRender.pretty(v), multi = true) { txt ->
                        val parsed = try { Api.parse(txt) } catch (e: Exception) { null }
                        if (parsed !is JSONObject && parsed !is JSONArray) { ctx.toast("不是合法 JSON"); return@input }
                        save(k, parsed!!)
                    }
                }
                c.addView(line)
            }
            else -> {
                val line = vbox(ctx)
                line.setPadding(0, ctx.dp(6), 0, ctx.dp(6))
                line.text(label, 14f)
                val shown = if (v == null || v == JSONObject.NULL) "（空）" else v.toString().ifEmpty { "（空）" }
                val secret = k.contains("token", true) || k.contains("key", true) && !k.contains("keep", true)
                line.muted((if (label != k) "$k · " else "") + (if (secret && shown != "（空）") "••••••" else shown) + "  ›")
                line.setOnClickListener {
                    val isNum = v is Number
                    Dlg.input(ctx, label, k, if (v == null || v == JSONObject.NULL) "" else v.toString(), secret = secret, number = isNum) { txt ->
                        val out: Any = if (isNum) (txt.trim().toLongOrNull() ?: txt.trim().toDoubleOrNull() ?: 0) else txt
                        save(k, out)
                    }
                }
                c.addView(line)
            }
        }
    }

    private fun save(k: String, v: Any) = act("已保存") { Api.post("/api/settings", JSONObject().put(k, v)) }
}

class GatewayPage : Page() {
    override val pageTitle = "网关 / 实时"

    override suspend fun load(box: LinearLayout) {
        val ctx = requireContext()
        val r = box.row()
        r.button("暂停网关", false) { Dlg.confirm(ctx, "暂停网关？", "所有智能体的请求会被挡住，直到恢复。") { act("已暂停") { Api.post("/api/gateway/pause", JSONObject().put("on", true)) } } }
        r.button("恢复网关") { act("已恢复") { Api.post("/api/gateway/pause", JSONObject().put("on", false)) } }
        r.button("重启网关") { Dlg.confirm(ctx, "重启网关？") { act("已重启") { Api.post("/api/gateway/restart") } } }

        val traffic = runCatching { Api.get("/api/usage/traffic") }.getOrNull()
        if (traffic != null) { box.section("实时流量"); JsonRender.render(box.card(), traffic) }

        val h = Api.obj("/api/gateway/history")
        val routes = h.optJSONArray("routes").objs()
        box.section("最近路由（${routes.size}）")
        for (rt in routes.takeLast(80).reversed()) {
            val c = box.card { Dlg.text(ctx, "路由详情", JsonRender.pretty(rt)) }
            val t = c.row()
            t.text(rt.optString("model").ifEmpty { rt.optString("asked").ifEmpty { rt.optString("id") } }, 14f, bold = true)
            val status = rt.optInt("status")
            if (status > 0) t.tag("$status", if (status >= 400) C.BAD else C.OK)
            val time = rt.optString("at").ifEmpty { rt.optString("t").ifEmpty { rt.optString("start") } }
            val line = listOf(if (time.isNotEmpty()) Fmt.time(time, true) else "", rt.optString("agent"), rt.optString("provider"), rt.optString("account"))
                .filter { it.isNotEmpty() }.joinToString(" · ")
            if (line.isNotEmpty()) c.muted(line)
            if (rt.optString("error").isNotEmpty()) c.text(rt.optString("error"), 12f, color = C.BAD)
        }
        val tallies = h.opt("tallies")
        if (tallies != null && tallies != JSONObject.NULL) { box.section("今日各账号/密钥"); JsonRender.render(box.card(), tallies) }
    }
}

/** 通用只读浏览页：arg 是 GET 路径。 */
class JsonPage : Page() {
    override val pageTitle: String get() = arg().ifEmpty { "数据" }

    override suspend fun load(box: LinearLayout) {
        val path = arg().ifEmpty { "/api/state" }
        val v = Api.get(path)
        val r = box.row()
        r.button("复制 JSON", false) { requireContext().copy(JsonRender.pretty(v)) }
        r.button("原文") { Dlg.text(requireContext(), path, JsonRender.pretty(v).take(80000)) }
        JsonRender.render(box.card(), v)
    }
}

class MorePage : Page() {
    override val pageTitle = "更多"

    override suspend fun load(box: LinearLayout) {
        val ctx = requireContext()
        fun item(c: LinearLayout, title: String, sub: String, go: () -> Unit) {
            val l = vbox(ctx)
            l.setPadding(0, ctx.dp(9), 0, ctx.dp(9))
            l.text(title, 15f, bold = true)
            l.muted(sub)
            l.setOnClickListener { go() }
            c.addView(l)
        }
        box.section("管理")
        val a = box.card()
        item(a, "网关 Key", "新建 / 限额 / 限定模型 / 轮换 / 权限") { HostActivity.open(ctx, "keys") }
        item(a, "用量统计", "今天 / 7 天 / 30 天，按模型、供应商、智能体") { HostActivity.open(ctx, "usage") }
        item(a, "请求明细", "每一次调用的模型、耗时、Token、花费、错误") { HostActivity.open(ctx, "requests", "today") }
        item(a, "额度 / 余额", "订阅窗口、套餐与中转余额") { HostActivity.open(ctx, "quotas") }
        item(a, "会话", "各智能体的会话与内容") { HostActivity.open(ctx, "sessions") }
        item(a, "配置档", "保存 / 应用 / 改名 / 删除") { HostActivity.open(ctx, "profiles") }
        item(a, "网关 / 实时", "暂停恢复、实时流量、最近路由") { HostActivity.open(ctx, "gateway") }
        item(a, "设置", "全部 260 多项设置，可直接修改") { HostActivity.open(ctx, "settings") }

        box.section("工具")
        val b = box.card()
        item(b, "对话", "用网关 Key 直接和任意模型聊天（流式）") { HostActivity.open(ctx, "chat") }
        item(b, "API 控制台", "任意 GET / POST 调用 magpie 的全部 400+ 接口") { HostActivity.open(ctx, "console") }
        item(b, "完整网页版", "自动登录的官方网页，覆盖所有剩余功能") { HostActivity.open(ctx, "web") }
        item(b, "连接", "地址、Web 密钥、网关 Key，多配置切换") { HostActivity.open(ctx, "conn") }

        box.section("数据浏览（只读）")
        val d = box.card()
        val browse = listOf(
            "/api/library" to "资料库（MCP 服务器 / 技能）", "/api/plugins" to "插件", "/api/masking/summary" to "脱敏统计",
            "/api/memory/stats" to "Magpie Memory", "/api/artifacts" to "产物", "/api/archive" to "请求归档",
            "/api/speeds" to "模型速度", "/api/model-loads" to "模型负载", "/api/lanes" to "通道", "/api/upstream" to "上游",
            "/api/catalog/models" to "模型目录", "/api/usage/heatmap" to "用量热力图", "/api/sessions/stats" to "会话统计",
            "/api/remote" to "远程 magpie", "/api/davsync" to "WebDAV 同步", "/api/autobackup" to "自动备份",
            "/api/whatsnew" to "更新内容", "/api/drift" to "配置漂移", "/api/account-groups" to "账号组",
        )
        for ((p, t) in browse) item(d, t, p) { HostActivity.open(ctx, "json", p) }
        box.gap(10)
        box.muted("Magpie 管家 ${BuildConfig.VERSION_NAME} · 非官方客户端，接口与 magpie 网页版一致", 11.5f)
    }
}
