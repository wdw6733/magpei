package com.ww.magpei

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import org.json.JSONArray
import org.json.JSONObject

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun Context.attrColor(attr: Int): Int {
    val tv = TypedValue()
    theme.resolveAttribute(attr, tv, true)
    return if (tv.resourceId != 0) ContextCompat.getColor(this, tv.resourceId) else tv.data
}

fun Context.toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

fun Context.copy(text: String, label: String = "magpie") {
    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    toast("已复制")
}

/** 主题色：跟随网页版配色，深色模式自动切换（每个 Activity 创建时 C.init）。 */
object C {
    var night = false
    val OK get() = if (night) 0xFF6FD99B.toInt() else 0xFF189A58.toInt()
    val WARN get() = if (night) 0xFFF2B544.toInt() else 0xFFB45309.toInt()
    val BAD get() = if (night) 0xFFFF9592.toInt() else 0xFFCE2C31.toInt()
    val INFO get() = if (night) 0xFFA5B4FC.toInt() else 0xFF4F46E5.toInt()
    val MUTED get() = if (night) 0xFFA1A1AA.toInt() else 0xFF85858D.toInt()
    val FG get() = if (night) 0xFFEDEDF1.toInt() else 0xFF1C1C21.toInt()
    val CARD get() = if (night) 0xFF25262C.toInt() else 0xFFFFFFFF.toInt()
    val BG get() = if (night) 0xFF1B1C20.toInt() else 0xFFF4F4F6.toInt()
    val LINE get() = if (night) 0xFF333339.toInt() else 0xFFE3E3E8.toInt()
    val ACCENT get() = INFO
    val ACCENT_SOFT get() = if (night) 0xFF2B2C47.toInt() else 0xFFEEEDFD.toInt()

    fun init(ctx: Context) {
        night = (ctx.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    fun soft(color: Int, a: Int = if (night) 46 else 30) = Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
}

fun rounded(ctx: Context, color: Int, radius: Int = 12, stroke: Int? = null): GradientDrawable = GradientDrawable().apply {
    cornerRadius = ctx.dp(radius).toFloat()
    setColor(color)
    if (stroke != null) setStroke(ctx.dp(1), stroke)
}

fun vbox(ctx: Context, pad: Int = 0): LinearLayout = LinearLayout(ctx).apply {
    orientation = LinearLayout.VERTICAL
    if (pad > 0) setPadding(ctx.dp(pad), ctx.dp(pad), ctx.dp(pad), ctx.dp(pad))
}

fun hbox(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

fun lp(w: Int = ViewGroup.LayoutParams.MATCH_PARENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT, weight: Float = 0f) =
    LinearLayout.LayoutParams(w, h, weight)

fun ViewGroup.text(s: CharSequence, size: Float = 14f, bold: Boolean = false, color: Int? = null, mono: Boolean = false, selectable: Boolean = false): TextView {
    val t = TextView(context)
    t.text = s
    t.textSize = size
    if (bold) t.setTypeface(t.typeface, Typeface.BOLD)
    if (mono) t.typeface = Typeface.MONOSPACE
    if (color != null) t.setTextColor(color)
    t.setTextIsSelectable(selectable)
    addView(t)
    return t
}

fun ViewGroup.title(s: String) = text(s, 17f, bold = true)
fun ViewGroup.muted(s: String, size: Float = 12.5f) = text(s, size, color = C.MUTED)

fun ViewGroup.section(s: String): TextView {
    val t = text(s, 12.5f, bold = true, color = C.MUTED)
    t.letterSpacing = 0.04f
    t.setPadding(context.dp(6), context.dp(18), 0, context.dp(8))
    return t
}

/** 空状态。 */
fun ViewGroup.empty(msg: String, emoji: String = "🪶") {
    val b = vbox(context)
    b.gravity = Gravity.CENTER_HORIZONTAL
    b.setPadding(0, context.dp(40), 0, context.dp(40))
    b.text(emoji, 34f).gravity = Gravity.CENTER
    b.text(msg, 13.5f, color = C.MUTED).apply { gravity = Gravity.CENTER; setPadding(0, context.dp(8), 0, 0) }
    addView(b, lp())
}

/** 列表项：彩色图标块 + 标题 + 说明 + 箭头，整行可点。 */
fun ViewGroup.listItem(emoji: String, title: String, sub: String = "", tint: Int = C.ACCENT, divider: Boolean = true, go: () -> Unit) {
    val ctx = context
    if (divider && childCount > 0) addView(View(ctx).apply { setBackgroundColor(C.LINE) }, lp(h = 1).apply { marginStart = ctx.dp(52) })
    val r = hbox(ctx)
    r.setPadding(0, ctx.dp(11), 0, ctx.dp(11))
    val tv = ctx.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
    r.foreground = tv.getDrawable(0); tv.recycle()
    val ic = TextView(ctx); ic.text = emoji; ic.textSize = 18f; ic.gravity = Gravity.CENTER
    ic.background = rounded(ctx, C.soft(tint), 10)
    r.addView(ic, LinearLayout.LayoutParams(ctx.dp(38), ctx.dp(38)).apply { marginEnd = ctx.dp(14) })
    val col = vbox(ctx)
    col.text(title, 15f, bold = true)
    if (sub.isNotEmpty()) col.text(sub, 12.5f, color = C.MUTED).apply { setPadding(0, ctx.dp(2), 0, 0) }
    r.addView(col, lp(0, weight = 1f))
    val ch = android.widget.ImageView(ctx); ch.setImageResource(R.drawable.ic_chevron)
    r.addView(ch)
    r.setOnClickListener { go() }
    addView(r, lp())
}

/** 数字指标格子：每行 cols 个。 */
fun ViewGroup.stats(items: List<Triple<String, String, Int?>>, cols: Int = 3) {
    val ctx = context
    items.chunked(cols).forEachIndexed { ri, chunk ->
        val r = LinearLayout(ctx); r.orientation = LinearLayout.HORIZONTAL
        for (i in 0 until cols) {
            val cell = vbox(ctx)
            cell.setPadding(ctx.dp(12), ctx.dp(10), ctx.dp(8), ctx.dp(10))
            val it = chunk.getOrNull(i)
            if (it != null) {
                cell.background = rounded(ctx, if (it.third != null) C.soft(it.third!!) else C.BG, 12)
                cell.text(it.second, 18f, bold = true, color = it.third)
                cell.text(it.first, 11.5f, color = C.MUTED)
            }
            r.addView(cell, lp(0, weight = 1f).apply { if (i < cols - 1) marginEnd = ctx.dp(8) })
        }
        addView(r, lp().apply { if (ri > 0) topMargin = ctx.dp(8) })
    }
}

fun ViewGroup.gap(h: Int = 8) { addView(View(context), lp(h = context.dp(h))) }

/** 卡片：返回内部纵向容器。 */
fun ViewGroup.card(onClick: (() -> Unit)? = null): LinearLayout {
    val ctx = context
    val c = MaterialCardView(ctx)
    c.radius = ctx.dp(16).toFloat()
    c.cardElevation = 0f
    c.strokeWidth = ctx.dp(1)
    c.strokeColor = C.LINE
    c.setCardBackgroundColor(C.CARD)
    val inner = vbox(ctx, 16)
    c.addView(inner)
    if (onClick != null) { c.isClickable = true; c.isFocusable = true; c.setOnClickListener { onClick() } }
    val p = lp()
    p.bottomMargin = ctx.dp(12)
    addView(c, p)
    return inner
}

fun ViewGroup.tag(s: String, color: Int): TextView {
    val t = TextView(context)
    t.text = s
    t.textSize = 11.5f
    t.setTextColor(color)
    t.setTypeface(t.typeface, Typeface.BOLD)
    t.setPadding(context.dp(9), context.dp(3), context.dp(9), context.dp(3))
    t.background = rounded(context, C.soft(color), 99)
    val p = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    p.marginEnd = context.dp(6)
    addView(t, p)
    return t
}

/** 一行横向可滚动的标签 / 按钮。 */
fun ViewGroup.row(): LinearLayout {
    val sc = HorizontalScrollView(context)
    sc.isHorizontalScrollBarEnabled = false
    val r = hbox(context)
    sc.addView(r)
    val p = lp()
    p.topMargin = context.dp(6)
    addView(sc, p)
    return r
}

fun ViewGroup.button(s: String, outlined: Boolean = true, onClick: () -> Unit): MaterialButton {
    val b = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonStyle)
    b.text = s
    b.isAllCaps = false
    b.minimumHeight = 0
    b.minHeight = context.dp(38)
    b.minWidth = 0; b.minimumWidth = 0
    b.insetTop = 0; b.insetBottom = 0
    b.cornerRadius = context.dp(12)
    b.textSize = 13.5f
    b.elevation = 0f; b.stateListAnimator = null
    if (outlined) {
        // 柔和按钮：浅色底 + 主题色字
        b.backgroundTintList = android.content.res.ColorStateList.valueOf(C.ACCENT_SOFT)
        b.setTextColor(C.ACCENT)
        b.rippleColor = android.content.res.ColorStateList.valueOf(C.soft(C.ACCENT, 50))
    }
    b.setPadding(context.dp(14), 0, context.dp(14), 0)
    b.setOnClickListener { onClick() }
    val p = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    p.marginEnd = context.dp(8)
    addView(b, p)
    return b
}

fun ViewGroup.switchRow(label: String, checked: Boolean, sub: String? = null, onChange: (Boolean) -> Unit): MaterialSwitch {
    val r = hbox(context)
    val col = vbox(context)
    col.text(label, 14.5f)
    if (!sub.isNullOrEmpty()) col.muted(sub)
    r.addView(col, lp(0, weight = 1f))
    val s = MaterialSwitch(context)
    s.isChecked = checked
    s.setOnCheckedChangeListener { v, b -> if (v.isPressed) onChange(b) }
    r.addView(s)
    addView(r, lp())
    return s
}

fun ViewGroup.kv(k: String, v: String) {
    val r = hbox(context)
    r.gravity = Gravity.TOP
    val a = TextView(context); a.text = k; a.textSize = 12.5f; a.setTextColor(C.MUTED)
    r.addView(a, LinearLayout.LayoutParams(context.dp(92), ViewGroup.LayoutParams.WRAP_CONTENT))
    val b = TextView(context); b.text = v; b.textSize = 13.5f; b.setTextIsSelectable(true); b.setTextColor(C.FG)
    r.addView(b, lp(0, weight = 1f))
    val p = lp(); p.topMargin = context.dp(6)
    addView(r, p)
}

fun field(ctx: Context, hint: String, value: String = "", secret: Boolean = false, multi: Boolean = false, number: Boolean = false): Pair<TextInputLayout, TextInputEditText> {
    val til = TextInputLayout(ctx, null, com.google.android.material.R.attr.textInputOutlinedStyle)
    til.hint = hint
    val rr = ctx.dp(12).toFloat()
    til.setBoxCornerRadii(rr, rr, rr, rr)
    val et = TextInputEditText(til.context)
    et.setText(value)
    et.inputType = when {
        secret -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        multi -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        number -> InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        else -> InputType.TYPE_CLASS_TEXT
    }
    if (secret) til.endIconMode = TextInputLayout.END_ICON_PASSWORD_TOGGLE
    if (multi) { et.minLines = 3; et.maxLines = 12; et.gravity = Gravity.TOP }
    til.addView(et)
    val p = lp(); p.topMargin = ctx.dp(8)
    til.layoutParams = p
    return til to et
}

object Dlg {
    fun confirm(ctx: Context, title: String, msg: String = "", ok: String = "确定", run: () -> Unit) {
        MaterialAlertDialogBuilder(ctx).setTitle(title).setMessage(msg.ifEmpty { null })
            .setPositiveButton(ok) { _, _ -> run() }.setNegativeButton("取消", null).show()
    }

    fun input(ctx: Context, title: String, hint: String, value: String = "", secret: Boolean = false, multi: Boolean = false, number: Boolean = false, run: (String) -> Unit) {
        val box = vbox(ctx, 20)
        val (til, et) = field(ctx, hint, value, secret, multi, number)
        box.addView(til)
        MaterialAlertDialogBuilder(ctx).setTitle(title).setView(box)
            .setPositiveButton("确定") { _, _ -> run(et.text?.toString() ?: "") }
            .setNegativeButton("取消", null).show()
    }

    /** 多个输入框的表单。 */
    fun form(ctx: Context, title: String, fields: List<Triple<String, String, Boolean>>, run: (List<String>) -> Unit) {
        val box = vbox(ctx, 20)
        val ets = fields.map { (hint, v, secret) -> val (til, et) = field(ctx, hint, v, secret); box.addView(til); et }
        val sc = ScrollView(ctx); sc.addView(box)
        MaterialAlertDialogBuilder(ctx).setTitle(title).setView(sc)
            .setPositiveButton("确定") { _, _ -> run(ets.map { it.text?.toString() ?: "" }) }
            .setNegativeButton("取消", null).show()
    }

    fun text(ctx: Context, title: String, body: String, copyable: Boolean = true) {
        val sc = ScrollView(ctx)
        val box = vbox(ctx, 20)
        box.text(body, 12.5f, mono = true, selectable = true)
        sc.addView(box)
        val b = MaterialAlertDialogBuilder(ctx).setTitle(title).setView(sc).setPositiveButton("关闭", null)
        if (copyable) b.setNeutralButton("复制") { _, _ -> ctx.copy(body) }
        b.show()
    }

    fun choose(ctx: Context, title: String, items: List<String>, run: (Int) -> Unit) {
        MaterialAlertDialogBuilder(ctx).setTitle(title)
            .setItems(items.toTypedArray()) { _, i -> run(i) }.setNegativeButton("取消", null).show()
    }

    /** 带搜索的选择列表。labels 显示，返回原始下标。 */
    fun search(ctx: Context, title: String, labels: List<String>, run: (Int) -> Unit) {
        val box = vbox(ctx, 12)
        val et = EditText(ctx); et.hint = "搜索…"; et.isSingleLine = true
        box.addView(et)
        val lv = ListView(ctx)
        var shown = labels.indices.toList()
        val ad = ArrayAdapter(ctx, android.R.layout.simple_list_item_1, ArrayList(labels))
        lv.adapter = ad
        box.addView(lv, lp(h = ctx.dp(420)))
        val d = MaterialAlertDialogBuilder(ctx).setTitle(title).setView(box).setNegativeButton("取消", null).create()
        et.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString()?.trim()?.lowercase() ?: ""
                shown = labels.indices.filter { q.isEmpty() || labels[it].lowercase().contains(q) }
                ad.clear(); ad.addAll(shown.map { labels[it] }); ad.notifyDataSetChanged()
            }
        })
        lv.setOnItemClickListener { _, _, pos, _ -> d.dismiss(); run(shown[pos]) }
        d.show()
    }

    /** 多选。 */
    fun multi(ctx: Context, title: String, labels: List<String>, checked: BooleanArray, run: (BooleanArray) -> Unit) {
        MaterialAlertDialogBuilder(ctx).setTitle(title)
            .setMultiChoiceItems(labels.toTypedArray(), checked) { _, i, b -> checked[i] = b }
            .setPositiveButton("确定") { _, _ -> run(checked) }.setNegativeButton("取消", null).show()
    }
}

/** 通用 JSON 渲染：对象 → 键值行，嵌套可折叠；用于接口字段多变的页面。 */
object JsonRender {
    private val hide = setOf("icon", "icons", "groupIcon", "agentIcon", "optionLists", "options")

    fun render(parent: ViewGroup, v: Any?, depth: Int = 0, max: Int = 6) {
        val ctx = parent.context
        when (v) {
            is JSONObject -> {
                val keys = v.keys().asSequence().toList()
                for (k in keys) {
                    if (k in hide) continue
                    val x = v.opt(k)
                    if (x is JSONObject || x is JSONArray) {
                        val n = if (x is JSONArray) x.length() else (x as JSONObject).length()
                        if (n == 0) continue
                        collapsible(parent, "$k  (${if (x is JSONArray) "$n 项" else "$n 字段"})", depth) { box ->
                            if (depth + 1 >= max) box.text(pretty(x), 11.5f, mono = true, selectable = true)
                            else render(box, x, depth + 1, max)
                        }
                    } else {
                        parent.kv(k, prim(x))
                    }
                }
            }
            is JSONArray -> {
                val n = minOf(v.length(), 300)
                for (i in 0 until n) {
                    val x = v.opt(i)
                    if (x is JSONObject) {
                        collapsible(parent, label(x, i), depth) { box -> render(box, x, depth + 1, max) }
                    } else if (x is JSONArray) {
                        collapsible(parent, "[$i]", depth) { box -> render(box, x, depth + 1, max) }
                    } else parent.text("• " + prim(x), 13f, selectable = true)
                }
                if (v.length() > n) parent.muted("… 还有 ${v.length() - n} 项")
            }
            null -> parent.muted("（空）")
            else -> parent.text(v.toString(), 13f, selectable = true)
        }
    }

    fun label(o: JSONObject, i: Int): String {
        for (k in listOf("name", "title", "label", "id", "provider", "model", "agent")) {
            val s = o.optString(k, "")
            if (s.isNotEmpty()) {
                val extra = listOf("provider", "user", "plan", "kind", "model").filter { it != k }.map { o.optString(it, "") }.firstOrNull { it.isNotEmpty() }
                return if (extra != null) "$s · $extra" else s
            }
        }
        return "[$i]"
    }

    fun prim(x: Any?): String = when (x) {
        null, JSONObject.NULL -> "—"
        is Boolean -> if (x) "是" else "否"
        else -> x.toString()
    }

    fun pretty(x: Any?): String = when (x) {
        is JSONObject -> x.toString(2)
        is JSONArray -> x.toString(2)
        null -> ""
        else -> x.toString()
    }

    private fun collapsible(parent: ViewGroup, head: String, depth: Int, fill: (LinearLayout) -> Unit) {
        val ctx = parent.context
        val h = TextView(ctx)
        h.text = "▸ $head"
        h.setTextColor(C.FG)
        h.textSize = 13.5f
        h.setTypeface(h.typeface, Typeface.BOLD)
        h.setPadding(0, ctx.dp(6), 0, ctx.dp(4))
        val body = vbox(ctx)
        body.setPadding(ctx.dp(12), 0, 0, ctx.dp(4))
        body.visibility = View.GONE
        var filled = false
        h.setOnClickListener {
            if (!filled) { fill(body); filled = true }
            val open = body.visibility != View.VISIBLE
            body.visibility = if (open) View.VISIBLE else View.GONE
            h.text = (if (open) "▾ " else "▸ ") + head
        }
        parent.addView(h)
        parent.addView(body)
    }
}

fun Activity.safeUi(block: () -> Unit) { if (!isFinishing && !isDestroyed) block() }

fun num(n: Double): String = when {
    n >= 1e9 -> String.format("%.2fB", n / 1e9)
    n >= 1e6 -> String.format("%.2fM", n / 1e6)
    n >= 1e4 -> String.format("%.1fK", n / 1e3)
    n == Math.floor(n) -> n.toLong().toString()
    else -> String.format("%.2f", n)
}

fun money(n: Double): String = if (n < 0.01 && n > 0) String.format("$%.4f", n) else String.format("$%.2f", n)

fun JSONArray?.objs(): List<JSONObject> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { optJSONObject(it) }
}

fun JSONArray?.strs(): List<String> {
    if (this == null) return emptyList()
    return (0 until length()).map { optString(it) }
}

fun jarr(l: Collection<String>): JSONArray { val a = JSONArray(); l.forEach { a.put(it) }; return a }
