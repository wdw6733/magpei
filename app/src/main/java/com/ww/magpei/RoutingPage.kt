package com.ww.magpei

import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject

object GroupUtil {
    suspend fun load(): JSONObject = Api.obj("/api/groups")

    fun memberLabel(m: JSONObject): String {
        val name = m.optString("name")
        val model = m.optString("model")
        return when {
            m.optBoolean("group") -> "分组 · " + name.ifEmpty { m.optString("id") }
            name.isNotEmpty() && model.isNotEmpty() -> "$name · $model"
            else -> m.optString("id")
        } + (if (m.optString("effort").isNotEmpty()) " (${m.optString("effort")})" else "")
    }

    fun slug(s: String): String = s.lowercase().replace(Regex("[^a-z0-9.-]+"), "-").trim('-')

    suspend fun save(g: JSONObject, from: String) {
        val body = JSONObject(g.toString())
        body.put("from", from)
        Api.post("/api/groups/save", body)
    }

    fun pickModel(page: Page, all: JSONObject, run: (String) -> Unit) {
        val models = all.optJSONArray("models").objs()
        val groups = all.optJSONArray("groups").objs()
        val ids = groups.map { "group/" + it.optString("id") } + models.map { it.optString("id") }
        val labels = groups.map { "[分组] " + it.optString("name").ifEmpty { it.optString("id") } } +
            models.map { "[" + it.optString("providerName").ifEmpty { it.optString("provider") } + "] " + it.optString("name").ifEmpty { it.optString("id") } }
        Dlg.search(page.requireContext(), "选择模型", labels + listOf("✎ 手动输入 provider/model")) { i ->
            if (i < ids.size) run(ids[i])
            else Dlg.input(page.requireContext(), "成员", "provider/model[:effort] 或 group/<id>") { v -> if (v.isNotBlank()) run(v.trim()) }
        }
    }
}

class RoutingPage : Page() {
    override val pageTitle = "路由"

    override suspend fun load(box: LinearLayout) {
        val all = GroupUtil.load()
        val ctx = requireContext()
        val groups = all.optJSONArray("groups").objs()

        val top = box.row()
        top.button("新建分组", false) { create(all) }
        top.button("从模板") { fromTemplate(all) }
        top.button("导入文本") {
            Dlg.input(ctx, "导入分组", "粘贴别人分享的分组文本", multi = true) { v ->
                if (v.isNotBlank()) act("已导入") { Api.post("/api/groups/import", JSONObject().put("text", v)) }
            }
        }

        val sc = box.card()
        sc.switchRow("自动发现分组", all.optBoolean("found"), "同一个模型由多个供应商提供时，magpie 自动组成分组并在它们之间故障转移") { on ->
            act("已设置") { Api.post("/api/groups/found", JSONObject().put("on", on)) }
        }
        sc.switchRow("单供应商也成组", all.optBoolean("ofOne"), "只有一个供应商的模型也生成自动分组") { on ->
            act("已设置") { Api.post("/api/groups/ofone", JSONObject().put("on", on)) }
        }

        box.section("分组（${groups.size}）· 智能体可以把模型设成 group/<id>")
        if (groups.isEmpty()) box.card().muted("还没有分组。分组可以把多个供应商的模型合成一个，额度用完自动换下一个。")
        for (g in groups) {
            val id = g.optString("id")
            val c = box.card { HostActivity.open(ctx, "group", id) }
            val t = c.row()
            t.text(g.optString("name").ifEmpty { id }, 16f, bold = true)
            if (g.optBoolean("disabled")) t.tag("已停用", C.MUTED) else t.tag(if (g.optBoolean("ready")) "可用" else "无可用成员", if (g.optBoolean("ready")) C.OK else C.WARN)
            t.tag(ProvUtil.routingName(g.optString("routing")), C.INFO)
            if (g.optBoolean("free")) t.tag("免费", C.OK)
            c.muted("group/$id")
            val info = g.optJSONArray("memberInfo").objs()
            val off = g.optJSONArray("off").strs().toSet()
            for (m in info.take(6)) {
                val mark = when { off.contains(m.optString("id")) -> "○"; m.optBoolean("ready") -> "●"; else -> "◌" }
                val picked = g.optString("pick") == m.optString("id") || g.optString("picked") == m.optString("id")
                c.text("$mark ${GroupUtil.memberLabel(m)}" + if (picked) "  ← 当前" else "", 13f, color = if (m.optBoolean("ready") && !off.contains(m.optString("id"))) null else C.MUTED)
            }
            if (info.size > 6) c.muted("… 共 ${info.size} 个成员")
            val note = g.optString("note"); if (note.isNotEmpty()) c.muted(note)
        }

        val pools = all.optJSONArray("pools").objs()
        if (pools.isNotEmpty()) {
            box.section("账号 / 密钥池（${pools.size}）")
            for (p in pools) {
                val c = box.card()
                c.text(p.optString("name").ifEmpty { p.optString("provider") }, 14.5f, bold = true)
                c.muted("${p.optJSONArray("who")?.length() ?: 0} 个${if (p.optString("kind") == "key") "密钥" else "账号"} · " + ProvUtil.routingName(p.optString("routing")))
            }
        }
    }

    private fun create(all: JSONObject) {
        val ctx = requireContext()
        Dlg.form(ctx, "新建分组", listOf(Triple("名字", "", false), Triple("ID（小写字母数字和横线，可留空自动生成）", "", false))) { v ->
            val name = v[0].trim()
            var id = GroupUtil.slug(v[1].ifBlank { name })
            if (id.isEmpty()) id = "group-" + (System.currentTimeMillis() % 100000)
            GroupUtil.pickModel(this, all) { first ->
                act("已创建，进入分组继续添加成员") {
                    val g = JSONObject().put("id", id).put("name", name.ifEmpty { id }).put("members", JSONArray().put(first))
                    GroupUtil.save(g, "")
                    HostActivity.open(ctx, "group", id)
                }
            }
        }
    }

    private fun fromTemplate(all: JSONObject) {
        val ts = all.optJSONArray("templates").objs()
        if (ts.isEmpty()) { requireContext().toast("这个版本没有模板"); return }
        Dlg.choose(requireContext(), "模板", ts.map { it.optString("name").ifEmpty { it.optString("kind") } + (if (it.optString("why").isNotEmpty()) " — " + it.optString("why") else "") }) { i ->
            val t = ts[i]
            Dlg.input(requireContext(), "分组名字", "名字", t.optString("name")) { n ->
                act("已创建") { Api.post("/api/groups/template", JSONObject().put("kind", t.optString("kind")).put("name", n.trim())) }
            }
        }
    }
}

class GroupPage : Page() {
    override val pageTitle: String get() = "分组 · " + arg()

    override suspend fun load(box: LinearLayout) {
        val id = arg()
        val all = GroupUtil.load()
        val g = all.optJSONArray("groups").objs().firstOrNull { it.optString("id") == id }
            ?: throw ApiError("没有找到分组 $id")
        val ctx = requireContext()
        val members = g.optJSONArray("members").strs().toMutableList()
        val info = g.optJSONArray("memberInfo").objs().associateBy { it.optString("id") }
        val off = g.optJSONArray("off").strs().toMutableSet()
        val manual = g.optString("routing") == "manual"

        val c = box.card()
        c.text(g.optString("name").ifEmpty { id }, 18f, bold = true)
        c.kv("ID", "group/$id")
        c.kv("路由", ProvUtil.routingName(g.optString("routing")))
        if (g.optString("affinity").isNotEmpty()) c.kv("粘性", g.optString("affinity"))
        if (g.optString("note").isNotEmpty()) c.kv("备注", g.optString("note"))
        c.switchRow("启用这个分组", !g.optBoolean("disabled")) { on ->
            act("已设置") { Api.post("/api/groups/switch", JSONObject().put("id", id).put("on", on)) }
        }
        val r = c.row()
        r.button("路由方式", false) {
            Dlg.choose(ctx, "成员之间怎么选", ProvUtil.groupRoutings.map { it.second }) { i ->
                act("已设置") { GroupUtil.save(JSONObject(g.toString()).put("routing", ProvUtil.groupRoutings[i].first), id) }
            }
        }
        r.button("改名") {
            Dlg.form(ctx, "改名 / 改 ID", listOf(Triple("名字", g.optString("name"), false), Triple("ID", id, false), Triple("备注", g.optString("note"), false))) { v ->
                val newId = GroupUtil.slug(v[1]).ifEmpty { id }
                act("已保存") {
                    GroupUtil.save(JSONObject(g.toString()).put("name", v[0].trim()).put("id", newId).put("note", v[2].trim()), id)
                    if (newId != id) { activity?.finish(); HostActivity.open(ctx, "group", newId) }
                }
            }
        }
        r.button("复制") {
            Dlg.input(ctx, "复制为新分组", "新名字", g.optString("name") + " 副本") { n -> act("已复制") { Api.post("/api/groups/copy", JSONObject().put("id", id).put("name", n.trim())) } }
        }
        r.button("分享文本") {
            launch {
                val res = Api.post("/api/groups/share", JSONObject().put("id", id)) as? JSONObject
                Dlg.text(ctx, "分享文本（不含任何密钥）", res?.optString("shared").orEmpty().ifEmpty { JsonRender.pretty(res) })
            }
        }
        r.button("删除") {
            Dlg.confirm(ctx, "删除分组 ${g.optString("name")}？", "用 group/$id 的智能体会被换到别的模型。", "删除") {
                launch { Api.post("/api/groups/delete", JSONObject().put("id", id)); ctx.toast("已删除"); activity?.finish() }
            }
        }

        box.section("成员（${members.size}）· 顺序即优先级" + if (manual) " · 手动：点「设为当前」" else "")
        val mc = box.card()
        mc.row().button("添加成员", false) {
            GroupUtil.pickModel(this, all) { m ->
                if (members.contains(m)) { ctx.toast("已经在分组里了"); return@pickModel }
                act("已添加") { GroupUtil.save(JSONObject(g.toString()).put("members", jarr(members + m)), id) }
            }
        }
        members.forEachIndexed { i, mid ->
            val m = info[mid] ?: JSONObject().put("id", mid)
            val line = vbox(ctx)
            line.setPadding(0, ctx.dp(8), 0, ctx.dp(6))
            val t = line.row()
            t.text("${i + 1}. " + GroupUtil.memberLabel(m), 14.5f, bold = true)
            if (off.contains(mid)) t.tag("已关闭", C.MUTED)
            else t.tag(if (m.optBoolean("ready")) "可用" else "不可用", if (m.optBoolean("ready")) C.OK else C.WARN)
            if (m.optBoolean("providerOff")) t.tag("供应商已关", C.MUTED)
            if (g.optString("pick") == mid) t.tag("当前", C.INFO)
            line.muted(mid, 11.5f)
            line.setOnClickListener {
                val items = mutableListOf("上移", "下移", if (off.contains(mid)) "开启" else "关闭（保留位置）", "移除")
                if (manual) items.add("设为当前（手动模式）")
                Dlg.choose(ctx, GroupUtil.memberLabel(m), items) { k ->
                    val list = members.toMutableList()
                    when (k) {
                        0 -> if (i > 0) { list.removeAt(i); list.add(i - 1, mid); act("已上移") { GroupUtil.save(JSONObject(g.toString()).put("members", jarr(list)), id) } }
                        1 -> if (i < list.size - 1) { list.removeAt(i); list.add(i + 1, mid); act("已下移") { GroupUtil.save(JSONObject(g.toString()).put("members", jarr(list)), id) } }
                        2 -> { val o = off.toMutableSet(); if (!o.add(mid)) o.remove(mid); act("已设置") { GroupUtil.save(JSONObject(g.toString()).put("off", jarr(o)), id) } }
                        3 -> Dlg.confirm(ctx, "移除这个成员？", mid, "移除") { list.removeAt(i); act("已移除") { GroupUtil.save(JSONObject(g.toString()).put("members", jarr(list)), id) } }
                        4 -> act("已切换") { Api.post("/api/groups/pick", JSONObject().put("id", id).put("pick", mid)) }
                    }
                }
            }
            mc.addView(line)
        }
        val match = g.optJSONArray("match").strs()
        if (match.isNotEmpty()) { box.section("匹配规则"); box.card().text(match.joinToString("\n"), 13f, mono = true) }
        box.section("原始数据")
        val raw = box.card()
        JsonRender.render(raw, g)
    }
}
