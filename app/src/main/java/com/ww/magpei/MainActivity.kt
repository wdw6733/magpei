package com.ww.magpei

import android.os.Bundle
import android.view.Menu
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.fragment.app.Fragment
import com.google.android.material.bottomnavigation.BottomNavigationView

class MainActivity : AppCompatActivity() {
    private lateinit var titleView: TextView
    private lateinit var connView: TextView
    private lateinit var dot: View
    private class Tab(val first: String, val second: Int, val third: () -> Fragment)
    private val tabs = listOf(
        Tab("总览", R.drawable.ic_home) { OverviewPage() },
        Tab("智能体", R.drawable.ic_agents) { AgentsPage() },
        Tab("供应商", R.drawable.ic_providers) { ProvidersPage() },
        Tab("路由", R.drawable.ic_routing) { RoutingPage() },
        Tab("更多", R.drawable.ic_more) { MorePage() },
    )
    private var current = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        C.init(this)
        Store.init(this)
        if (Api.conn == null) Api.use(Store.current())

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(C.BG)
        root.addView(header(), lp())
        val container = FrameLayout(this)
        container.id = R.id.container
        root.addView(container, lp(h = 0, weight = 1f))
        root.addView(View(this).apply { setBackgroundColor(C.LINE) }, lp(h = 1))
        val nav = BottomNavigationView(this)
        nav.id = R.id.bottom
        nav.setBackgroundColor(C.CARD)
        nav.elevation = 0f
        tabs.forEachIndexed { i, t -> nav.menu.add(Menu.NONE, i, i, t.first).setIcon(t.second) }
        nav.labelVisibilityMode = BottomNavigationView.LABEL_VISIBILITY_LABELED
        root.addView(nav, lp())
        setContentView(root)

        current = savedInstanceState?.getInt("tab") ?: 0
        nav.selectedItemId = current
        show(current, false)
        nav.setOnItemSelectedListener { show(it.itemId, true); true }
        nav.setOnItemReselectedListener { (supportFragmentManager.findFragmentByTag("tab${it.itemId}") as? Page)?.reload() }
        updateTitle()
        if (Store.current()?.webKey.isNullOrBlank()) HostActivity.open(this, "conn")
    }

    private fun header(): View {
        val h = hbox(this)
        h.setPadding(dp(18), dp(14), dp(8), dp(10))
        val logo = ImageView(this); logo.setImageResource(R.drawable.ic_bird)
        h.addView(logo, LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(12) })
        val col = vbox(this)
        titleView = col.text("总览", 22f, bold = true, color = C.FG)
        val cr = hbox(this)
        dot = View(this)
        cr.addView(dot, LinearLayout.LayoutParams(dp(7), dp(7)).apply { marginEnd = dp(6) })
        connView = cr.text("", 12f, color = C.MUTED)
        connView.isSingleLine = true
        connView.ellipsize = android.text.TextUtils.TruncateAt.END
        col.addView(cr, lp().apply { topMargin = dp(1) })
        col.setOnClickListener { switchConn() }
        h.addView(col, lp(0, weight = 1f))
        h.addView(iconBtn(R.drawable.ic_web) { HostActivity.open(this, "web") })
        lateinit var more: View
        more = iconBtn(R.drawable.ic_dots) {
            val pm = PopupMenu(this, more)
            pm.menu.add(0, 1, 1, "切换连接"); pm.menu.add(0, 2, 2, "连接设置"); pm.menu.add(0, 3, 3, "对话"); pm.menu.add(0, 4, 4, "完整网页版")
            pm.setOnMenuItemClickListener {
                when (it.itemId) { 1 -> switchConn(); 2 -> HostActivity.open(this, "conn"); 3 -> HostActivity.open(this, "chat"); 4 -> HostActivity.open(this, "web") }
                true
            }
            pm.show()
        }
        h.addView(more)
        return h
    }

    private fun iconBtn(res: Int, onClick: () -> Unit): View {
        val iv = ImageView(this)
        iv.setImageResource(res)
        iv.setPadding(dp(10), dp(10), dp(10), dp(10))
        val tv = obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackgroundBorderless))
        iv.background = tv.getDrawable(0); tv.recycle()
        iv.setOnClickListener { onClick() }
        iv.layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
        return iv
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", current)
    }

    override fun onResume() {
        super.onResume()
        updateTitle()
    }

    private fun updateTitle() {
        if (!::titleView.isInitialized) return
        titleView.text = tabs[current].first
        val c = Store.current()
        connView.text = if (c == null) "未设置连接 · 点此添加" else "${c.name} · ${c.base().removePrefix("https://").removePrefix("http://")}"
        dot.background = rounded(this, if (c?.webKey.isNullOrBlank()) C.WARN else C.OK, 99)
    }

    private fun show(i: Int, animate: Boolean) {
        current = i
        val fm = supportFragmentManager
        val tx = fm.beginTransaction()
        if (animate) tx.setCustomAnimations(R.anim.fade_in, R.anim.fade_out)
        for (j in tabs.indices) {
            val f = fm.findFragmentByTag("tab$j")
            if (j == i) {
                if (f == null) tx.add(R.id.container, tabs[j].third(), "tab$j") else tx.show(f)
            } else if (f != null) tx.hide(f)
        }
        tx.commitNowAllowingStateLoss()
        updateTitle()
    }

    fun refreshAll() {
        for (j in tabs.indices) (supportFragmentManager.findFragmentByTag("tab$j") as? Page)?.let { if (it.isAdded && it.view != null) it.reload() }
        updateTitle()
    }

    private fun switchConn() {
        val list = Store.conns()
        if (list.isEmpty()) { HostActivity.open(this, "conn"); return }
        Dlg.choose(this, "切换连接", list.map { it.name + "  " + it.base() }) { i ->
            Store.currentIndex = i
            Api.use(list[i])
            refreshAll()
        }
    }
}
